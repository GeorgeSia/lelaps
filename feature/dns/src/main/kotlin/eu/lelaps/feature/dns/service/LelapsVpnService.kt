package eu.lelaps.feature.dns.service

import android.app.Notification
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.net.ConnectivityManager
import android.net.VpnService
import android.os.Build
import android.os.ParcelFileDescriptor
import android.system.OsConstants
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import dagger.hilt.android.AndroidEntryPoint
import eu.lelaps.core.alerts.AlertChannel
import eu.lelaps.core.alerts.AndroidAlertNotifier
import eu.lelaps.core.common.Clock
import eu.lelaps.core.common.Log
import eu.lelaps.core.data.lists.ListStore
import eu.lelaps.core.data.settings.AppSettings
import eu.lelaps.core.data.settings.DnsServer
import eu.lelaps.core.data.settings.LinkResponse
import eu.lelaps.core.data.settings.SettingsRepository
import eu.lelaps.feature.dns.R
import eu.lelaps.feature.dns.engine.AppRules
import eu.lelaps.feature.dns.engine.CircuitResolver
import eu.lelaps.feature.dns.engine.DnsAddress
import eu.lelaps.feature.dns.engine.DnsFilter
import eu.lelaps.feature.dns.engine.DohResolver
import eu.lelaps.feature.dns.engine.DotResolver
import eu.lelaps.feature.dns.engine.FallbackResolver
import eu.lelaps.feature.dns.engine.FilterMode
import eu.lelaps.feature.dns.engine.IpPacket
import eu.lelaps.feature.dns.engine.MultiPlainResolver
import eu.lelaps.feature.dns.engine.PlainResolver
import eu.lelaps.feature.dns.engine.UpstreamResolver
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.net.InetAddress
import java.net.InetSocketAddress
import javax.inject.Inject

/**
 * Local DNS filter (plan F1/F2). Only DNS goes into the VPN: other traffic uses the normal network.
 * No root needed. Our own app is outside the VPN so its downloads and DoH calls do not loop.
 */
@AndroidEntryPoint
class LelapsVpnService : VpnService() {
    @Inject lateinit var settings: SettingsRepository

    @Inject lateinit var lists: ListStore

    @Inject lateinit var recorder: DnsEventRecorder

    @Inject lateinit var status: DnsStatusHolder

    @Inject lateinit var client: OkHttpClient

    @Inject lateinit var clock: Clock

    @Inject lateinit var notifier: eu.lelaps.core.alerts.AlertNotifier

    @OptIn(ExperimentalCoroutinesApi::class)
    private val scope =
        CoroutineScope(
            SupervisorJob() + Dispatchers.IO.limitedParallelism(MAX_PARALLEL) +
                kotlinx.coroutines.CoroutineExceptionHandler { _, e -> Log.e(TAG, "filter task failed", e) },
        )

    /** Limits queries in flight, so a flood of DNS packets cannot use up memory. */
    private val inFlight = kotlinx.coroutines.sync.Semaphore(MAX_IN_FLIGHT)
    private var tun: ParcelFileDescriptor? = null
    private var reader: Thread? = null

    @Volatile private var current = AppSettings()
    private var privateDnsCallback: ConnectivityManager.NetworkCallback? = null

    @Volatile private var appRules = AppRules()

    @Volatile private var upstream: UpstreamResolver? = null

    /** start() ran in this service instance (the VPN itself may be closed for a pause). */
    private var started = false

    /** Our ongoing notice is shown, so status changes redraw it (also while paused, when no VPN is open). */
    @Volatile private var inForeground = false

    private var resumeJob: Job? = null
    private val tunnelLock = Any()

    private val filter by lazy {
        DnsFilter(
            matcher = { lists.matcher(current) },
            appRules = { appRules },
            mode = {
                FilterMode(
                    active = current.webProtection && current.pausedUntil <= clock.nowMillis(),
                    blockThreats = current.responses.dangerousLink == LinkResponse.BLOCK,
                )
            },
            upstream = { upstream ?: buildUpstream(current.dnsServer).also { upstream = it } },
            listener = recorder,
        )
    }

    override fun onStartCommand(
        intent: Intent?,
        flags: Int,
        startId: Int,
    ): Int {
        if (intent?.action == ACTION_STOP) {
            stopFilter(DnsStatus.OFF)
            stopSelf()
            return START_NOT_STICKY
        }
        startForegroundNotice()
        // "Turn on again" in the stopped alert: the user's own tap, so taking the slot back is wanted.
        // prepare() switches the slot silently when the user allowed Lelaps before; else Home asks.
        if (intent?.action == ACTION_TURN_ON_AGAIN && !VpnChecks.hasConsent(this)) {
            stopFilter(DnsStatus.NEEDS_PERMISSION)
            stopSelf()
            return START_NOT_STICKY
        }
        if (!started) start()
        return START_STICKY
    }

    private fun start() {
        started = true
        recorder.scope = scope
        runBlocking { current = settings.current() }
        if (lists.snapshot.value.threatsCount == 0) runBlocking { lists.load() }
        if (current.pausedUntil > clock.nowMillis()) {
            // Started (or restarted by Android) during a pause: stay disconnected until it ends.
            setStatus(DnsStatus.PAUSED)
        } else if (!openTunnel()) {
            return
        }
        observeSettings()
        watchPrivateDns()
        scope.launch {
            while (isActive) {
                delay(FLUSH_MS)
                recorder.flush()
            }
        }
        Log.i(TAG, "DNS filter started")
    }

    /** Opens the VPN. False if Android refused; the service is then stopped with the matching status. */
    private fun openTunnel(): Boolean {
        val pfd =
            try {
                Builder()
                    .setSession(getString(R.string.dns_session_name))
                    .addAddress(TUN_V4, 32)
                    .addAddress(TUN_V6, 128)
                    .addDnsServer(DNS_V4)
                    .addDnsServer(DNS_V6)
                    .addRoute(DNS_V4, 32)
                    .addRoute(DNS_V6, 128)
                    .addDisallowedApplication(packageName)
                    .setBlocking(true)
                    .setMtu(MTU)
                    .apply { if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) setMetered(false) }
                    .establish()
            } catch (e: IllegalStateException) {
                Log.e(TAG, "VPN not allowed", e)
                null
            } catch (e: IllegalArgumentException) {
                Log.e(TAG, "VPN config rejected", e)
                null
            }
        if (pfd == null) {
            stopFilter(
                when {
                    VpnChecks.otherVpnActive(this) -> DnsStatus.OTHER_VPN
                    VpnChecks.hasConsent(this) -> DnsStatus.STOPPED
                    else -> DnsStatus.NEEDS_PERMISSION
                },
            )
            stopSelf()
            return false
        }
        tun = pfd
        running = true
        notifier.cancel(STOPPED_ALERT)
        setStatus(if (VpnChecks.privateDnsStrict(this)) DnsStatus.PRIVATE_DNS else DnsStatus.RUNNING)
        reader = Thread({ readLoop(pfd) }, "lelaps-dns").apply { start() }
        return true
    }

    private fun closeTunnel() {
        reader?.interrupt()
        reader = null
        try {
            tun?.close()
        } catch (e: IOException) {
            Log.w(TAG, "close failed", e)
        }
        tun = null
        running = false
    }

    /** "Pause 5 min" (tile): close the VPN for the pause, open a new one after it ([PauseRule]). */
    private fun applyPause() {
        synchronized(tunnelLock) {
            val until = current.pausedUntil
            when (PauseRule.tunnel(until, clock.nowMillis(), tun != null, status.status.value)) {
                PauseRule.Tunnel.CLOSE -> {
                    closeTunnel()
                    setStatus(DnsStatus.PAUSED)
                    Log.i(TAG, "paused: VPN closed")
                }
                PauseRule.Tunnel.OPEN -> if (openTunnel()) Log.i(TAG, "pause over: VPN open again")
                PauseRule.Tunnel.KEEP -> Unit
            }
            resumeJob?.cancel()
            if (status.status.value == DnsStatus.PAUSED && until > clock.nowMillis()) {
                resumeJob =
                    scope.launch {
                        // Short steps on the wall clock: delay() does not count time while the phone sleeps.
                        while (isActive && current.pausedUntil > clock.nowMillis()) delay(RESUME_CHECK_MS)
                        applyPause()
                    }
            }
        }
    }

    private fun observeSettings() {
        scope.launch {
            settings.settings.collect { s ->
                val serverChanged = s.dnsServer != current.dnsServer
                current = s
                if (serverChanged) upstream = null
                appRules =
                    AppRules(
                        noInternetUids = uidsOf(s.appsWithoutInternet),
                        trackersAllowedUids = uidsOf(s.appsTrackersAllowed),
                    )
                applyPause()
            }
        }
    }

    /**
     * Our own app is outside our filter, so its default network is the real Wi-Fi / mobile network.
     * When its Private DNS changes, update the status (Home warning) right away (QA B20).
     */
    private fun watchPrivateDns() {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return
        val callback =
            object : ConnectivityManager.NetworkCallback() {
                override fun onLinkPropertiesChanged(
                    network: android.net.Network,
                    linkProperties: android.net.LinkProperties,
                ) {
                    val strict = linkProperties.privateDnsServerName != null
                    PrivateDnsRule.next(status.status.value, strict)?.let(::setStatus)
                }
            }
        try {
            cm.registerDefaultNetworkCallback(callback)
            privateDnsCallback = callback
        } catch (e: RuntimeException) {
            Log.w(TAG, "cannot watch private DNS", e)
        }
    }

    private fun uidsOf(packages: Set<String>): Set<Int> =
        packages
            .mapNotNull {
                try {
                    packageManager.getPackageUid(it, 0)
                } catch (_: android.content.pm.PackageManager.NameNotFoundException) {
                    null
                }
            }.toSet()

    private fun readLoop(pfd: ParcelFileDescriptor) {
        val input = FileInputStream(pfd.fileDescriptor)
        val output = FileOutputStream(pfd.fileDescriptor)
        val buffer = ByteArray(MTU)
        val cm = getSystemService(ConnectivityManager::class.java)
        try {
            while (!Thread.currentThread().isInterrupted) {
                val n = input.read(buffer)
                if (n <= 0) continue
                val packet =
                    try {
                        IpPacket.parseUdp(buffer, n)
                    } catch (
                        @Suppress("TooGenericExceptionCaught") e: RuntimeException,
                    ) {
                        Log.w(TAG, "bad packet", e)
                        null
                    } ?: continue
                if (packet.destinationPort != DNS_PORT) continue
                val uid =
                    try {
                        cm
                            ?.getConnectionOwnerUid(
                                OsConstants.IPPROTO_UDP,
                                InetSocketAddress(packet.source, packet.sourcePort),
                                InetSocketAddress(packet.destination, packet.destinationPort),
                            )?.takeIf { it >= 0 }
                    } catch (
                        @Suppress("TooGenericExceptionCaught") e: RuntimeException,
                    ) {
                        Log.w(TAG, "uid lookup failed", e)
                        null
                    }
                if (!inFlight.tryAcquire()) continue // overloaded: drop, the app will retry
                scope.launch {
                    val reply =
                        try {
                            filter.handle(packet.payload, uid)
                        } finally {
                            inFlight.release()
                        } ?: return@launch
                    val bytes = IpPacket.buildReply(packet, reply)
                    synchronized(output) {
                        try {
                            output.write(bytes)
                        } catch (e: IOException) {
                            Log.w(TAG, "write failed", e)
                        }
                    }
                }
            }
        } catch (e: IOException) {
            Log.i(TAG, "tun closed: ${e.message}")
        }
    }

    /**
     * Chain: chosen server (Quad9 DoH by default) -> plain Quad9 -> the network's own DNS.
     * Blocking always happens on the phone first, so every step stays filtered.
     * The last steps keep the internet working on networks that block encrypted DNS.
     */
    private fun buildUpstream(server: DnsServer): UpstreamResolver {
        val quad9 = DohResolver(client, DnsServer.QUAD9_DOH)
        val primary: UpstreamResolver =
            when {
                server == DnsServer.QUAD9 -> quad9
                server.kind == DnsServer.Kind.DOH && DnsAddress.validDoh(server.address) ->
                    FallbackResolver(DohResolver(client, server.address.trim(), emptyMap()), quad9)
                server.kind == DnsServer.Kind.DOT && DnsAddress.validDot(server.address) ->
                    FallbackResolver(DotResolver(server.address.trim()), quad9)
                server.kind == DnsServer.Kind.PLAIN && DnsAddress.validPlain(server.address) ->
                    FallbackResolver(PlainResolver(InetAddress.getByName(server.address.trim())), quad9)
                else -> {
                    Log.w(TAG, "custom DNS server not valid; using Quad9")
                    quad9
                }
            }
        // Keeps the internet working where encrypted DNS is blocked. Blocking still happens on the phone first.
        val plainQuad9 = MultiPlainResolver { QUAD9_PLAIN }
        val networkDns = MultiPlainResolver { underlyingDnsServers() }
        return CircuitResolver(primary, FallbackResolver(plainQuad9, networkDns))
    }

    private fun underlyingDnsServers(): List<InetAddress> {
        val cm = getSystemService(ConnectivityManager::class.java) ?: return emptyList()
        @Suppress("DEPRECATION")
        return cm.allNetworks
            .filter { n ->
                val caps = cm.getNetworkCapabilities(n)
                caps != null && !caps.hasTransport(android.net.NetworkCapabilities.TRANSPORT_VPN)
            }.flatMap { cm.getLinkProperties(it)?.dnsServers.orEmpty() }
    }

    override fun onRevoke() {
        // Another VPN took the slot, or the user turned us off in system settings (plan §6).
        Log.i(TAG, "VPN revoked")
        VpnChecks.markRevoked(this)
        stopFilter(DnsStatus.OTHER_VPN)
        if (current.webProtection) showStoppedAlert()
        stopSelf()
    }

    override fun onDestroy() {
        if (tun != null || inForeground) stopFilter(DnsStatus.STOPPED)
        scope.cancel()
        super.onDestroy()
    }

    private fun stopFilter(newStatus: DnsStatus) {
        privateDnsCallback?.let {
            try {
                getSystemService(ConnectivityManager::class.java)?.unregisterNetworkCallback(it)
            } catch (e: IllegalArgumentException) {
                Log.w(TAG, "callback already gone", e)
            }
        }
        privateDnsCallback = null
        resumeJob?.cancel()
        resumeJob = null
        closeTunnel()
        inForeground = false
        runBlocking { recorder.flush() }
        status.set(newStatus)
        ProtectionTile.refresh(this)
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
    }

    /** One place for status changes: Home reads the holder, the tile and the notice are redrawn here. */
    private fun setStatus(newStatus: DnsStatus) {
        status.set(newStatus)
        ProtectionTile.refresh(this)
        if (inForeground) {
            try {
                @Suppress("MissingPermission") // notify() is a no-op without the permission
                androidx.core.app.NotificationManagerCompat.from(this).notify(NOTICE_ID, buildNotice())
            } catch (e: SecurityException) {
                Log.w(TAG, "notice update not allowed", e)
            }
        }
    }

    /** One alert when another app takes our place (user idea after QA B21). Gone when protection runs again. */
    private fun showStoppedAlert() {
        val open =
            packageManager.getLaunchIntentForPackage(packageName)?.let {
                PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE)
            }
        val turnOn =
            PendingIntent.getForegroundService(
                this,
                TURN_ON_REQUEST,
                Intent(this, LelapsVpnService::class.java).setAction(ACTION_TURN_ON_AGAIN),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
        notifier.show(
            eu.lelaps.core.alerts.Alert(
                key = STOPPED_ALERT,
                level = eu.lelaps.core.common.RiskLevel.CAUTION,
                title = getString(R.string.dns_stopped_title),
                text = getString(R.string.dns_stopped_text),
                contentIntent = open,
                action = eu.lelaps.core.alerts.AlertAction(getString(R.string.dns_fix_turn_on_again), turnOn),
            ),
        )
    }

    private fun buildNotice(): Notification {
        val open = packageManager.getLaunchIntentForPackage(packageName)
        val pending = open?.let { PendingIntent.getActivity(this, 0, it, PendingIntent.FLAG_IMMUTABLE) }
        val pausedUntil = current.pausedUntil
        val paused = status.status.value == DnsStatus.PAUSED && pausedUntil > clock.nowMillis()
        val title = if (paused) R.string.dns_notice_paused_title else R.string.dns_notice_title
        val text =
            if (paused) {
                getString(
                    R.string.dns_notice_paused_text,
                    java.text.DateFormat
                        .getTimeInstance(java.text.DateFormat.SHORT)
                        .format(java.util.Date(pausedUntil)),
                )
            } else {
                getString(R.string.dns_notice_text)
            }
        return NotificationCompat
            .Builder(this, AlertChannel.SERVICE.id)
            .setSmallIcon(R.drawable.ic_stat_lelaps)
            .setContentTitle(getString(title))
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setContentIntent(pending)
            .build()
    }

    private fun startForegroundNotice() {
        AndroidAlertNotifier.createChannels(this)
        val notification = buildNotice()
        ServiceCompat.startForeground(
            this,
            NOTICE_ID,
            notification,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SYSTEM_EXEMPTED
            } else {
                0
            },
        )
        inForeground = true
    }

    companion object {
        /** Our filter holds the VPN slot right now (same process as the app). */
        @Volatile
        var running = false
            private set

        private const val TAG = "Vpn"
        const val ACTION_START = "eu.lelaps.dns.START"
        const val ACTION_STOP = "eu.lelaps.dns.STOP"
        private const val ACTION_TURN_ON_AGAIN = "eu.lelaps.dns.TURN_ON_AGAIN"
        private const val STOPPED_ALERT = "protection-stopped"
        private const val TURN_ON_REQUEST = 4202
        private const val TUN_V4 = "10.111.222.1"
        private const val DNS_V4 = "10.111.222.2"
        private const val TUN_V6 = "fd66:6c70:7300::1"
        private const val DNS_V6 = "fd66:6c70:7300::2"
        private const val DNS_PORT = 53
        private const val MTU = 1500
        private const val MAX_PARALLEL = 32
        private const val MAX_IN_FLIGHT = 256
        private const val NOTICE_ID = 4201
        private const val FLUSH_MS = 30_000L
        private const val RESUME_CHECK_MS = 5_000L
        private val QUAD9_PLAIN = listOf("9.9.9.9", "149.112.112.112").map { InetAddress.getByName(it) }

        fun start(context: Context) {
            if (!VpnChecks.hasConsent(context)) return
            context.startForegroundService(Intent(context, LelapsVpnService::class.java).setAction(ACTION_START))
        }

        fun stop(context: Context) {
            try {
                context.startService(Intent(context, LelapsVpnService::class.java).setAction(ACTION_STOP))
            } catch (e: IllegalStateException) {
                Log.w(TAG, "stop from background ignored", e)
            }
        }
    }
}

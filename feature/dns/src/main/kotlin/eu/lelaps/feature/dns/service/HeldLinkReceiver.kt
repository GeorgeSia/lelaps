package eu.lelaps.feature.dns.service

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import dagger.hilt.android.AndroidEntryPoint
import eu.lelaps.core.alerts.AlertNotifier
import eu.lelaps.core.common.Log
import eu.lelaps.core.data.settings.DangerMemory
import eu.lelaps.core.data.settings.SettingsRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import javax.inject.Inject

/** "Open anyway" on the stopped-link notice (Phase 30): the site of a dangerous message opens again. */
@AndroidEntryPoint
class HeldLinkReceiver : BroadcastReceiver() {
    @Inject lateinit var settings: SettingsRepository

    @Inject lateinit var notifier: AlertNotifier

    override fun onReceive(
        context: Context,
        intent: Intent,
    ) {
        val domain = intent.getStringExtra(EXTRA_DOMAIN) ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                settings.update { DangerMemory.release(it, domain) }
                // Warning level so it shows in release builds too (no site name: user data).
                Log.w(TAG, "a stopped site was released with Open anyway")
                notifier.cancel(NOTICE_KEY)
            } finally {
                pending.finish()
            }
        }
    }

    companion object {
        const val NOTICE_KEY = "held-link"
        private const val TAG = "HeldLink"
        private const val EXTRA_DOMAIN = "domain"
        private const val ACTION = "eu.lelaps.dns.OPEN_ANYWAY"

        fun release(
            context: Context,
            domain: String,
        ): PendingIntent =
            PendingIntent.getBroadcast(
                context,
                domain.hashCode(),
                Intent(context, HeldLinkReceiver::class.java).setAction(ACTION).putExtra(EXTRA_DOMAIN, domain),
                PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
            )
    }
}

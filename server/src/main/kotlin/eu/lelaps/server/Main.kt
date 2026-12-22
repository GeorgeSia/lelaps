package eu.lelaps.server

import eu.lelaps.core.common.Clock
import eu.lelaps.core.common.DefaultDispatcherProvider
import eu.lelaps.core.common.Log
import eu.lelaps.core.common.Outcome
import eu.lelaps.core.rules.EnvelopeSigner
import io.ktor.server.engine.embeddedServer
import io.ktor.server.netty.Netty
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.slf4j.LoggerFactory
import java.io.File
import kotlin.system.exitProcess

private const val EXPORT_EVERY_MS = 6L * 60 * 60 * 1000

fun main() {
    val logger = LoggerFactory.getLogger("lelaps")
    Log.sink =
        Log.Sink { level, tag, message, error ->
            val text = "$tag: $message"
            when (level) {
                Log.Level.DEBUG -> logger.debug(text, error)
                Log.Level.INFO -> logger.info(text, error)
                Log.Level.WARN -> logger.warn(text, error)
                Log.Level.ERROR -> logger.error(text, error)
            }
        }
    val config =
        when (val c = Config.fromEnv(System.getenv())) {
            is Outcome.Success -> c.value
            is Outcome.Failure -> {
                logger.error("config: {}", c.error.message)
                exitProcess(1)
            }
        }
    val decoder =
        when (config.integrity) {
            IntegrityMode.GOOGLE ->
                GoogleDecoder(config.packageName, config.googleCredentials!!, DefaultDispatcherProvider)
            IntegrityMode.LOCAL_TEST -> {
                logger.warn("LOCAL TEST MODE: Play Integrity is not checked")
                LocalTestDecoder(config.packageName, Clock.SYSTEM)
            }
        }
    val deps =
        Deps(
            store = Store.open(File(config.dataDir, "lelaps.sqlite")),
            decoder = decoder,
            policy = IntegrityPolicy(config.packageName, config.certificates),
            reporters = ReporterKeys(config.reporterSecret),
            exporter = Exporter(EnvelopeSigner(config.signingKeyId, config.signingKey), File(config.dataDir, "export")),
            adminToken = config.adminToken,
            clock = Clock.SYSTEM,
            senders = SenderNetworks(config.trustedProxies),
            guard =
                Guard(
                    Clock.SYSTEM,
                    GuardLimits(
                        checksPerDay = config.integrityDailyMax,
                        onePhonePerNetwork = config.onePhonePerNetwork,
                    ),
                ),
        )
    embeddedServer(Netty, port = config.port) {
        lelaps(deps)
        launch {
            while (true) {
                deps.exporter.run(deps.store, deps.clock.nowMillis()).let { r ->
                    when (r) {
                        is Outcome.Success -> Log.i("Export", "lists written: ${r.value.size}")
                        is Outcome.Failure -> Log.error("Export", r.error)
                    }
                }
                delay(EXPORT_EVERY_MS)
            }
        }
    }.start(wait = true)
}

package eu.lelaps.core.common

import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers

/** Inject this instead of using [Dispatchers] directly, so tests can swap dispatchers. */
interface DispatcherProvider {
    val io: CoroutineDispatcher
    val default: CoroutineDispatcher
    val main: CoroutineDispatcher
}

object DefaultDispatcherProvider : DispatcherProvider {
    override val io: CoroutineDispatcher = Dispatchers.IO
    override val default: CoroutineDispatcher = Dispatchers.Default
    override val main: CoroutineDispatcher get() = Dispatchers.Main
}

/** Time source. Tests use a fixed clock. */
fun interface Clock {
    fun nowMillis(): Long

    companion object {
        val SYSTEM = Clock { System.currentTimeMillis() }
    }
}

/**
 * Logging facade. Android wires [sink] to android.util.Log in debug builds only.
 * Never log user data: phone numbers, message text, full URLs, emails, passwords.
 * Use [Redact] for anything that comes from the user.
 */
object Log {
    enum class Level { DEBUG, INFO, WARN, ERROR }

    fun interface Sink {
        fun write(
            level: Level,
            tag: String,
            message: String,
            error: Throwable?,
        )
    }

    @Volatile
    var sink: Sink = Sink { _, _, _, _ -> }

    fun d(
        tag: String,
        message: String,
    ) = sink.write(Level.DEBUG, tag, message, null)

    fun i(
        tag: String,
        message: String,
    ) = sink.write(Level.INFO, tag, message, null)

    fun w(
        tag: String,
        message: String,
        error: Throwable? = null,
    ) = sink.write(Level.WARN, tag, message, error)

    fun e(
        tag: String,
        message: String,
        error: Throwable? = null,
    ) = sink.write(Level.ERROR, tag, message, error)

    fun error(
        tag: String,
        error: AppError,
    ) = sink.write(Level.ERROR, tag, "${error.javaClass.simpleName}: ${error.message}", error.cause)
}

/** Helpers that strip user data before logging. */
object Redact {
    /** "+306912345678" -> "+30******78" */
    fun phone(number: String?): String {
        if (number.isNullOrBlank()) return "<none>"
        val digits = number.filter { it.isDigit() || it == '+' }
        if (digits.length <= 5) return "***"
        return digits.take(3) + "*".repeat(digits.length - 5) + digits.takeLast(2)
    }

    /** Keeps only the host: "https://evil.example/login?id=1" -> "evil.example" */
    fun url(url: String?): String {
        if (url.isNullOrBlank()) return "<none>"
        val noScheme = url.substringAfter("://", url)
        return noScheme.substringBefore('/').substringBefore('?').substringBefore('#').substringAfter('@')
    }

    fun text(text: String?): String = if (text == null) "<none>" else "<text ${text.length} chars>"
}

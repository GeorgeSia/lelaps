package eu.lelaps.core.common

/**
 * Result of an operation that can fail. Used across module borders instead of exceptions.
 */
sealed interface Outcome<out T> {
    data class Success<out T>(val value: T) : Outcome<T>

    data class Failure(val error: AppError) : Outcome<Nothing>

    val isSuccess: Boolean get() = this is Success

    fun getOrNull(): T? = (this as? Success)?.value

    fun errorOrNull(): AppError? = (this as? Failure)?.error
}

inline fun <T, R> Outcome<T>.map(transform: (T) -> R): Outcome<R> =
    when (this) {
        is Outcome.Success -> Outcome.Success(transform(value))
        is Outcome.Failure -> this
    }

inline fun <T, R> Outcome<T>.flatMap(transform: (T) -> Outcome<R>): Outcome<R> =
    when (this) {
        is Outcome.Success -> transform(value)
        is Outcome.Failure -> this
    }

inline fun <T> Outcome<T>.getOrElse(fallback: (AppError) -> T): T =
    when (this) {
        is Outcome.Success -> value
        is Outcome.Failure -> fallback(error)
    }

inline fun <T> Outcome<T>.onFailure(action: (AppError) -> Unit): Outcome<T> {
    if (this is Outcome.Failure) action(error)
    return this
}

/** Runs [block] and turns exceptions into [Outcome.Failure]. Cancellation is rethrown. */
inline fun <T> outcomeOf(block: () -> T): Outcome<T> =
    try {
        Outcome.Success(block())
    } catch (e: kotlin.coroutines.cancellation.CancellationException) {
        throw e
    } catch (e: java.io.IOException) {
        Outcome.Failure(AppError.Io(e.message ?: "I/O error", e))
    } catch (e: IllegalArgumentException) {
        Outcome.Failure(AppError.Invalid(e.message ?: "invalid input", e))
    } catch (
        @Suppress("TooGenericExceptionCaught") e: Exception,
    ) {
        Outcome.Failure(AppError.Unknown(e.message ?: e.javaClass.simpleName, e))
    }

/** Error model. [message] is for logs only and must not contain user data. */
sealed class AppError(
    open val message: String,
    open val cause: Throwable? = null,
) {
    data class Network(override val message: String, override val cause: Throwable? = null) : AppError(message, cause)

    data class Io(override val message: String, override val cause: Throwable? = null) : AppError(message, cause)

    data class Parse(override val message: String, override val cause: Throwable? = null) : AppError(message, cause)

    data class Invalid(override val message: String, override val cause: Throwable? = null) : AppError(message, cause)

    data class Security(override val message: String) : AppError(message)

    data class NotFound(override val message: String) : AppError(message)

    data class Unavailable(override val message: String) : AppError(message)

    data class Unknown(override val message: String, override val cause: Throwable? = null) : AppError(message, cause)
}

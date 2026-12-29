package com.bidunnn.musehub.core.common

sealed interface AppError {
    val message: String

    data class Validation(override val message: String) : AppError
    data class Security(override val message: String) : AppError
    data class Network(override val message: String) : AppError
    data class NotFound(override val message: String) : AppError
    data class Io(override val message: String, val cause: Throwable? = null) : AppError
    data class Unsupported(override val message: String) : AppError
}

sealed interface AppResult<out T> {
    data class Success<T>(val value: T) : AppResult<T>
    data class Failure(val error: AppError) : AppResult<Nothing>

    fun getOrNull(): T? = (this as? Success)?.value
}

inline fun <T, R> AppResult<T>.map(transform: (T) -> R): AppResult<R> = when (this) {
    is AppResult.Success -> AppResult.Success(transform(value))
    is AppResult.Failure -> this
}

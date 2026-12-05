package com.example.chatagent.feature.chat.application

import kotlinx.coroutines.CancellationException

/** Optional fallback must never convert cancellation into another inference request. */
internal inline fun <T> cancellableResult(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (error: CancellationException) {
    throw error
} catch (error: Exception) {
    Result.failure(error)
}

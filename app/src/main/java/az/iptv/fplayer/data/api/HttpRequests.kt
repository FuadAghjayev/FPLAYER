package az.iptv.fplayer.data.api

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException

/** Cancels both connection setup and body reads when the owning screen/request is cancelled. */
internal suspend fun Call.awaitText(): String = suspendCancellableCoroutine { continuation ->
    continuation.invokeOnCancellation { cancel() }
    enqueue(object : Callback {
        override fun onFailure(call: Call, e: IOException) {
            if (continuation.isActive) continuation.resumeWith(Result.failure(e))
        }

        override fun onResponse(call: Call, response: Response) {
            response.use {
                if (!continuation.isActive) return
                val result = runCatching {
                    if (!response.isSuccessful) error("HTTP ${response.code}")
                    response.body?.string() ?: error("Boş cavab")
                }
                if (continuation.isActive) continuation.resumeWith(result)
            }
        }
    })
}

/** Result must never turn coroutine cancellation into an ordinary server failure. */
internal inline fun <T> cancellableResult(block: () -> T): Result<T> = try {
    Result.success(block())
} catch (cancelled: CancellationException) {
    throw cancelled
} catch (error: Exception) {
    Result.failure(error)
}

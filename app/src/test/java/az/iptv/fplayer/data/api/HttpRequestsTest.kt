package az.iptv.fplayer.data.api

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.async
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.SocketPolicy
import org.junit.Assert.*
import org.junit.Test
import java.util.concurrent.TimeUnit

class HttpRequestsTest {
    @Test fun cancellingRequestClosesTheUnderlyingHttpCall() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setSocketPolicy(SocketPolicy.NO_RESPONSE))
            val client = OkHttpClient()
            val call = client.newCall(Request.Builder().url(server.url("/playlist")).build())
            val request = async(start = CoroutineStart.UNDISPATCHED) { call.awaitText() }
            assertNotNull(server.takeRequest(5, TimeUnit.SECONDS))
            request.cancelAndJoin()
            assertTrue(call.isCanceled())
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }

    @Test fun successfulBodyAndHttpErrorsAreReported() = runBlocking {
        MockWebServer().use { server ->
            val client = OkHttpClient()
            server.enqueue(MockResponse().setBody("#EXTM3U"))
            val url = server.url("/playlist")
            assertEquals("#EXTM3U", client.newCall(Request.Builder().url(url).build()).awaitText())
            server.enqueue(MockResponse().setResponseCode(503))
            val result = cancellableResult { client.newCall(Request.Builder().url(url).build()).awaitText() }
            assertEquals("HTTP 503", result.exceptionOrNull()?.message)
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }

    @Test(expected = CancellationException::class)
    fun cancellationIsNeverReturnedAsAnOrdinaryFailure() {
        cancellableResult<Unit> { throw CancellationException("screen left") }
    }
}

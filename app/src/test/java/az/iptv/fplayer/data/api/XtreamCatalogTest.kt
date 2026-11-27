package az.iptv.fplayer.data.api

import az.iptv.fplayer.data.model.Channel
import az.iptv.fplayer.data.model.ChannelContentType
import az.iptv.fplayer.data.model.XtreamConfig
import kotlinx.coroutines.runBlocking
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.Dispatcher
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import okhttp3.mockwebserver.RecordedRequest
import org.junit.Assert.*
import org.junit.Test

class XtreamCatalogTest {
    @Test fun loadsEverySeriesWithoutFetchingAllEpisodes() = runBlocking {
        MockWebServer().use { server ->
            server.dispatcher = object : Dispatcher() {
                override fun dispatch(request: RecordedRequest): MockResponse = MockResponse().setBody(
                    when (request.requestUrl?.queryParameter("action")) {
                        "get_series_categories" -> """[{"category_id":"1","category_name":"Series"}]"""
                        "get_series" -> (1..25).joinToString(",", "[", "]") {
                            """{"series_id":$it,"name":"Series $it","category_id":"1"}"""
                        }
                        else -> "[]"
                    }
                )
            }
            val client = OkHttpClient()
            val groups = XtreamApi.loadChannels(XtreamConfig(server.url("/").toString(), "user", "pass"), client)
            val series = groups.flatMap { it.channels }
            assertEquals(25, series.size)
            assertEquals(25, series.last().seriesId)
            assertTrue(series.all { it.contentType == ChannelContentType.SERIES })
            assertEquals(6, server.requestCount)
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }

    @Test fun loadsSelectedSeriesEpisodesInSeasonOrder() = runBlocking {
        MockWebServer().use { server ->
            server.enqueue(MockResponse().setBody("""
                {"episodes":{
                  "10":[{"id":1001,"episode_num":1,"title":"Later","container_extension":"mkv"}],
                  "2":[{"id":201,"episode_num":1,"title":"Second"}],
                  "1":[{"id":101,"episode_num":1,"title":"Pilot"}]
                }}
            """.trimIndent()))
            val client = OkHttpClient()
            val series = Channel("series_77", "Show", "", contentType = ChannelContentType.SERIES, seriesId = 77)
            val episodes = XtreamApi.loadSeriesEpisodes(XtreamConfig(server.url("/").toString(), "user", "pass"), series, client)
            assertEquals(listOf("series_77_101", "series_77_201", "series_77_1001"), episodes.map { it.id })
            assertTrue(episodes.first().name.contains("S01E01"))
            assertTrue(episodes.last().url.endsWith("/1001.mkv"))
            assertTrue(episodes.all { it.seriesId == null })
            assertEquals("77", server.takeRequest().requestUrl?.queryParameter("series_id"))
            client.connectionPool.evictAll()
            client.dispatcher.executorService.shutdown()
        }
    }
}

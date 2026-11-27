package az.iptv.fplayer.data.repository

import android.content.Context
import az.iptv.fplayer.data.api.XtreamApi
import az.iptv.fplayer.data.api.awaitText
import az.iptv.fplayer.data.api.cancellableResult
import az.iptv.fplayer.data.cache.ChannelCacheStore
import az.iptv.fplayer.data.model.ChannelGroup
import az.iptv.fplayer.data.model.Channel
import az.iptv.fplayer.data.model.ProgramInfo
import az.iptv.fplayer.data.model.XtreamConfig
import az.iptv.fplayer.data.parser.M3uParser
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.util.concurrent.TimeUnit

class ChannelRepository(context: Context) {

    private val client = OkHttpClient.Builder()
        .connectTimeout(30, TimeUnit.SECONDS)
        .readTimeout(75, TimeUnit.SECONDS)
        .callTimeout(90, TimeUnit.SECONDS)
        .retryOnConnectionFailure(true)
        .build()
    private val cache = ChannelCacheStore(context.applicationContext)

    suspend fun loadM3u(url: String): Result<List<ChannelGroup>> = withContext(Dispatchers.IO) {
        cancellableResult {
            val req = Request.Builder()
                .url(url)
                .header("Accept", "*/*")
                .header("User-Agent", "VLC/3.0.20 LibVLC/3.0.20")
                .build()
            client.newCall(req).awaitText().let { content ->
                M3uParser.parse(content).also { groups ->
                    if (groups.sumOf { it.channels.size } == 0) error("M3U kanal tapilmadi")
                    cache.save(m3uCacheKey(url), groups)
                }
            }
        }
    }

    suspend fun loadCachedM3u(url: String): Result<List<ChannelGroup>> = withContext(Dispatchers.IO) {
        cancellableResult {
            cache.load(m3uCacheKey(url)) ?: error("Cache yoxdur")
        }
    }

    suspend fun loadXtream(config: XtreamConfig): Result<List<ChannelGroup>> =
        withContext(Dispatchers.IO) {
            cancellableResult {
                XtreamApi.loadChannels(config, client).also {
                    cache.save(xtreamCacheKey(config), it)
                }
            }
        }

    suspend fun loadCachedXtream(config: XtreamConfig): Result<List<ChannelGroup>> =
        withContext(Dispatchers.IO) {
            cancellableResult {
                cache.load(xtreamCacheKey(config)) ?: error("Cache yoxdur")
            }
        }

    suspend fun loadXtreamProgram(config: XtreamConfig, streamId: Int): Result<ProgramInfo?> =
        withContext(Dispatchers.IO) {
            cancellableResult {
                XtreamApi.fetchCurrentProgram(config, streamId, client)
            }
        }

    suspend fun loadSeriesEpisodes(config: XtreamConfig, series: Channel): Result<List<Channel>> =
        withContext(Dispatchers.IO) { cancellableResult { XtreamApi.loadSeriesEpisodes(config, series, client) } }

    private fun m3uCacheKey(url: String): String = "M3U_V4|${url.trim()}"

    private fun xtreamCacheKey(config: XtreamConfig): String =
        "XTREAM_CATALOG_V2|${config.serverUrl.trim()}|${config.username.trim()}"
}

package az.iptv.fplayer.player

import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import az.iptv.fplayer.FPlayerApp
import az.iptv.fplayer.data.model.WatchProgress
import az.iptv.fplayer.data.model.watchHistoryKey
import az.iptv.fplayer.data.preferences.AppPreferences
import az.iptv.fplayer.data.preferences.PlaylistProfile
import az.iptv.fplayer.data.preferences.PlaylistType
import az.iptv.fplayer.ui.screen.PlayerScreen
import az.iptv.fplayer.ui.theme.FPLAYERTheme
import az.iptv.fplayer.viewmodel.LoadState
import az.iptv.fplayer.viewmodel.PlayerViewModel
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.*
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

class VodResumeSessionTest {
    @get:Rule val compose = createComposeRule()

    @Test fun actualPlayerRestoresPositionAcrossRecreatedViewModelsAndScreens() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FPlayerApp
        val folder = File(app.cacheDir, "movie").apply { mkdirs() }
        val fixture = File(folder, "resume-fixture.wav")
        val bytes = 16_000 * 120 * 2
        val wave = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN)
        wave.put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray())
        wave.putInt(16).putShort(1).putShort(1).putInt(16_000).putInt(32_000).putShort(2).putShort(16)
        wave.put("data".toByteArray()).putInt(bytes)
        fixture.writeBytes(wave.array())
        val stores = mutableListOf<ViewModelStore>()
        val factory = ViewModelProvider.AndroidViewModelFactory.getInstance(app)
        fun newModel(): PlayerViewModel {
            val store = ViewModelStore().also(stores::add)
            return ViewModelProvider(store, factory)[PlayerViewModel::class.java]
        }
        val visible = mutableStateOf(true)
        val model = mutableStateOf<PlayerViewModel?>(null)
        var historyId: String? = null
        var profileId: String? = null
        MockWebServer().use { server ->
            try {
                server.enqueue(MockResponse().setBody("#EXTM3U\n#EXTINF:-1 tvg-id=\"resume-fixture\" group-title=\"Movies\",Resume Fixture\n${fixture.toURI()}\n"))
                val profile = PlaylistProfile("resume-test-${System.nanoTime()}", "Resume test", PlaylistType.M3U,
                    m3uUrl = server.url("/playlist.m3u").toString())
                profileId = profile.id
                compose.runOnUiThread {
                    model.value = newModel()
                    model.value!!.savePlaylistAndLoad(profile)
                }
                compose.waitUntil(10_000) { model.value!!.loadState.value is LoadState.Success }
                val channel = model.value!!.currentChannel.value!!
                val key = watchHistoryKey(profile.id, channel)
                historyId = key
                app.watchHistory.record(key, WatchProgress(20_000, 120_000, System.currentTimeMillis()))
                runBlocking { assertEquals(20_000L, app.watchHistory.resumePosition(key)) }
                compose.setContent {
                    if (visible.value) FPLAYERTheme { PlayerScreen(onNavigateToPlaylist = {}, vm = model.value!!) }
                }
                // The periodic save proves the first session actually starts at the saved 20s position.
                compose.waitUntil(18_000) { (model.value!!.watchHistory.value[key]?.positionMs ?: 0L) >= 27_000 }
                compose.runOnIdle { visible.value = false }
                compose.waitForIdle()
                val firstPosition = runBlocking { app.watchHistory.resumePosition(key) }
                assertTrue(firstPosition >= 27_000)
                compose.runOnUiThread {
                    stores.first().clear()
                    model.value = newModel()
                    visible.value = true
                }
                // A fresh ViewModel loads the cached playlist and the persisted position automatically.
                compose.waitUntil(18_000) {
                    (model.value!!.watchHistory.value[key]?.positionMs ?: 0L) >= firstPosition + 7_000
                }
                assertTrue(model.value!!.playbackState.value is PlaybackState.Playing)
            } finally {
                compose.runOnUiThread {
                    visible.value = false
                }
                compose.waitForIdle()
                compose.runOnUiThread { stores.forEach { it.clear() } }
                historyId?.let { key ->
                    app.watchHistory.record(key, WatchProgress(0, 0, 0), ended = true)
                    runBlocking { app.watchHistory.resumePosition(key) }
                }
                profileId?.let { id -> runBlocking { AppPreferences(app).deletePlaylist(id) } }
                fixture.delete()
            }
        }
    }
}

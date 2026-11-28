package az.iptv.fplayer.ui

import android.graphics.Bitmap
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelStore
import androidx.test.platform.app.InstrumentationRegistry
import az.iptv.fplayer.FPlayerApp
import az.iptv.fplayer.data.preferences.AppPreferences
import az.iptv.fplayer.data.preferences.PlaylistProfile
import az.iptv.fplayer.data.preferences.PlaylistType
import az.iptv.fplayer.player.PlaybackState
import az.iptv.fplayer.ui.screen.PlayerScreen
import az.iptv.fplayer.ui.theme.FPLAYERTheme
import az.iptv.fplayer.viewmodel.LoadState
import az.iptv.fplayer.viewmodel.PlayerViewModel
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder

@OptIn(ExperimentalTestApi::class)
class PlayerNavigationTest {
    @get:Rule val compose = createComposeRule()

    @Test fun leftOpensChannelListWithAndWithoutInfobarAndRestoresCurrentChannelFocus() {
        val app = InstrumentationRegistry.getInstrumentation().targetContext.applicationContext as FPlayerApp
        val store = ViewModelStore()
        val visible = mutableStateOf(true)
        val fixture = File(app.cacheDir, "navigation-fixture.wav")
        val bytes = 16_000 * 60 * 2
        val wave = ByteBuffer.allocate(44 + bytes).order(ByteOrder.LITTLE_ENDIAN)
        wave.put("RIFF".toByteArray()).putInt(36 + bytes).put("WAVEfmt ".toByteArray())
        wave.putInt(16).putShort(1).putShort(1).putInt(16_000).putInt(32_000).putShort(2).putShort(16)
        wave.put("data".toByteArray()).putInt(bytes)
        fixture.writeBytes(wave.array())
        lateinit var vm: PlayerViewModel
        val profile = PlaylistProfile("navigation-${System.nanoTime()}", "Navigation test", PlaylistType.M3U)
        MockWebServer().use { server ->
            try {
                server.enqueue(MockResponse().setBody("""
                    #EXTM3U
                    #EXTINF:-1 tvg-id="news" group-title="News",World News HD
                    ${fixture.toURI()}
                    #EXTINF:-1 tvg-id="sports" group-title="News",Sports HD
                    ${fixture.toURI()}
                """.trimIndent()))
                val preparedProfile = profile.copy(m3uUrl = server.url("/playlist.m3u").toString())
                compose.runOnUiThread {
                    vm = ViewModelProvider(store, ViewModelProvider.AndroidViewModelFactory.getInstance(app))[PlayerViewModel::class.java]
                    vm.savePlaylistAndLoad(preparedProfile)
                }
                compose.waitUntil(10_000) { vm.loadState.value is LoadState.Success && vm.visibleChannels.value.size == 2 }
                // Show the actual player plus real audio metadata: previously this swallowed LEFT.
                compose.setContent { if (visible.value) FPLAYERTheme { PlayerScreen(onNavigateToPlaylist = {}, vm = vm) } }
                compose.waitUntil(10_000) { vm.playbackState.value is PlaybackState.Playing }
                compose.runOnIdle {
                    vm.hideSidebar()
                    vm.showOsd()
                }
                compose.onNodeWithTag("channel-info-card").assertIsDisplayed()
                press(Key.DirectionLeft)
                compose.onNodeWithTag("channel-list-panel").assertIsDisplayed().assertWidthIsEqualTo(340.dp)
                compose.onNodeWithTag("channel-info-card").assertDoesNotExist()
                compose.runOnIdle { assertFalse(vm.osdVisible.value) }
                savePreview("premiumtv-channel-list.png")

                press(Key.DirectionLeft)
                compose.onNodeWithTag("channel-categories-panel").assertIsDisplayed()
                savePreview("premiumtv-categories.png")
                press(Key.Back)
                compose.onNodeWithTag("channel-guide").assertDoesNotExist()
                press(Key.DirectionLeft)
                compose.onNodeWithTag("channel-list-panel").assertIsDisplayed()
                press(Key.DirectionDown)
                press(Key.DirectionCenter)
                compose.waitUntil { vm.currentChannel.value?.name == "Sports HD" }
                compose.onNodeWithTag("channel-guide").assertDoesNotExist()
                press(Key.DirectionLeft)
                compose.onNodeWithTag("channel-row-${vm.currentChannel.value!!.stableKey}").assertIsSelected()
                press(Key.Back)
                compose.runOnIdle { vm.hideOsd() }
                press(Key.DirectionCenter)
                compose.onNodeWithTag("channel-list-panel").assertIsDisplayed()
                compose.runOnIdle { assertTrue(vm.sidebarVisible.value) }
            } finally {
                compose.runOnUiThread { visible.value = false }
                compose.waitForIdle()
                compose.runOnUiThread { store.clear() }
                runBlocking { AppPreferences(app).deletePlaylist(profile.id) }
                fixture.delete()
            }
        }
    }

    private fun press(key: Key) {
        compose.onRoot().performKeyInput { pressKey(key) }
        compose.waitForIdle()
    }

    private fun savePreview(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        File(context.getExternalFilesDir(null), name).outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}

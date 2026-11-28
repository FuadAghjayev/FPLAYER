package az.iptv.fplayer.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertHeightIsEqualTo
import androidx.compose.ui.test.assertWidthIsEqualTo
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import az.iptv.fplayer.data.model.Channel
import az.iptv.fplayer.data.model.ChannelContentType
import az.iptv.fplayer.data.model.ProgramInfo
import az.iptv.fplayer.player.MediaTrackOption
import az.iptv.fplayer.player.MediaTracks
import az.iptv.fplayer.player.PlaybackState
import az.iptv.fplayer.player.VideoInfo
import az.iptv.fplayer.ui.component.ChannelInfoOsd
import az.iptv.fplayer.ui.theme.FPLAYERTheme
import org.junit.Rule
import org.junit.Test
import java.io.File

class ChannelInfoOsdTest {
    @get:Rule val compose = createComposeRule()

    @Test fun compactCardKeepsAudioSubtitlesAndMetadataVisible() {
        showCard(compact = true)
        for (label in listOf("World News HD", "LIVE", "1920×1080", "ENGLISH", "Off")) {
            compose.onNodeWithText(label, substring = true).assertIsDisplayed()
        }
        compose.onNodeWithTag("channel-info-card").assertHeightIsEqualTo(92.dp)
        savePreview("osd-compact.png")
    }

    @Test fun minimalCardShowsProgramAndKeepsDescriptionOutOfTheInfobar() {
        showCard()
        for (label in listOf("World News HD", "Evening report", "50 FPS")) {
            compose.onNodeWithText(label, substring = true).assertIsDisplayed()
        }
        compose.onNodeWithText("Today's stories from around the world.").assertDoesNotExist()
        compose.onNodeWithTag("channel-info-card")
            .assertHeightIsEqualTo(104.dp).assertWidthIsEqualTo(460.dp)
        savePreview("osd-wide.png")
    }

    @Test fun lateEpgWithLongTitleAndDescriptionNeverResizesCard() {
        val program = mutableStateOf<ProgramInfo?>(null)
        showCard(program = program)
        compose.onNodeWithTag("channel-info-card")
            .assertHeightIsEqualTo(104.dp).assertWidthIsEqualTo(460.dp)
        val title = "A very long program title ".repeat(30)
        compose.runOnIdle {
            val now = System.currentTimeMillis() / 1000L
            program.value = ProgramInfo(title, "Long description ".repeat(100), "20:00", "21:00", now - 1800, now + 1800)
        }
        compose.onNodeWithText(title).assertIsDisplayed()
        compose.onNodeWithTag("channel-info-card")
            .assertHeightIsEqualTo(104.dp).assertWidthIsEqualTo(460.dp)
    }

    @Test fun pausedMovieIsLabelledPausedInsteadOfLive() {
        showCard(state = PlaybackState.Paused, contentType = ChannelContentType.MOVIE)
        compose.onNodeWithText("PAUSE").assertIsDisplayed()
        compose.onNodeWithText("LIVE").assertDoesNotExist()
    }

    private fun showCard(
        compact: Boolean = false,
        state: PlaybackState = PlaybackState.Playing,
        contentType: ChannelContentType = ChannelContentType.TV,
        program: State<ProgramInfo?>? = null
    ) {
        val now = System.currentTimeMillis() / 1000L
        compose.setContent {
            FPLAYERTheme {
                Box(Modifier.fillMaxSize().background(Color(0xFF263544)), contentAlignment = Alignment.BottomCenter) {
                    Box(Modifier.requiredSize(if (compact) 380.dp else 900.dp, 330.dp), contentAlignment = Alignment.BottomCenter) {
                        ChannelInfoOsd(
                            visible = true,
                            channel = Channel("news", "World News HD", "", group = "WORLD · NEWS", isFavorite = true, contentType = contentType),
                            videoInfo = VideoInfo(1920, 1080, 50f, "avc"),
                            mediaTracks = MediaTracks(
                                audioTracks = listOf(MediaTrackOption("en", "ENGLISH", true), MediaTrackOption("az", "AZ")),
                                subtitleTracks = listOf(MediaTrackOption("cc", "ENGLISH"))
                            ),
                            programInfo = if (program != null) program.value else ProgramInfo(
                                "Evening report", "Today's stories from around the world.", "20:00", "21:00",
                                now - 1800, now + 1800
                            ),
                            playbackState = state,
                            channelIndex = 12,
                            totalChannels = 128,
                            compactMode = compact
                        )
                    }
                }
            }
        }
        compose.waitForIdle()
    }

    private fun savePreview(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val file = File(context.getExternalFilesDir(null), name)
        file.outputStream().use { stream ->
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, stream)
        }
    }
}

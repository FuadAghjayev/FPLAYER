package az.iptv.fplayer.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.unit.dp
import androidx.test.platform.app.InstrumentationRegistry
import az.iptv.fplayer.data.preferences.PlaylistProfile
import az.iptv.fplayer.data.preferences.PlaylistType
import az.iptv.fplayer.ui.screen.PlaylistHomeHero
import az.iptv.fplayer.ui.text.appTexts
import az.iptv.fplayer.ui.theme.FPLAYERTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import java.io.File

class PlaylistHomeHeroTest {
    @get:Rule val compose = createComposeRule()
    private val texts = appTexts("EN")

    @Test fun emptyHomeOffersSourceSetup() {
        var adds = 0
        showHero(onAdd = { adds++ })
        compose.onNodeWithText(texts.homeTitle).assertIsDisplayed()
        compose.onNodeWithText(texts.watch).assertDoesNotExist()
        compose.onNodeWithText(texts.addPlaylist).performClick()
        assertEquals(1, adds)
        savePreview("veyzuno-home-empty.png")
    }

    @Test fun savedHomeOpensActivePlaylist() {
        var watches = 0
        var adds = 0
        showHero(
            profile = PlaylistProfile("home", "My cinema", PlaylistType.XTREAM),
            onWatch = { watches++ },
            onAdd = { adds++ }
        )
        compose.onNodeWithText("My cinema").assertIsDisplayed()
        compose.onNodeWithText(texts.readyToWatch).assertIsDisplayed()
        compose.onNodeWithText(texts.watch).performClick()
        assertEquals(1, watches)
        assertEquals(0, adds)
        savePreview("veyzuno-home-saved.png")
    }

    @Test fun loadingPreventsRepeatedSourceRequests() {
        showHero(isLoading = true)
        compose.onNodeWithText(texts.loading).assertIsDisplayed().assertIsNotEnabled()
        compose.onNodeWithText(texts.addPlaylist).assertDoesNotExist()
    }

    private fun showHero(
        profile: PlaylistProfile? = null,
        isLoading: Boolean = false,
        onWatch: () -> Unit = {},
        onAdd: () -> Unit = {}
    ) {
        compose.setContent {
            FPLAYERTheme {
                Box(Modifier.fillMaxSize().background(Color(0xFF0B1018)).padding(40.dp)) {
                    PlaylistHomeHero(texts, profile, if (profile == null) 0 else 1, isLoading, onWatch, onAdd)
                }
            }
        }
    }

    private fun savePreview(name: String) {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        File(context.getExternalFilesDir(null), name).outputStream().use {
            compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it)
        }
    }
}

package az.iptv.fplayer.ui

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onFirst
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import az.iptv.fplayer.data.model.Channel
import az.iptv.fplayer.data.model.ChannelContentType
import az.iptv.fplayer.data.model.ChannelGroup
import az.iptv.fplayer.data.repository.searchVodGroups
import az.iptv.fplayer.ui.screen.VodBrowseOverlay
import az.iptv.fplayer.ui.theme.FPLAYERTheme
import org.junit.Rule
import org.junit.Test

class VodBrowseTest {
    @get:Rule val compose = createComposeRule()

    private fun showCatalog(folder: Boolean = false) {
        compose.setContent {
            var query by remember { mutableStateOf("") }
            val searchFocus = remember { FocusRequester() }
            val rows = remember(folder) {
                listOf(ChannelGroup("Catalog", listOf(
                    Channel("1", "İstanbul Gecesi", "one", contentType = ChannelContentType.MOVIE, seriesId = if (folder) 1 else null),
                    Channel("2", "Uzay", "two", contentType = ChannelContentType.MOVIE)
                )))
            }
            FPLAYERTheme {
                VodBrowseOverlay(
                    title = "Movies", rows = searchVodGroups(rows, query), query = query,
                    onQueryChange = { query = it }, searchLabel = "Search catalog", clearSearchLabel = "Clear search",
                    searchFocusRequester = searchFocus, onSearchFocusChanged = {}, onSearchFinished = {},
                    resumeLabel = "Continue watching", episodesLabel = "Episodes", focusedResumeMs = 123_000,
                    currentChannel = null, focusedRow = 0, focusedCol = 0,
                    watchLabel = "Watch", nowPlayingLabel = "Now playing", emptyLabel = "No results", onChannelClick = {}
                )
            }
        }
    }

    @Test fun keyboardSearchFiltersAndClearRestoresCatalog() {
        showCatalog()
        compose.onNodeWithContentDescription("Search catalog").performTextInput("istanbul")
        compose.onAllNodesWithText("İstanbul Gecesi").onFirst().assertIsDisplayed()
        compose.onNodeWithText("Uzay").assertDoesNotExist()
        compose.onNodeWithContentDescription("Clear search").performClick()
        compose.onNodeWithText("Uzay").assertIsDisplayed()
    }

    @Test fun showsSavedPositionAndEmptySearchFeedback() {
        showCatalog()
        compose.onNodeWithText("Continue watching · 2:03", substring = true).assertIsDisplayed()
        compose.onNodeWithContentDescription("Search catalog").performTextInput("no such title")
        compose.onAllNodesWithText("No results").onFirst().assertIsDisplayed()
    }

    @Test fun seriesFolderOpensEpisodesInsteadOfOfferingPlayback() {
        showCatalog(folder = true)
        compose.onNodeWithText("Episodes", substring = true).assertIsDisplayed()
        compose.onNodeWithText("Continue watching", substring = true).assertDoesNotExist()
    }
}

package az.iptv.fplayer.data.model

import org.junit.Assert.*
import org.junit.Test

class WatchProgressTest {
    private val movie = Channel("42", "Film", "https://example.com/movie/u/p/42.mp4", contentType = ChannelContentType.MOVIE)

    @Test fun remembersAnUnfinishedMovie() {
        val progress = WatchProgress(123_000, 3_600_000, 100)
        assertEquals(progress, updateWatchHistory(emptyMap(), "movie", progress)["movie"])
    }

    @Test fun loadingZeroDoesNotEraseExistingPosition() {
        val old = mapOf("movie" to WatchProgress(123_000, 3_600_000, 100))
        assertEquals(old, updateWatchHistory(old, "movie", WatchProgress(0, 0, 200)))
    }

    @Test fun endingOrReachingFinalSecondsClearsBookmark() {
        val old = mapOf("movie" to WatchProgress(123_000, 3_600_000, 100))
        assertTrue(updateWatchHistory(old, "movie", WatchProgress(0, 0, 200), ended = true).isEmpty())
        assertTrue(updateWatchHistory(old, "movie", WatchProgress(3_590_000, 3_600_000, 200)).isEmpty())
    }

    @Test fun nearEndOfShortClipDoesNotCountAsCompleteAtItsBeginning() {
        val saved = updateWatchHistory(emptyMap(), "clip", WatchProgress(6_000, 20_000, 100))
        assertEquals(6_000L, saved["clip"]?.positionMs)
    }

    @Test fun boundsHistoryAndRetainsMostRecentlyWatchedTitles() {
        val old = (0 until 300).associate { "$it" to WatchProgress(10_000, 0, it.toLong()) }
        val next = updateWatchHistory(old, "new", WatchProgress(10_000, 0, 400))
        assertEquals(300, next.size)
        assertFalse("0" in next)
        assertTrue("new" in next)
    }

    @Test fun separatesAccountsAndEpisodesWhileSurvivingStreamUrlChanges() {
        val key = watchHistoryKey("playlist-a", movie)
        assertNotEquals(key, watchHistoryKey("playlist-b", movie))
        assertNotEquals(key, watchHistoryKey("playlist-a", movie.copy(id = "43")))
        assertEquals(key, watchHistoryKey("playlist-a", movie.copy(url = "https://new.example/42.mkv")))
        assertFalse(key.contains("example"))
    }

    @Test fun formatsResumeTime() {
        assertEquals("0:00", formatWatchPosition(-1))
        assertEquals("2:03", formatWatchPosition(123_000))
        assertEquals("1:02:03", formatWatchPosition(3_723_000))
    }
}

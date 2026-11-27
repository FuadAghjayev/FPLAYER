package az.iptv.fplayer.player

import androidx.test.platform.app.InstrumentationRegistry
import az.iptv.fplayer.FPlayerApp
import az.iptv.fplayer.data.model.WatchProgress
import az.iptv.fplayer.data.preferences.WatchHistoryStore
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class WatchHistoryStoreTest {
    @Test fun writesToDiskAndRestoresFromARecreatedReader() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = (context.applicationContext as FPlayerApp).watchHistory
        val key = "persistence-test-${System.nanoTime()}"
        store.record(key, WatchProgress(123_000, 3_600_000, System.currentTimeMillis()))
        assertEquals(123_000L, store.resumePosition(key))
        assertTrue(File(context.filesDir, "datastore/watch_history.preferences_pb").exists())
        val recreated = WatchHistoryStore(context)
        assertEquals(123_000L, recreated.resumePosition(key))
        store.record(key, WatchProgress(0, 0, System.currentTimeMillis()), ended = true)
        assertEquals(0L, store.resumePosition(key))
    }

    @Test fun rapidWritesAreOrderedAndLoadingDoesNotEraseBookmark() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val store = (context.applicationContext as FPlayerApp).watchHistory
        val key = "ordering-test-${System.nanoTime()}"
        store.record(key, WatchProgress(60_000, 600_000, 1))
        store.record(key, WatchProgress(120_000, 600_000, 2))
        store.record(key, WatchProgress(0, 0, 3))
        assertEquals(120_000L, store.resumePosition(key))
        store.record(key, WatchProgress(599_000, 600_000, 4))
        assertEquals(0L, store.resumePosition(key))
    }
}

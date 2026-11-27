package az.iptv.fplayer.player

import org.junit.Assert.*
import org.junit.Test

class PlaybackWatchdogTest {
    @Test fun detectsFrozenPositionEvenWhenStateStaysPlayingAndNetworkLoads() {
        val watchdog = PlaybackWatchdog()
        watchdog.sample(PlaybackState.Playing, PlaybackProgress(100), 1_000, 0)
        assertEquals(PlaybackHealth.STALLED,
            watchdog.sample(PlaybackState.Playing, PlaybackProgress(100), 90_000, 12_000))
    }

    @Test fun detectsFrozenVideoEvenWhenAudioClockAdvances() {
        val watchdog = PlaybackWatchdog()
        watchdog.sample(PlaybackState.Playing, PlaybackProgress(100, 30), 1_000, 0)
        assertEquals(PlaybackHealth.STALLED,
            watchdog.sample(PlaybackState.Playing, PlaybackProgress(12_100, 30), 90_000, 12_000))
    }

    @Test fun healthyVideoAndAudioOnlyPlaybackDoNotTriggerRecovery() {
        for (hasVideo in listOf(true, false)) {
            val watchdog = PlaybackWatchdog()
            for (time in 0L..60_000L step 500L) {
                val health = watchdog.sample(PlaybackState.Playing,
                    PlaybackProgress(time, if (hasVideo) time.toInt() / 40 else null), time + 5_000, time)
                assertTrue(health == PlaybackHealth.WAITING || health == PlaybackHealth.HEALTHY)
            }
        }
    }

    @Test fun pauseDuringBufferingDoesNotConsumeTimeoutAndResumeStartsFresh() {
        val watchdog = PlaybackWatchdog()
        watchdog.sample(PlaybackState.Buffering, PlaybackProgress(), 0, 0)
        assertEquals(PlaybackHealth.WAITING,
            watchdog.sample(PlaybackState.Paused, PlaybackProgress(), 0, 6_000))
        assertEquals(PlaybackHealth.WAITING,
            watchdog.sample(PlaybackState.Paused, PlaybackProgress(), 0, 180_000))
        assertEquals(PlaybackHealth.WAITING,
            watchdog.sample(PlaybackState.Buffering, PlaybackProgress(), 0, 180_500))
        assertEquals(PlaybackHealth.STALLED,
            watchdog.sample(PlaybackState.Buffering, PlaybackProgress(), 0, 190_500))
    }

    @Test fun slowStartupCanProgressUntilOverallDeadline() {
        val watchdog = PlaybackWatchdog()
        for (time in 0L until 30_000L step 500L) {
            assertEquals(PlaybackHealth.WAITING,
                watchdog.sample(PlaybackState.Buffering, PlaybackProgress(), time, time))
        }
        assertEquals(PlaybackHealth.STALLED,
            watchdog.sample(PlaybackState.Buffering, PlaybackProgress(), 30_000, 30_000))
    }

    @Test fun stoppedStartupTimesOutWithoutWaitingForStateChanges() {
        val watchdog = PlaybackWatchdog()
        watchdog.sample(PlaybackState.Buffering, PlaybackProgress(), 0, 0)
        assertEquals(PlaybackHealth.STALLED,
            watchdog.sample(PlaybackState.Buffering, PlaybackProgress(), 0, 10_000))
    }

    @Test fun liveWindowPositionResetIsStillProgress() {
        val watchdog = PlaybackWatchdog()
        watchdog.sample(PlaybackState.Playing, PlaybackProgress(100_000), 110_000, 0)
        assertEquals(PlaybackHealth.WAITING,
            watchdog.sample(PlaybackState.Playing, PlaybackProgress(5_000), 15_000, 10_000))
    }

    @Test fun reportsHealthyOnlyAfterSustainedPresentation() {
        val watchdog = PlaybackWatchdog()
        for (time in 0L until 30_000L step 500L) {
            assertEquals(PlaybackHealth.WAITING,
                watchdog.sample(PlaybackState.Playing, PlaybackProgress(time), time, time))
        }
        assertEquals(PlaybackHealth.HEALTHY,
            watchdog.sample(PlaybackState.Playing, PlaybackProgress(30_000), 30_000, 30_000))
        assertEquals(PlaybackHealth.WAITING,
            watchdog.sample(PlaybackState.Playing, PlaybackProgress(30_500), 30_500, 30_500))
    }

    @Test fun errorsAndEndAreTerminal() {
        assertEquals(PlaybackHealth.ERROR, PlaybackWatchdog().sample(
            PlaybackState.Error("failed"), PlaybackProgress(), 0, 0))
        assertEquals(PlaybackHealth.ENDED, PlaybackWatchdog().sample(
            PlaybackState.Ended, PlaybackProgress(), 0, 0))
    }

    @Test fun retriesAreBoundedAndRestoredAfterHealthyPlayback() {
        val policy = PlaybackRetryPolicy("original", null)
        repeat(5) { assertNotNull(policy.retryDelayMs(PlaybackHealth.STALLED)) }
        assertNull(policy.retryDelayMs(PlaybackHealth.STALLED))
        policy.onHealthyPlayback()
        assertEquals(700L, policy.retryDelayMs(PlaybackHealth.STALLED))
    }

    @Test fun successfulAlternateFormatSurvivesReconnect() {
        val policy = PlaybackRetryPolicy("original", "alternate")
        policy.retryDelayMs(PlaybackHealth.STALLED)
        assertEquals("original", policy.url)
        policy.retryDelayMs(PlaybackHealth.ERROR)
        assertEquals("alternate", policy.url)
        policy.onHealthyPlayback()
        policy.retryDelayMs(PlaybackHealth.ERROR)
        assertEquals("alternate", policy.url)
    }

    @Test fun unsupportedAlternateReturnsToOriginalWithoutEndlessFormatFlipping() {
        val policy = PlaybackRetryPolicy("original", "alternate")
        policy.retryDelayMs(PlaybackHealth.ERROR)
        assertEquals("alternate", policy.url)
        policy.retryDelayMs(PlaybackHealth.ERROR)
        assertEquals("original", policy.url)
        policy.retryDelayMs(PlaybackHealth.ERROR)
        assertEquals("original", policy.url)
    }
}

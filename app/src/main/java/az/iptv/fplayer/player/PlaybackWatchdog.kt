package az.iptv.fplayer.player

/** Presentation progress is separate from downloaded data: a decoder can freeze while loading continues. */
data class PlaybackProgress(
    val positionMs: Long = 0L,
    val renderedVideoFrames: Int? = null,
    val durationMs: Long = 0L
)

internal enum class PlaybackHealth { WAITING, HEALTHY, STALLED, ERROR, ENDED }

/** One instance per play attempt. Times are monotonic, and paused time never consumes a timeout. */
internal class PlaybackWatchdog {
    private var previousState: PlaybackState? = null
    private var previousProgress = PlaybackProgress()
    private var previousLoadMark = 0L
    private var stateSince = 0L
    private var positionChangedAt = 0L
    private var frameChangedAt = 0L
    private var loadChangedAt = 0L
    private var healthySince = 0L
    private var healthyReported = false
    private var everPlayed = false

    fun sample(
        state: PlaybackState,
        progress: PlaybackProgress,
        loadMark: Long,
        nowMs: Long
    ): PlaybackHealth {
        if (state is PlaybackState.Error) return PlaybackHealth.ERROR
        if (state is PlaybackState.Ended) return PlaybackHealth.ENDED

        val changed = previousState != state
        if (changed) {
            stateSince = nowMs
            positionChangedAt = nowMs
            frameChangedAt = nowMs
            loadChangedAt = nowMs
            healthySince = nowMs
        }
        if (progress.positionMs != previousProgress.positionMs) positionChangedAt = nowMs
        if (progress.renderedVideoFrames != previousProgress.renderedVideoFrames) frameChangedAt = nowMs
        if (loadMark != previousLoadMark) loadChangedAt = nowMs
        previousState = state
        previousProgress = progress
        previousLoadMark = loadMark

        return when (state) {
            PlaybackState.Paused -> PlaybackHealth.WAITING
            PlaybackState.Playing -> {
                everPlayed = true
                val idleFor = maxOf(
                    nowMs - positionChangedAt,
                    if (progress.renderedVideoFrames != null) nowMs - frameChangedAt else 0L
                )
                if (idleFor >= STALL_TIMEOUT_MS) PlaybackHealth.STALLED
                else {
                    // Only sustained presentation restores the retry budget, never a brief READY event.
                    if (idleFor >= PROGRESS_GRACE_MS) healthySince = nowMs
                    if (!healthyReported && nowMs - healthySince >= HEALTHY_PLAYBACK_MS) {
                        healthyReported = true
                        PlaybackHealth.HEALTHY
                    } else PlaybackHealth.WAITING
                }
            }
            else -> {
                val idleTimeout = if (everPlayed) STALL_TIMEOUT_MS else STARTUP_IDLE_TIMEOUT_MS
                if (nowMs - loadChangedAt >= idleTimeout || nowMs - stateSince >= ATTEMPT_LIMIT_MS) {
                    PlaybackHealth.STALLED
                } else PlaybackHealth.WAITING
            }
        }
    }

    companion object {
        private const val STARTUP_IDLE_TIMEOUT_MS = 10_000L
        private const val STALL_TIMEOUT_MS = 12_000L
        private const val ATTEMPT_LIMIT_MS = 30_000L
        private const val HEALTHY_PLAYBACK_MS = 30_000L
        private const val PROGRESS_GRACE_MS = 2_000L
    }
}

/** Keeps a successful alternate format across reconnects and bounds consecutive failures. */
internal class PlaybackRetryPolicy(private val originalUrl: String, private val alternateUrl: String?) {
    var url: String = originalUrl
        private set
    private var failures = 0
    private var alternateTried = false
    private var alternateConfirmed = false

    fun onHealthyPlayback() {
        failures = 0
        alternateConfirmed = url == alternateUrl
    }

    fun retryDelayMs(health: PlaybackHealth): Long? {
        failures += 1
        if (failures > 5) return null
        if (health == PlaybackHealth.ERROR && !alternateTried && alternateUrl != null) {
            url = alternateUrl
            alternateTried = true
        } else if (health == PlaybackHealth.ERROR && url == alternateUrl && !alternateConfirmed) {
            // An unsupported fallback must not trap every remaining retry on a 404 response.
            url = originalUrl
        }
        return 700L * failures
    }
}

package az.iptv.fplayer.player

import android.view.SurfaceView
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.platform.app.InstrumentationRegistry
import org.junit.After
import org.junit.Assert.*
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.atomic.AtomicReference

class ExoPlayerEngineTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var engine: ExoPlayerEngine
    private lateinit var waveFile: File
    private val state = AtomicReference<PlaybackState>(PlaybackState.Idle)
    private val errors = CopyOnWriteArrayList<PlaybackState.Error>()

    @Before fun setUp() {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        waveFile = File.createTempFile("playback-fixture", ".wav", context.cacheDir)
        // Eight seconds of local PCM avoids depending on any provider, credentials or network.
        val sampleCount = 16_000 * 8
        val pcmBytes = sampleCount * 2
        val data = ByteBuffer.allocate(44 + pcmBytes).order(ByteOrder.LITTLE_ENDIAN)
        data.put("RIFF".toByteArray()).putInt(36 + pcmBytes).put("WAVEfmt ".toByteArray())
        data.putInt(16).putShort(1).putShort(1).putInt(16_000).putInt(32_000).putShort(2).putShort(16)
        data.put("data".toByteArray()).putInt(pcmBytes)
        repeat(sampleCount) { index -> data.putShort((kotlin.math.sin(index * Math.PI / 80) * 200).toInt().toShort()) }
        waveFile.writeBytes(data.array())
        engine = ExoPlayerEngine(context)
        engine.setEventListener(object : PlayerEventListener {
            override fun onStateChanged(state: PlaybackState) {
                this@ExoPlayerEngineTest.state.set(state)
                if (state is PlaybackState.Error) errors.add(state)
            }
            override fun onVideoInfoChanged(info: VideoInfo) = Unit
        })
    }

    @After fun tearDown() {
        compose.runOnIdle { engine.release() }
        waveFile.delete()
    }

    private fun attachSurface() {
        compose.setContent { AndroidView(factory = { SurfaceView(it).also(engine::init) }) }
    }

    private fun awaitPlaying() {
        compose.waitUntil(10_000) { state.get() is PlaybackState.Playing }
        assertTrue("Unexpected playback errors: $errors", errors.isEmpty())
    }

    @Test fun pauseAndResumeAreReportedWithoutAReadyStateTransition() {
        attachSurface()
        compose.runOnIdle { engine.play(waveFile.toURI().toString()) }
        awaitPlaying()
        compose.runOnIdle { engine.pause() }
        compose.waitUntil(3_000) { state.get() is PlaybackState.Paused }
        compose.runOnIdle { engine.resume() }
        awaitPlaying()
    }

    @Test fun deferredPlayRetainsTheRequestedResumePosition() {
        compose.runOnUiThread { engine.play(waveFile.toURI().toString(), 2_000) }
        attachSurface()
        awaitPlaying()
        compose.runOnIdle { assertTrue(engine.playbackProgress().positionMs >= 2_000) }
    }

    @Test fun rapidSourceChangesLeaveTheLastRequestPlaying() {
        attachSurface()
        compose.runOnIdle {
            repeat(12) {
                engine.play(waveFile.toURI().toString())
                engine.stop()
            }
            engine.play(waveFile.toURI().toString(), 1_000)
        }
        awaitPlaying()
        compose.runOnIdle { assertTrue(engine.playbackProgress().positionMs >= 1_000) }
    }

    @Test fun decoderResetReattachesSurfaceAndPreservesEvents() {
        attachSurface()
        compose.runOnIdle { engine.play(waveFile.toURI().toString()) }
        awaitPlaying()
        compose.runOnIdle {
            engine.resetAfterStall()
            engine.play(waveFile.toURI().toString(), 2_000)
        }
        awaitPlaying()
        compose.runOnIdle { assertTrue(engine.playbackProgress().positionMs >= 2_000) }
    }
}

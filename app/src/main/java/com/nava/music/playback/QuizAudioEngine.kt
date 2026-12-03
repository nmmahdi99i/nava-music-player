package com.nava.music.playback

import android.content.Context
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import com.nava.music.domain.model.Track
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.nio.ByteBuffer
import kotlin.math.sqrt
import kotlin.random.Random

class SilenceDetectorAudioProcessor : BaseAudioProcessor() {

    @Volatile
    var isAnalyzing: Boolean = false
        private set

    @Volatile
    var latestRms: Float = 0f
        private set

    @Volatile
    var peakRmsSinceReset: Float = 0f
        private set

    fun resetPeak() {
        peakRmsSinceReset = 0f
        latestRms = 0f
    }

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        val supported = inputAudioFormat.encoding == C.ENCODING_PCM_16BIT
        isAnalyzing = supported
        return if (supported) inputAudioFormat else AudioProcessor.AudioFormat.NOT_SET
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val pos = inputBuffer.position()
        val limit = inputBuffer.limit()
        val size = limit - pos
        if (size <= 0) return

        var sumSq = 0.0
        var count = 0
        var i = pos
        while (i + 1 < limit) {
            val lo = inputBuffer.get(i).toInt() and 0xFF
            val hi = inputBuffer.get(i + 1).toInt()
            val sample = (hi shl 8) or lo
            val norm = sample / 32768.0
            sumSq += norm * norm
            count++
            i += 32
        }

        if (count > 0) {
            val rms = sqrt(sumSq / count).toFloat()
            latestRms = rms
            if (rms > peakRmsSinceReset) {
                peakRmsSinceReset = rms
            }
        }

        val out = replaceOutputBuffer(size)
        out.put(inputBuffer)
        out.flip()
    }

    override fun onFlush() {
        resetPeak()
    }

    override fun onReset() {
        isAnalyzing = false
        resetPeak()
    }
}

class QuizAudioEngine(context: Context) {

    companion object {
        private const val SILENCE_RMS_THRESHOLD = 0.018f
        private const val MAX_SILENCE_JUMPS = 3
        private const val SILENCE_JUMP_STEP_MS = 12_000L
    }

    private val appContext = context.applicationContext
    private val silenceProcessor = SilenceDetectorAudioProcessor()
    private val engineScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var seekJob: Job? = null
    private var errorCallback: (() -> Unit)? = null

    private val player: ExoPlayer = run {
        val renderersFactory = object : DefaultRenderersFactory(appContext) {
            override fun buildAudioSink(
                context: Context,
                enableFloatOutput: Boolean,
                enableAudioTrackPlaybackParams: Boolean
            ): AudioSink {
                return DefaultAudioSink.Builder(context)
                    .setAudioProcessors(arrayOf(silenceProcessor))
                    .build()
            }
        }

        val audioAttributes = AudioAttributes.Builder()
            .setUsage(C.USAGE_MEDIA)
            .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
            .build()

        ExoPlayer.Builder(appContext, renderersFactory)
            .setAudioAttributes(audioAttributes, /* handleAudioFocus = */ true)
            .setHandleAudioBecomingNoisy(true)
            .build()
            .apply {
                addListener(object : Player.Listener {
                    override fun onPlayerError(error: PlaybackException) {
                        seekJob?.cancel()
                        errorCallback?.invoke()
                    }
                })
            }
    }

    fun playSmartSnippet(
        track: Track,
        onAudioReady: () -> Unit,
        onError: () -> Unit
    ) {
        seekJob?.cancel()
        errorCallback = onError
        silenceProcessor.resetPeak()

        val duration = track.durationMs.coerceAtLeast(45_000L)
        val minStart = (duration * 0.28).toLong()
        val maxStart = (duration * 0.64).toLong().coerceAtLeast(minStart + 1_000L)
        var targetPosMs = Random.nextLong(minStart, maxStart)

        player.stop()
        player.clearMediaItems()
        player.volume = 1.0f
        player.setMediaItem(MediaItem.fromUri(track.contentUri))
        player.seekTo(targetPosMs)
        player.prepare()
        player.play()

        seekJob = engineScope.launch {
            var waited = 0
            while (!player.isPlaying && waited < 3_000) {
                if (player.playbackState == Player.STATE_ENDED) {
                    onError()
                    return@launch
                }
                delay(50L)
                waited += 50
            }

            if (!player.isPlaying) {
                onError()
                return@launch
            }

            if (silenceProcessor.isAnalyzing) {
                var jumps = 0
                while (jumps < MAX_SILENCE_JUMPS) {
                    silenceProcessor.resetPeak()
                    delay(480L)
                    if (silenceProcessor.peakRmsSinceReset >= SILENCE_RMS_THRESHOLD) {
                        break
                    }
                    jumps++
                    val safeUpper = (duration * 0.80).toLong().coerceAtLeast(minStart + 1_000L)
                    val safeLower = (duration * 0.18).toLong()
                    targetPosMs += SILENCE_JUMP_STEP_MS
                    if (targetPosMs > safeUpper) {
                        targetPosMs = safeLower + ((jumps * 9_000L) % (safeUpper - safeLower).coerceAtLeast(1_000L))
                    }
                    player.seekTo(targetPosMs)
                    delay(160L)
                }
            }

            onAudioReady()
        }
    }

    fun pause() {
        seekJob?.cancel()
        player.pause()
    }

    fun stop() {
        seekJob?.cancel()
        player.stop()
        player.clearMediaItems()
    }

    fun release() {
        seekJob?.cancel()
        errorCallback = null
        try {
            player.release()
        } catch (_: Throwable) {
        }
        engineScope.cancel()
    }
}

package com.zeroindex.intake.timer

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioTrack
import android.media.ToneGenerator
import com.zeroindex.intake.domain.training.BellSynth
import com.zeroindex.intake.domain.training.RestSound
import com.zeroindex.intake.domain.training.RestTone
import com.zeroindex.intake.domain.training.ToneStep
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

/**
 * Plays a rest-end sound once. The timer service and the Settings "Play" button both call [play], so there is one code path.
 *
 * Everything is on the alarm stream at full volume, so it follows the alarm volume and is heard with the screen off. Music
 * ducks under it through a transient audio focus request. Nothing is downloaded or bundled, and no failure here may
 * reach the caller.
 */
object RestSoundPlayer {
    private const val SAMPLE_RATE = 44_100

    private val alarmAttributes: AudioAttributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_ALARM)
        .setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION)
        .build()

    /** The bell PCM, made once on first use. */
    private val dingPcm: ShortArray by lazy { BellSynth.ding(SAMPLE_RATE) }

    /** Runs off the main thread: the bell is synthesised on first use, and the Settings Play button calls this from the UI. */
    suspend fun play(context: Context, sound: RestSound) = withContext(Dispatchers.Default) { playNow(context, sound) }

    private suspend fun playNow(context: Context, sound: RestSound) {
        if (sound == RestSound.OFF) return
        val steps = sound.pattern()
        if (!sound.isSynthesised && steps.isEmpty()) return
        // Synthesise before taking audio focus, so music is not ducked while the bell is still being made.
        if (sound.isSynthesised) dingPcm
        val audioManager = runCatching { context.getSystemService(Context.AUDIO_SERVICE) as AudioManager }.getOrNull()
        val focus = runCatching {
            AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(alarmAttributes)
                .build()
                .also { audioManager?.requestAudioFocus(it) }
        }.getOrNull()
        try {
            if (sound.isSynthesised) playBell() else playTones(steps)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Throwable) {
            // A sound that cannot play is not worth a crash.
        } finally {
            runCatching { if (focus != null) audioManager?.abandonAudioFocusRequest(focus) }
        }
    }

    private suspend fun playBell() {
        val pcm = dingPcm
        var track: AudioTrack? = null
        try {
            track = AudioTrack.Builder()
                .setAudioAttributes(alarmAttributes)
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setTransferMode(AudioTrack.MODE_STATIC)
                .setBufferSizeInBytes(pcm.size * 2)
                .build()
            track.write(pcm, 0, pcm.size)
            track.setVolume(0.6f)
            track.play()
            delay(BellSynth.DING_MILLIS + 150L)
        } finally {
            runCatching { track?.release() }
        }
    }

    private suspend fun playTones(steps: List<ToneStep>) {
        val generator = runCatching { ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME) }.getOrNull()
        try {
            if (generator != null) {
                for (step in steps) {
                    runCatching { generator.startTone(toneConstant(step.tone), step.toneMillis) }
                    delay(step.toneMillis.toLong() + step.gapMillis)
                }
            }
        } finally {
            runCatching { generator?.release() }
        }
    }

    private fun toneConstant(tone: RestTone): Int = when (tone) {
        RestTone.BEEP -> ToneGenerator.TONE_PROP_BEEP
        RestTone.BEEP2 -> ToneGenerator.TONE_PROP_BEEP2
        RestTone.ALERT -> ToneGenerator.TONE_CDMA_ALERT_CALL_GUARD
        RestTone.PIP -> ToneGenerator.TONE_SUP_PIP
    }
}

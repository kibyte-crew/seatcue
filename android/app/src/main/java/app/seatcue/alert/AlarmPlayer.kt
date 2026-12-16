package app.seatcue.alert

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioManager
import android.media.MediaPlayer
import android.media.RingtoneManager
import android.os.PowerManager
import android.os.VibrationEffect
import android.os.Vibrator
import android.util.Log
import app.seatcue.TAG
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** How the alarm announces itself. Task 11's setting picks one; until then [SOUND_AND_VIBRATE]. */
enum class AlarmStyle { SOUND_AND_VIBRATE, SOUND_ONLY, VIBRATE_ONLY }

/** The noisy part, behind an interface so [AlarmPlayer]'s rules can be tested without a speaker. */
interface Ringer {
    fun start(style: AlarmStyle)
    fun stop()
}

/**
 * Rings at most once at a time: [start] while already ringing does nothing (the caller just updates the notification text),
 * and the ring stops by itself after [maxRingMs], calling [onAutoStop] so the notification can go quiet but stay visible.
 * Lives in the app graph; [AlarmService] keeps the process alive and promoted while it rings.
 */
class AlarmPlayer(
    private val ringer: Ringer,
    private val scope: CoroutineScope,
    private val onAutoStop: () -> Unit,
    private val maxRingMs: Long = 5 * 60_000L,
    private val log: (String) -> Unit = { System.err.println(it) },
) {
    private var timer: Job? = null
    @Volatile var ringing = false
        private set

    /** True when this call began the ring, false when it was already going. */
    @Synchronized fun start(style: AlarmStyle = AlarmStyle.SOUND_AND_VIBRATE): Boolean {
        if (ringing) return false
        ringing = true
        try {
            ringer.start(style)
        } catch (e: Exception) {
            ringing = false
            throw e
        }
        timer = scope.launch {
            delay(maxRingMs)
            stop()
            onAutoStop()
        }
        return true
    }

    @Synchronized fun stop() {
        timer?.cancel(); timer = null
        if (!ringing) return
        ringing = false   // before the ringer: whatever it does, the player is no longer ringing
        try {
            ringer.stop()
        } catch (e: Exception) {
            log("AlarmPlayer: the ringer failed to stop (${e.javaClass.simpleName}: ${e.message})")
        }
    }
}

/** The real thing: the default alarm ringtone looped on the alarm stream (so silent mode and DND let it through) plus a repeating buzz. */
class SystemRinger(
    private val context: Context,
    private val vibrator: Vibrator? = context.getSystemService(Vibrator::class.java),
    /** The platform calls that can throw on stop, replaceable so a test can make them fail. */
    private val cancelVibration: () -> Unit = { vibrator?.cancel() },
    private val stopPlayer: (MediaPlayer) -> Unit = { it.stop() },
) : Ringer {
    private var player: MediaPlayer? = null
    private val audio = context.getSystemService(AudioManager::class.java)
    private var volumeBefore: Int? = null

    override fun start(style: AlarmStyle) {
        if (style != AlarmStyle.VIBRATE_ONLY) raiseVolume()
        if (style != AlarmStyle.VIBRATE_ONLY) startSound()
        if (style != AlarmStyle.SOUND_ONLY) startVibration()
    }

    /** A quiet alarm stream would make the alarm pointless: lift it to 70% of max while ringing and put it back afterwards. */
    private fun raiseVolume() {
        try {
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_ALARM)
            val now = audio.getStreamVolume(AudioManager.STREAM_ALARM)
            val target = (max * 7 + 9) / 10   // ceil(0.7 * max)
            if (now < target) {
                audio.setStreamVolume(AudioManager.STREAM_ALARM, target, 0)
                volumeBefore = now
            }
        } catch (e: Exception) {
            Log.w(TAG, "AlarmPlayer: cannot raise the alarm volume", e)
        }
    }

    private fun restoreVolume() {
        val before = volumeBefore ?: return
        volumeBefore = null
        try {
            audio.setStreamVolume(AudioManager.STREAM_ALARM, before, 0)
        } catch (e: Exception) {
            Log.w(TAG, "AlarmPlayer: cannot restore the alarm volume", e)
        }
    }

    private fun startSound() {
        try {
            val uri = RingtoneManager.getActualDefaultRingtoneUri(context, RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM)
                ?: RingtoneManager.getDefaultUri(RingtoneManager.TYPE_RINGTONE)
            player = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build())
                setWakeMode(context, PowerManager.PARTIAL_WAKE_LOCK)
                setDataSource(context, uri)
                isLooping = true
                prepare()
                start()
            }
        } catch (e: Exception) {
            // No sound must not mean no alarm: the vibration and the full-screen notification still go ahead.
            Log.e(TAG, "AlarmPlayer: cannot play the alarm sound", e)
            player?.release(); player = null
        }
    }

    @Suppress("DEPRECATION")
    private fun startVibration() {
        try {
            vibrator?.vibrate(
                VibrationEffect.createWaveform(longArrayOf(0, 800, 500), 0),
                AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
            )
        } catch (e: Exception) {
            Log.e(TAG, "AlarmPlayer: cannot vibrate", e)
        }
    }

    override fun stop() {
        // Each step on its own: one failing (e.g. a missing permission) must not skip the others or escape into the caller.
        player?.let { p ->
            guarded("stop the sound") { stopPlayer(p) }
            guarded("release the sound") { p.release() }
        }
        player = null
        guarded("cancel the vibration") { cancelVibration() }
        guarded("restore the volume") { restoreVolume() }
    }

    private inline fun guarded(what: String, block: () -> Unit) {
        try {
            block()
        } catch (e: Exception) {
            Log.w(TAG, "AlarmPlayer: cannot $what", e)
        }
    }
}

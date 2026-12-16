package app.seatcue.service

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.PowerManager

/** Whether the app may set exact alarms (31+ the user can revoke it; the setup checklist points them to the setting). */
fun exactAlarmsAllowed(context: Context): Boolean =
    Build.VERSION.SDK_INT < Build.VERSION_CODES.S || context.getSystemService(AlarmManager::class.java).canScheduleExactAlarms()

/**
 * How the watch stays awake (design §3). While some alert is seat-watching (60 s polls) one partial wake lock is held the
 * whole time, because Doze would otherwise stretch a 1-minute timer to many minutes. While only Stage 1 is running (5 min
 * polls) the lock is dropped between passes and an exact alarm brings the service back instead, which is far cheaper on the
 * battery; the service's own timer remains the normal path when the phone is not dozing. Without exact-alarm permission the
 * alarm is an inexact one that still runs in Doze, only later.
 *
 * Seat watching has an alarm too, a watchdog a minute behind the driver's own wake: every pass re-arms it, so it only
 * fires when the driver or the whole process died in between, and then [AlarmReceiver] starts the service again.
 *
 * Both locks are timed so a stuck pass cannot hold the CPU for ever. Calls are cheap and may come from any thread.
 */
class WakeStrategy(private val context: Context, private val nowMs: () -> Long = System::currentTimeMillis) {
    private val alarmManager = context.getSystemService(AlarmManager::class.java)
    private val lock = context.getSystemService(PowerManager::class.java)
        .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "SeatCue:watch")
        .apply { setReferenceCounted(false) }   // acquiring again just renews the timeout
    private val alarmIntent = PendingIntent.getBroadcast(
        context, 0, Intent(context, AlarmReceiver::class.java), PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    /** The service was just started or a pass is about to run: keep the CPU awake for it. */
    fun passStarted() = lock.acquire(PASS_TIMEOUT_MS)

    /** Decides how to stay awake until the next pass. */
    fun passFinished(result: LoopResult) {
        when {
            result.activeCount == 0 -> close()
            result.seatWatching -> {
                lock.acquire(SEAT_WATCH_TIMEOUT_MS)   // renewed every pass; the driver's wait is capped well below this
                armWatchdog(result.nextWakeAtMs)
            }
            else -> {
                release()
                scheduleAlarm(minOf(result.nextWakeAtMs, nowMs() + WatchDriver.MAX_WAIT_MS))
            }
        }
    }

    /** The service is going away. */
    fun close() {
        release()
        alarmManager.cancel(alarmIntent)
    }

    private fun release() {
        if (lock.isHeld) lock.release()
    }

    private fun armWatchdog(nextWakeAtMs: Long) {
        if (nextWakeAtMs == Long.MAX_VALUE) alarmManager.cancel(alarmIntent)   // nothing scheduled, nothing to watch over
        else scheduleAlarm(minOf(nextWakeAtMs, nowMs() + WatchDriver.MAX_WAIT_MS) + WATCHDOG_GRACE_MS)   // the cap keeps the sum from overflowing
    }

    private fun scheduleAlarm(atMs: Long) {
        if (exactAlarmsAllowed(context)) {
            try {
                alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, alarmIntent)
                return
            } catch (_: SecurityException) {
                // revoked between the check and the call
            }
        }
        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, atMs, alarmIntent)
    }

    private companion object {
        const val PASS_TIMEOUT_MS = 10 * 60_000L
        const val SEAT_WATCH_TIMEOUT_MS = 15 * 60_000L
        const val WATCHDOG_GRACE_MS = 60_000L
    }
}

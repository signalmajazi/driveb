package ir.driveb.app.data

import android.content.Context
import kotlin.math.min

/**
 * Slows down brute-force guessing of the app PIN / pattern.
 *
 * The first few wrong attempts are free; after that a cooldown is applied that
 * grows with every further failure and lasts at most five minutes. The counters
 * are kept in private SharedPreferences so killing and reopening the app does
 * not reset the cooldown.
 */
object UnlockGuard {
    private const val PREFS = "driveb_unlock_guard"
    private const val KEY_FAILURES = "failures"
    private const val KEY_UNTIL = "locked_until"
    private const val FREE_ATTEMPTS = 5
    private const val BASE_LOCK_SECONDS = 30L
    private const val MAX_LOCK_SECONDS = 300L

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS, Context.MODE_PRIVATE)

    fun remainingMillis(context: Context): Long {
        val until = prefs(context).getLong(KEY_UNTIL, 0L)
        return (until - System.currentTimeMillis()).coerceAtLeast(0L)
    }

    fun remainingSeconds(context: Context): Int {
        val ms = remainingMillis(context)
        return if (ms <= 0L) 0 else ((ms + 999L) / 1000L).toInt()
    }

    fun isLocked(context: Context): Boolean = remainingMillis(context) > 0L

    fun recordFailure(context: Context) {
        val p = prefs(context)
        val failures = p.getInt(KEY_FAILURES, 0) + 1
        val editor = p.edit().putInt(KEY_FAILURES, failures)
        if (failures >= FREE_ATTEMPTS) {
            val over = (failures - FREE_ATTEMPTS).coerceAtMost(4)
            val seconds = min(MAX_LOCK_SECONDS, BASE_LOCK_SECONDS * (1L shl over))
            editor.putLong(KEY_UNTIL, System.currentTimeMillis() + seconds * 1000L)
        }
        editor.apply()
    }

    fun reset(context: Context) {
        prefs(context).edit().remove(KEY_FAILURES).remove(KEY_UNTIL).apply()
    }
}

package ir.driveb.app.ui.screens

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import ir.driveb.app.ui.components.AppAlertDialog as AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectDragGestures
import ir.driveb.app.i18n.tr
import ir.driveb.app.i18n.trNumber
import kotlin.math.hypot

/** Joins dot indices into the stored pattern text. */
fun patternToKey(dots: List<Int>): String = dots.joinToString("-")

/**
 * Draws a 3x3 pattern grid and reports the connected dots when the finger lifts.
 * Dots are numbered 0..8 row by row.
 */
@Composable
fun PatternGridView(
    onPattern: (List<Int>) -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    key: Any? = null
) {
    val activeColor = MaterialTheme.colorScheme.primary
    val dotColor = MaterialTheme.colorScheme.outline
    var selected by remember(key) { mutableStateOf(listOf<Int>()) }
    var pointer by remember(key) { mutableStateOf<Offset?>(null) }

    Canvas(
        modifier = modifier
            .size(280.dp)
            .pointerInput(enabled, key) {
                if (!enabled) return@pointerInput
                val cell = size.width / 3f
                fun hit(point: Offset): Int? {
                    for (i in 0..8) {
                        val cx = cell * (i % 3) + cell / 2f
                        val cy = cell * (i / 3) + cell / 2f
                        if (hypot(point.x - cx, point.y - cy) < cell * 0.3f) return i
                    }
                    return null
                }
                detectDragGestures(
                    onDragStart = { start ->
                        selected = emptyList()
                        val i = hit(start)
                        if (i != null) selected = listOf(i)
                        pointer = start
                    },
                    onDrag = { change, _ ->
                        change.consume()
                        pointer = change.position
                        val i = hit(change.position)
                        if (i != null && i !in selected) selected = selected + i
                    },
                    onDragEnd = {
                        pointer = null
                        val result = selected
                        selected = emptyList()
                        if (result.isNotEmpty()) onPattern(result)
                    },
                    onDragCancel = {
                        pointer = null
                        selected = emptyList()
                    }
                )
            }
    ) {
        val cell = size.width / 3f
        val radius = cell * 0.11f
        fun center(i: Int): Offset = Offset(cell * (i % 3) + cell / 2f, cell * (i / 3) + cell / 2f)

        // Lines between selected dots and towards the finger.
        if (selected.size > 1) {
            for (index in 0 until selected.size - 1) {
                drawLine(
                    color = activeColor.copy(alpha = 0.75f),
                    start = center(selected[index]),
                    end = center(selected[index + 1]),
                    strokeWidth = 7.dp.toPx(),
                    cap = StrokeCap.Round
                )
            }
        }
        val last = selected.lastOrNull()
        val p = pointer
        if (last != null && p != null) {
            drawLine(
                color = activeColor.copy(alpha = 0.45f),
                start = center(last),
                end = p,
                strokeWidth = 7.dp.toPx(),
                cap = StrokeCap.Round
            )
        }
        for (i in 0..8) {
            val isOn = i in selected
            drawCircle(
                color = if (isOn) activeColor.copy(alpha = 0.22f) else Color.Transparent,
                radius = radius * 2.2f,
                center = center(i)
            )
            drawCircle(
                color = if (isOn) activeColor else dotColor,
                radius = radius,
                center = center(i)
            )
        }
    }
}

/** Full-screen pattern lock shown before the app unlocks. */
@Composable
fun PatternLockScreen(
    onVerify: (String) -> Boolean,
    onUnlocked: () -> Unit,
    onUsePin: (() -> Unit)? = null,
    lockoutSeconds: Int = 0
) {
    var error by remember { mutableStateOf<String?>(null) }
    var attempt by remember { mutableStateOf(0) }
    val lockedOut = lockoutSeconds > 0
    val lockoutText = if (lockedOut) {
        tr(
            "Too many attempts. Try again in ${lockoutSeconds}s.",
            "تلاش‌های ناموفق زیاد بود؛ ${trNumber(lockoutSeconds)} ثانیه دیگر دوباره تلاش کنید."
        )
    } else null
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center,
            modifier = Modifier.padding(24.dp)
        ) {
            Text(tr("Draw your pattern", "الگوی خود را بکشید"), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(6.dp))
            Text(
                lockoutText ?: error ?: tr("Connect at least 4 dots", "حداقل ۴ نقطه را به هم وصل کنید"),
                style = MaterialTheme.typography.bodySmall,
                color = if (lockoutText != null || error != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(20.dp))
            PatternGridView(
                key = attempt,
                enabled = !lockedOut,
                onPattern = { dots ->
                    if (lockedOut) {
                        // Ignore input while a cooldown is active.
                    } else if (dots.size < 4) {
                        error = tr("Pattern is too short", "الگو خیلی کوتاه است")
                    } else if (onVerify(patternToKey(dots))) {
                        error = null
                        onUnlocked()
                    } else {
                        error = tr("Wrong pattern, try again", "الگو اشتباه است، دوباره تلاش کنید")
                        attempt++
                    }
                }
            )
            if (onUsePin != null) {
                Spacer(Modifier.height(18.dp))
                TextButton(onClick = onUsePin) { Text(tr("Use PIN instead", "ورود با رمز")) }
            }
        }
    }
}

/** Dialog used in Settings to set or remove the pattern lock (asks for confirmation). */
@Composable
fun PatternSetupDialog(
    initialPatternKey: String,
    onDismiss: () -> Unit,
    onSave: (String) -> Unit
) {
    var first by remember { mutableStateOf<String?>(null) }
    var message by remember { mutableStateOf<String?>(null) }
    var reset by remember { mutableStateOf(0) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                if (initialPatternKey.isBlank()) tr("Set pattern lock", "تنظیم قفل الگو")
                else tr("Change pattern lock", "تغییر قفل الگو")
            )
        },
        text = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(
                    text = when {
                        message != null -> message.orEmpty()
                        first == null -> tr("Draw a new pattern (at least 4 dots)", "الگوی جدید را بکشید (حداقل ۴ نقطه)")
                        else -> tr("Draw the same pattern again", "همان الگو را دوباره بکشید")
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (message != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.4f)) {
                    PatternGridView(
                        key = reset,
                        modifier = Modifier.padding(6.dp),
                        onPattern = { dots ->
                            if (dots.size < 4) {
                                message = tr("Pattern must connect at least 4 dots", "الگو باید حداقل ۴ نقطه را وصل کند")
                                reset++
                                return@PatternGridView
                            }
                            val key = patternToKey(dots)
                            val pending = first
                            if (pending == null) {
                                if (pending == null && initialPatternKey.isNotBlank() && initialPatternKey == key) {
                                    message = tr("New pattern is the same as the old one", "الگوی جدید با قبلی یکی است")
                                    reset++
                                    return@PatternGridView
                                }
                                first = key
                                message = null
                                reset++
                            } else if (pending == key) {
                                onSave(key)
                            } else {
                                message = tr("Patterns do not match, start again", "الگوها یکی نیستند، از اول شروع کنید")
                                first = null
                                reset++
                            }
                        }
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(tr("Close", "بستن")) }
        },
        dismissButton = {
            if (initialPatternKey.isNotBlank()) {
                TextButton(onClick = { onSave("") }) {
                    Text(tr("Remove pattern", "حذف الگو"), color = MaterialTheme.colorScheme.error)
                }
            }
        }
    )
}

package ir.driveb.app.ui.screens

import ir.driveb.app.i18n.tr
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Backspace
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import ir.driveb.app.i18n.trNumber
import ir.driveb.app.ui.theme.BrandGradient
import ir.driveb.app.ui.theme.Teal

@Composable
fun LockScreen(
    biometricEnabled: Boolean,
    biometricError: String? = null,
    onBiometric: () -> Unit,
    onVerifyPin: (String) -> Boolean,
    onUnlocked: () -> Unit,
    lockoutSeconds: Int = 0
) {
    var pin by remember { mutableStateOf("") }
    var error by remember { mutableStateOf(false) }
    val lockedOut = lockoutSeconds > 0

    // Show the fingerprint prompt automatically as soon as the lock screen is visible.
    // It runs once per lock (so cancelling the prompt never re-opens it in a loop).
    val lifecycleOwner = LocalLifecycleOwner.current
    var autoPromptDone by remember { mutableStateOf(false) }
    LaunchedEffect(biometricEnabled) {
        if (biometricEnabled && !autoPromptDone &&
            lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)
        ) {
            autoPromptDone = true
            onBiometric()
        }
    }
    DisposableEffect(lifecycleOwner, biometricEnabled) {
        if (!biometricEnabled) {
            onDispose { }
        } else {
            val observer = LifecycleEventObserver { _, event ->
                if (event == Lifecycle.Event.ON_RESUME && !autoPromptDone) {
                    autoPromptDone = true
                    onBiometric()
                }
            }
            lifecycleOwner.lifecycle.addObserver(observer)
            onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
        }
    }

    fun submit(value: String) {
        if (lockedOut) {
            pin = ""
            error = true
            return
        }
        if (onVerifyPin(value)) {
            pin = ""
            error = false
            onUnlocked()
        } else {
            pin = ""
            error = true
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 28.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Spacer(Modifier.height(56.dp))
        Box(
            modifier = Modifier
                .size(84.dp)
                .clip(RoundedCornerShape(26.dp))
                .background(BrandGradient),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.Lock,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(40.dp)
            )
        }
        Spacer(Modifier.height(18.dp))
        Text("DriveB", style = MaterialTheme.typography.titleLarge, fontSize = 24.sp)
        Spacer(Modifier.height(6.dp))
        val statusText = when {
            lockedOut -> tr(
                "Too many attempts. Try again in ${lockoutSeconds}s.",
                "تلاش‌های ناموفق زیاد بود؛ ${trNumber(lockoutSeconds)} ثانیه دیگر دوباره تلاش کنید."
            )
            error -> tr("Wrong PIN. Try again.", "رمز اشتباه است؛ دوباره تلاش کنید")
            !biometricError.isNullOrBlank() -> biometricError
            biometricEnabled -> tr("Use your fingerprint or enter the 4-digit PIN", "برای ورود، اثر انگشت خود را بزنید یا رمز ۴ رقمی را وارد کنید")
            else -> tr("Enter your 4-digit PIN to continue", "برای ورود، رمز ۴ رقمی را وارد کنید")
        }
        Text(
            text = statusText,
            style = MaterialTheme.typography.bodyMedium,
            color = if (error || lockedOut || !biometricError.isNullOrBlank()) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(28.dp))

        Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
            repeat(4) { index ->
                val filled = pin.length > index
                Box(
                    modifier = Modifier
                        .size(18.dp)
                        .clip(CircleShape)
                        .then(
                            if (filled) Modifier.background(Teal)
                            else Modifier.border(2.dp, MaterialTheme.colorScheme.outline, CircleShape)
                        )
                )
            }
        }
        Spacer(Modifier.height(32.dp))

        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
            keypadRows.forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(22.dp)) {
                    row.forEach { key ->
                        when (key) {
                            "bio" -> KeypadButton(
                                label = "",
                                enabled = biometricEnabled,
                                onClick = onBiometric,
                                content = {
                                    if (biometricEnabled) {
                                        Icon(
                                            Icons.Rounded.Fingerprint,
                                            contentDescription = tr("Unlock with fingerprint", "ورود با اثر انگشت"),
                                            tint = Teal,
                                            modifier = Modifier.size(30.dp)
                                        )
                                    }
                                }
                            )
                            "del" -> KeypadButton(
                                label = "",
                                enabled = !lockedOut,
                                onClick = {
                                    if (pin.isNotEmpty()) {
                                        pin = pin.dropLast(1)
                                        error = false
                                    }
                                },
                                content = {
                                    Icon(
                                        Icons.Rounded.Backspace,
                                        contentDescription = tr("Delete", "حذف"),
                                        tint = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            )
                            else -> KeypadButton(
                                label = key,
                                enabled = !lockedOut,
                                onClick = {
                                    if (pin.length < 4) {
                                        error = false
                                        pin += key
                                        if (pin.length == 4) submit(pin)
                                    }
                                }
                            )
                        }
                    }
                }
            }
        }
    }
}

private val keypadRows = listOf(
    listOf("1", "2", "3"),
    listOf("4", "5", "6"),
    listOf("7", "8", "9"),
    listOf("bio", "0", "del")
)

@Composable
private fun KeypadButton(
    label: String,
    onClick: () -> Unit,
    enabled: Boolean = true,
    content: @Composable (() -> Unit)? = null
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surface,
        shadowElevation = 1.dp,
        modifier = Modifier.size(74.dp)
    ) {
        Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
            if (content != null) {
                content()
            } else {
                Text(
                    text = label,
                    fontSize = 26.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = MaterialTheme.colorScheme.onSurface
                )
            }
        }
    }
}

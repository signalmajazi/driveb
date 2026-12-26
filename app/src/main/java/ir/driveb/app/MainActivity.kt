package ir.driveb.app

import android.os.Bundle
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.driveb.app.data.AppSettings
import ir.driveb.app.data.PinHasher
import ir.driveb.app.i18n.AppLanguage
import ir.driveb.app.i18n.CurrentLanguage
import ir.driveb.app.i18n.tr
import ir.driveb.app.transfer.TransferStatus
import ir.driveb.app.tools.ToolSettings
import ir.driveb.app.tools.ToolsScreen
import ir.driveb.app.ui.screens.BrowserScreen
import ir.driveb.app.ui.screens.LockScreen
import ir.driveb.app.ui.screens.PatternLockScreen
import ir.driveb.app.ui.screens.ServerEditScreen
import ir.driveb.app.ui.screens.ServersScreen
import ir.driveb.app.ui.screens.SettingsScreen
import ir.driveb.app.ui.screens.TransfersScreen
import ir.driveb.app.ui.screens.VaultScreen
import ir.driveb.app.vps.VpsScreen
import ir.driveb.app.ui.theme.DriveBTheme
import ir.driveb.app.ui.theme.HeaderGradientDark
import ir.driveb.app.ui.theme.HeaderGradientLight
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val app = application as App
        setContent {
            val settings by app.settingsRepository.settings
                .collectAsStateWithLifecycle(initialValue = AppSettings())
            val darkTheme = when (settings.theme) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }
            val systemLanguage = remember { java.util.Locale.getDefault().language }
            val language = AppLanguage.resolve(settings.language, systemLanguage)
            // Keep the process-wide language in sync before children read it.
            CurrentLanguage.set(language)
            val layoutDirection = if (AppLanguage.isRtl(language)) LayoutDirection.Rtl else LayoutDirection.Ltr
            DriveBTheme(darkTheme = darkTheme, accentKey = settings.accent) {
                CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                    AppRoot(app = app, settings = settings, darkTheme = darkTheme)
                }
            }
        }
    }
}

@Composable
private fun AppRoot(app: App, settings: AppSettings, darkTheme: Boolean) {
    val activity = LocalContext.current as FragmentActivity
    val scope = rememberCoroutineScope()

    val notificationPermission = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission()
    ) { /* optional: transfers still work without notification permission */ }
    LaunchedEffect(Unit) {
        if (android.os.Build.VERSION.SDK_INT >= 33) {
            val granted = ContextCompat.checkSelfPermission(
                activity,
                android.Manifest.permission.POST_NOTIFICATIONS
            ) == android.content.pm.PackageManager.PERMISSION_GRANTED
            if (!granted) notificationPermission.launch(android.Manifest.permission.POST_NOTIFICATIONS)
        }
    }

    val pinLockActive = settings.lockEnabled && settings.pinHash.isNotBlank()
    val patternLockActive = settings.patternHash.isNotBlank()
    val lockActive = pinLockActive || patternLockActive
    var locked by remember { mutableStateOf(false) }
    var lockInitialized by remember { mutableStateOf(false) }
    var usePin by remember { mutableStateOf(false) }
    var pendingServerId by remember { mutableStateOf(-1L) }
    var biometricBusy by remember { mutableStateOf(false) }
    var biometricError by remember { mutableStateOf<String?>(null) }

    // Hide the app preview in the Android recents screen when requested in settings.
    DisposableEffect(settings.hideInRecents) {
        val flag = android.view.WindowManager.LayoutParams.FLAG_SECURE
        if (settings.hideInRecents) activity.window.addFlags(flag) else activity.window.clearFlags(flag)
        onDispose { if (settings.hideInRecents) activity.window.clearFlags(flag) }
    }

    LaunchedEffect(lockActive) {
        if (!lockInitialized) {
            lockInitialized = true
            if (lockActive) locked = true
        } else if (!lockActive) {
            locked = false
        }
    }

    // Auto lock after leaving the app
    val lifecycleOwner = LocalLifecycleOwner.current
    var backgroundAt by remember { mutableStateOf(0L) }
    DisposableEffect(lifecycleOwner, lockActive, settings.autoLockMinutes) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_STOP -> backgroundAt = System.currentTimeMillis()
                Lifecycle.Event.ON_START -> {
                    if (lockActive && backgroundAt > 0L) {
                        val timeout = settings.autoLockMinutes * 60_000L
                        if (timeout <= 0L || System.currentTimeMillis() - backgroundAt >= timeout) {
                            locked = true
                            usePin = false
                            biometricError = null
                        }
                    }
                    backgroundAt = 0L
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    if (locked) {
        if (patternLockActive && !(usePin && pinLockActive)) {
            PatternLockScreen(
                onVerify = { key -> PinHasher.verify(key, settings.patternHash) },
                onUnlocked = {
                    backgroundAt = 0L
                    biometricBusy = false
                    biometricError = null
                    usePin = false
                    locked = false
                },
                onUsePin = if (pinLockActive) {
                    {
                        usePin = true
                        biometricError = null
                    }
                } else null
            )
        } else {
            LockScreen(
                biometricEnabled = settings.biometricEnabled,
                biometricError = biometricError,
                onBiometric = {
                    if (!biometricBusy) {
                        biometricBusy = true
                        biometricError = null
                        promptBiometric(
                            activity = activity,
                            onSuccess = {
                                biometricBusy = false
                                biometricError = null
                                backgroundAt = 0L
                                usePin = false
                                locked = false
                            },
                            onError = { code, message ->
                                biometricBusy = false
                                biometricError = biometricErrorMessage(code, message)
                            }
                        )
                    }
                },
                onVerifyPin = { pin -> PinHasher.verify(pin, settings.pinHash) },
                onUnlocked = {
                    backgroundAt = 0L
                    biometricBusy = false
                    biometricError = null
                    usePin = false
                    locked = false
                }
            )
        }
        return
    }

    var tab by rememberSaveable { mutableStateOf(0) }
    var browserServerId by rememberSaveable { mutableStateOf(-1L) }
    var vpsServerId by rememberSaveable { mutableStateOf(-1L) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var editServerId by rememberSaveable { mutableStateOf(0L) }

    // Multiple open servers kept as tabs (ids stored as a comma-separated list).
    var openTabsCsv by rememberSaveable { mutableStateOf("") }
    val openTabs = remember(openTabsCsv) {
        openTabsCsv.split(',')
            .mapNotNull { it.trim().toLongOrNull() }
            .filter { it > 0L }
            .distinct()
    }
    var tabNames by remember { mutableStateOf<Map<Long, String>>(emptyMap()) }
    LaunchedEffect(openTabsCsv) {
        val map = HashMap<Long, String>()
        for (serverTabId in openTabs) {
            val server = app.serverRepository.get(serverTabId)
            if (server != null) map[serverTabId] = server.name.ifBlank { server.host }
        }
        tabNames = map
    }
    fun saveTabs(list: List<Long>) {
        openTabsCsv = list.distinct().joinToString(",")
    }

    // Open a server that was waiting behind the per-server lock after unlocking.
    LaunchedEffect(locked, pendingServerId) {
        val id = pendingServerId
        if (!locked && id > 0L) {
            pendingServerId = -1L
            if (id !in openTabs) saveTabs(openTabs + id)
            browserServerId = id
        }
    }

    val transfers by app.transferManager.tasks.collectAsStateWithLifecycle(initialValue = emptyList())
    val activeTransfers = transfers.count {
        it.status == TransferStatus.RUNNING || it.status == TransferStatus.QUEUED
    }
    // Optional: keep the screen on while files are being transferred.
    DisposableEffect(settings.keepScreenOn, activeTransfers > 0) {
        val flag = android.view.WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
        val keepOn = settings.keepScreenOn && activeTransfers > 0
        if (keepOn) activity.window.addFlags(flag) else activity.window.clearFlags(flag)
        onDispose { if (keepOn) activity.window.clearFlags(flag) }
    }

    val background = if (darkTheme) HeaderGradientDark else HeaderGradientLight

    when {
        vpsServerId > 0L -> {
            val vpsId = vpsServerId
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(background)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                VpsScreen(
                    serverId = vpsId,
                    onBack = { vpsServerId = -1L }
                )
            }
        }
        browserServerId > 0L -> {
            val activeId = browserServerId
            BackHandler {
                val remaining = openTabs.filter { it != activeId }
                saveTabs(remaining)
                browserServerId = remaining.lastOrNull() ?: -1L
            }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(background)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                Column(modifier = Modifier.fillMaxSize()) {
                    if (openTabs.size > 1) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .horizontalScroll(rememberScrollState())
                                .padding(horizontal = 12.dp, vertical = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            openTabs.forEach { serverTabId ->
                                FilterChip(
                                    selected = serverTabId == activeId,
                                    onClick = { browserServerId = serverTabId },
                                    label = {
                                        Text(
                                            text = tabNames[serverTabId] ?: tr("Server", "سرور"),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    },
                                    trailingIcon = {
                                        Icon(
                                            Icons.Rounded.Close,
                                            contentDescription = tr("Close tab", "بستن تب"),
                                            modifier = Modifier
                                                .size(16.dp)
                                                .clickable {
                                                    val remaining = openTabs.filter { it != serverTabId }
                                                    saveTabs(remaining)
                                                    if (activeId == serverTabId) {
                                                        browserServerId = remaining.lastOrNull() ?: -1L
                                                    }
                                                }
                                        )
                                    }
                                )
                            }
                        }
                    }
                    BrowserScreen(
                        serverId = activeId,
                        onBack = {
                            val remaining = openTabs.filter { it != activeId }
                            saveTabs(remaining)
                            browserServerId = remaining.lastOrNull() ?: -1L
                        },
                        modifier = Modifier.weight(1f)
                    )
                }
            }
        }
        editing -> {
            BackHandler { editing = false }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(background)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                ServerEditScreen(
                    serverId = if (editServerId > 0L) editServerId else null,
                    onDone = {
                        editing = false
                        editServerId = 0L
                    }
                )
            }
        }
        else -> {
            // First back returns to the home tab; on home, two quick back presses exit.
            var lastBackAt by remember { mutableStateOf(0L) }
            BackHandler {
                if (tab != AppTab.SERVERS.ordinal) {
                    tab = AppTab.SERVERS.ordinal
                    lastBackAt = 0L
                } else {
                    val now = System.currentTimeMillis()
                    if (now - lastBackAt <= 2200L) {
                        activity.finish()
                    } else {
                        lastBackAt = now
                        Toast.makeText(
                            activity,
                            tr("Press back again to exit", "برای خروج، دوباره دکمه برگشت را بزنید"),
                            Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    val navShape = RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)
                    NavigationBar(
                        containerColor = MaterialTheme.colorScheme.surface,
                        tonalElevation = 0.dp,
                        modifier = Modifier
                            .clip(navShape)
                            .border(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.75f), navShape)
                    ) {
                        AppTab.entries.forEach { item ->
                            NavigationBarItem(
                                selected = tab == item.ordinal,
                                onClick = { tab = item.ordinal },
                                icon = {
                                    if (item == AppTab.TRANSFERS && activeTransfers > 0) {
                                        BadgedBox(badge = {
                                            Badge { Text(activeTransfers.toString()) }
                                        }) {
                                            Icon(item.icon, contentDescription = item.label)
                                        }
                                    } else {
                                        Icon(item.icon, contentDescription = item.label)
                                    }
                                },
                                label = { Text(item.label) },
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.primary,
                                    selectedTextColor = MaterialTheme.colorScheme.primary,
                                    indicatorColor = MaterialTheme.colorScheme.primaryContainer
                                )
                            )
                        }
                    }
                }
            ) { inner ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(background)
                        .padding(inner)
                        .statusBarsPadding()
                ) {
                    when (AppTab.entries.getOrElse(tab) { AppTab.SERVERS }) {
                        AppTab.SERVERS -> ServersScreen(
                            onAddServer = {
                                editServerId = 0L
                                editing = true
                            },
                            onEditServer = { id ->
                                editServerId = id
                                editing = true
                            },
                            onOpenServer = { id ->
                                val lockedServer = lockActive && id in ToolSettings.lockedServers(app)
                                if (lockedServer) {
                                    pendingServerId = id
                                    usePin = false
                                    biometricError = null
                                    locked = true
                                } else {
                                    if (id !in openTabs) saveTabs(openTabs + id)
                                    browserServerId = id
                                }
                            }
                        )
                        AppTab.TRANSFERS -> TransfersScreen(transferManager = app.transferManager)
                        AppTab.TOOLS -> ToolsScreen(onOpenVps = { vpsServerId = it })
                        AppTab.VAULT -> VaultScreen()
                        AppTab.SETTINGS -> SettingsScreen()
                    }
                }
            }
        }
    }
}

private enum class AppTab(val labelEn: String, val labelFa: String, val icon: ImageVector) {
    SERVERS("Home", "خانه", Icons.Rounded.Home),
    TRANSFERS("Transfers", "انتقال‌ها", Icons.Rounded.SwapVert),
    TOOLS("Tools", "ابزارها", Icons.Rounded.Build),
    VAULT("Vault", "گاوصندوق", Icons.Rounded.Lock),
    SETTINGS("Settings", "تنظیمات", Icons.Rounded.Settings);

    val label: String get() = tr(labelEn, labelFa)
}

/** Same authenticator set used by Settings and the lock screen prompt (all biometrics). */
private val BIOMETRIC_AUTHENTICATORS: Int =
    BiometricManager.Authenticators.BIOMETRIC_STRONG or
        BiometricManager.Authenticators.BIOMETRIC_WEAK

private const val BIOMETRIC_ERROR_UNAVAILABLE = -100

private fun biometricErrorMessage(code: Int, fallback: String): String? = when (code) {
    // Dismissing the prompt is not an error; the PIN keypad stays available.
    BiometricPrompt.ERROR_USER_CANCELED,
    BiometricPrompt.ERROR_NEGATIVE_BUTTON,
    BiometricPrompt.ERROR_CANCELED -> null
    BiometricPrompt.ERROR_LOCKOUT ->
        tr("Fingerprint sensor is temporarily locked; use your 4-digit PIN", "حسگر اثر انگشت موقتاً قفل شده؛ از رمز ۴ رقمی استفاده کنید")
    BiometricPrompt.ERROR_LOCKOUT_PERMANENT ->
        tr("Fingerprint unlock is locked; unlock the device with your PIN first", "ورود با اثر انگشت قفل شده؛ ابتدا با رمز دستگاه باز کنید")
    BiometricPrompt.ERROR_HW_UNAVAILABLE,
    BiometricPrompt.ERROR_HW_NOT_PRESENT,
    BiometricPrompt.ERROR_NO_BIOMETRICS ->
        tr("Fingerprint is not available on this device; use your 4-digit PIN", "اثر انگشت در این دستگاه فعال نیست؛ از رمز ۴ رقمی استفاده کنید")
    else -> fallback.ifBlank { tr("Fingerprint unlock failed; please try again", "ورود با اثر انگشت ناموفق بود؛ دوباره تلاش کنید") }
}

private fun promptBiometric(
    activity: FragmentActivity,
    onSuccess: () -> Unit,
    onError: (Int, String) -> Unit
) {
    val available = BiometricManager.from(activity)
        .canAuthenticate(BIOMETRIC_AUTHENTICATORS) == BiometricManager.BIOMETRIC_SUCCESS
    if (!available) {
        onError(
            BIOMETRIC_ERROR_UNAVAILABLE,
            tr("Fingerprint is not available on this device; use your 4-digit PIN", "اثر انگشت در این دستگاه فعال نیست؛ از رمز ۴ رقمی استفاده کنید")
        )
        return
    }
    val executor = ContextCompat.getMainExecutor(activity)
    val prompt = BiometricPrompt(
        activity,
        executor,
        object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                onSuccess()
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                onError(errorCode, errString.toString())
            }
        }
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle(tr("App lock", "قفل برنامه"))
        .setSubtitle(tr("Scan your fingerprint or enter your 4-digit PIN to continue", "برای ورود، اثر انگشت خود را بزنید یا رمز ۴ رقمی را وارد کنید"))
        .setNegativeButtonText(tr("Use PIN", "ورود با رمز"))
        .setAllowedAuthenticators(BIOMETRIC_AUTHENTICATORS)
        .build()
    try {
        prompt.authenticate(info)
    } catch (e: Exception) {
        onError(
            BIOMETRIC_ERROR_UNAVAILABLE,
            tr("Could not show the fingerprint prompt; use your 4-digit PIN", "نمایش اثر انگشت ممکن نشد؛ از رمز ۴ رقمی استفاده کنید")
        )
    }
}

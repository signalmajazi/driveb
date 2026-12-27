package ir.driveb.app

import android.content.Intent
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
import androidx.compose.material.icons.rounded.Check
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
import androidx.compose.material3.FilterChipDefaults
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
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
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
import ir.driveb.app.data.UnlockGuard
import ir.driveb.app.i18n.AppLanguage
import ir.driveb.app.i18n.CurrentLanguage
import ir.driveb.app.i18n.tr
import ir.driveb.app.transfer.TransferStatus
import ir.driveb.app.tools.ToolSettings
import ir.driveb.app.tools.ToolsScreen
import ir.driveb.app.ui.screens.BrowserScreen
import ir.driveb.app.ui.screens.LockScreen
import ir.driveb.app.ui.screens.PatternLockScreen
import ir.driveb.app.ui.components.LocalAppLocked
import ir.driveb.app.ui.screens.ServerEditScreen
import ir.driveb.app.ui.screens.ServersScreen
import ir.driveb.app.ui.screens.SettingsScreen
import ir.driveb.app.ui.screens.TransfersScreen
import ir.driveb.app.ui.screens.VaultScreen
import ir.driveb.app.vps.VpsScreen
import ir.driveb.app.ui.theme.DriveBTheme
import ir.driveb.app.ui.theme.HeaderGradientDark
import ir.driveb.app.ui.theme.HeaderGradientLight
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

class MainActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleDeepLink(intent)
        enableEdgeToEdge()
        val app = application as App
        setContent {
            // Wait for the stored settings before showing anything: the very first
            // frame must already know whether the app lock is enabled.
            val settingsState by app.settingsRepository.settings
                .map<AppSettings, AppSettings?> { it }
                .collectAsStateWithLifecycle(initialValue = null)
            val settings = settingsState ?: AppSettings()
            val darkTheme = when (settings.theme) {
                "light" -> false
                "dark" -> true
                else -> isSystemInDarkTheme()
            }
            val systemLanguage = remember { java.util.Locale.getDefault().language }
            val language = AppLanguage.resolve(settings.language, systemLanguage)
            // Keep the process-wide language in sync before children read it.
            CurrentLanguage.set(language)
            LaunchedEffect(language) { ToolSettings.setCachedLanguage(this@MainActivity, language) }
            val layoutDirection = if (AppLanguage.isRtl(language)) LayoutDirection.Rtl else LayoutDirection.Ltr
            DriveBTheme(darkTheme = darkTheme, accentKey = settings.accent) {
                CompositionLocalProvider(LocalLayoutDirection provides layoutDirection) {
                    if (settingsState != null) {
                        AppRoot(app = app, settings = settings, darkTheme = darkTheme)
                    } else {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .background(MaterialTheme.colorScheme.background)
                        )
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleDeepLink(intent)
    }

    /** Widget taps carry EXTRA_OPEN_VPS; notifications may carry EXTRA_OPEN_TAB. */
    private fun handleDeepLink(intent: Intent?) {
        if (intent == null) return
        val vps = intent.getLongExtra(EXTRA_OPEN_VPS, 0L)
        val tabName = intent.getStringExtra(EXTRA_OPEN_TAB).orEmpty()
        if (vps > 0L || tabName.isNotBlank()) {
            deepLink.value = DeepLink(vpsServerId = vps, tab = tabName)
            intent.removeExtra(EXTRA_OPEN_VPS)
            intent.removeExtra(EXTRA_OPEN_TAB)
        }
    }

    companion object {
        const val EXTRA_OPEN_VPS = "open_vps"
        const val EXTRA_OPEN_TAB = "open_tab"

        /** Set by [handleDeepLink] and consumed once by AppRoot. */
        val deepLink = MutableStateFlow(DeepLink())
    }
}

/** In-app navigation request coming from a widget or notification. */
data class DeepLink(val vpsServerId: Long = 0L, val tab: String = "")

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
    // Start locked when protection is on (settings are already loaded at this point).
    var locked by remember { mutableStateOf(lockActive) }
    var usePin by remember { mutableStateOf(false) }
    var pendingServerId by remember { mutableStateOf(-1L) }
    var biometricBusy by remember { mutableStateOf(false) }
    var biometricError by remember { mutableStateOf<String?>(null) }

    // Hide the app preview in the Android recents screen when requested in settings,
    // and always block screenshots/recents snapshots while the lock overlay is up.
    DisposableEffect(settings.hideInRecents, locked) {
        val flag = android.view.WindowManager.LayoutParams.FLAG_SECURE
        val secure = settings.hideInRecents || locked
        if (secure) activity.window.addFlags(flag) else activity.window.clearFlags(flag)
        onDispose { if (secure) activity.window.clearFlags(flag) }
    }

    LaunchedEffect(lockActive) {
        // Removing the lock releases it. Enabling it takes effect the next time the app
        // is backgrounded, so finishing PIN/pattern setup is not interrupted.
        if (!lockActive) locked = false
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

    // Navigation state lives above the lock gate, so locking and unlocking returns the
    // user to exactly the same tab, server, browser tab, tool or dialog.
    var tab by rememberSaveable { mutableStateOf(AppTab.SERVERS.ordinal) }
    var browserServerId by rememberSaveable { mutableStateOf(-1L) }
    var vpsServerId by rememberSaveable { mutableStateOf(-1L) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var editServerId by rememberSaveable { mutableStateOf(0L) }

    // Widget / notification deep links: open a server panel or switch tab once.
    var pendingDeepVps by remember { mutableStateOf(-1L) }
    val deepLink by MainActivity.deepLink.collectAsStateWithLifecycle()
    LaunchedEffect(deepLink) {
        val link = deepLink
        if (link.tab == "tools") tab = AppTab.TOOLS.ordinal
        if (link.vpsServerId > 0L) {
            val id = link.vpsServerId
            val lockedServer = lockActive && id in ToolSettings.lockedServers(app)
            if (lockedServer) {
                pendingDeepVps = id
                usePin = false
                biometricError = null
                locked = true
            } else {
                vpsServerId = id
            }
        }
        if (link != DeepLink()) MainActivity.deepLink.value = DeepLink()
    }

    // Multiple open servers kept as tabs (ids stored as a comma-separated list).
    var openTabsCsv by rememberSaveable { mutableStateOf("") }

    // Keeps each tab's (and each tool page's) state alive while another tab is shown.
    val tabStateHolder = rememberSaveableStateHolder()

    // Brute-force protection for the PIN / pattern gate.
    var lockoutSeconds by remember { mutableStateOf(0) }
    LaunchedEffect(locked) {
        while (locked) {
            val remaining = UnlockGuard.remainingSeconds(activity)
            if (remaining != lockoutSeconds) lockoutSeconds = remaining
            delay(if (remaining > 0) 500L else 1000L)
        }
        lockoutSeconds = 0
    }

    fun unlockSuccess() {
        UnlockGuard.reset(activity)
        backgroundAt = 0L
        biometricBusy = false
        biometricError = null
        usePin = false
        locked = false
        if (pendingDeepVps > 0L) {
            vpsServerId = pendingDeepVps
            pendingDeepVps = -1L
        }
    }

    fun verifyCode(code: String, storedHash: String, isPattern: Boolean): Boolean {
        if (UnlockGuard.isLocked(activity)) {
            lockoutSeconds = UnlockGuard.remainingSeconds(activity)
            return false
        }
        val ok = PinHasher.verify(code, storedHash)
        if (ok) {
            if (PinHasher.needsUpgrade(storedHash)) {
                // Transparently re-hash with the stronger, versioned work factor.
                val upgraded = PinHasher.hash(code)
                scope.launch {
                    if (isPattern) {
                        app.settingsRepository.update { it.copy(patternHash = upgraded) }
                    } else {
                        app.settingsRepository.update { it.copy(pinHash = upgraded) }
                    }
                }
            }
            UnlockGuard.reset(activity)
        } else {
            UnlockGuard.recordFailure(activity)
            lockoutSeconds = UnlockGuard.remainingSeconds(activity)
        }
        return ok
    }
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

    // The app content always stays composed below; the lock is an overlay on top.
    // Dialogs are windows of their own, so they are told to stay hidden while locked.
    CompositionLocalProvider(LocalAppLocked provides locked) {
    Box(modifier = Modifier.fillMaxSize()) {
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
                                    leadingIcon = if (serverTabId == activeId) {
                                        {
                                            Icon(
                                                Icons.Rounded.Check,
                                                contentDescription = null,
                                                modifier = Modifier.size(16.dp)
                                            )
                                        }
                                    } else null,
                                    colors = FilterChipDefaults.filterChipColors(
                                        selectedContainerColor = MaterialTheme.colorScheme.primary,
                                        selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                        selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary,
                                        selectedTrailingIconColor = MaterialTheme.colorScheme.onPrimary
                                    ),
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
                    val currentTab = AppTab.entries.getOrElse(tab) { AppTab.SERVERS }
                    tabStateHolder.SaveableStateProvider(currentTab.ordinal) {
                    when (currentTab) {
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

        // Opaque lock overlay: everything underneath keeps its state and comes back
        // untouched the moment the user unlocks.
        if (locked) {
            BackHandler { /* back is disabled while locked */ }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .pointerInput(Unit) {
                        awaitPointerEventScope {
                            while (true) {
                                val event = awaitPointerEvent(PointerEventPass.Initial)
                                event.changes.forEach { it.consume() }
                            }
                        }
                    }
            ) {
                if (patternLockActive && !(usePin && pinLockActive)) {
                    PatternLockScreen(
                        onVerify = { key -> verifyCode(key, settings.patternHash, isPattern = true) },
                        onUnlocked = { unlockSuccess() },
                        onUsePin = if (pinLockActive) {
                            {
                                usePin = true
                                biometricError = null
                            }
                        } else null,
                        lockoutSeconds = lockoutSeconds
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
                                    onSuccess = { unlockSuccess() },
                                    onError = { code, message ->
                                        biometricBusy = false
                                        biometricError = biometricErrorMessage(code, message)
                                    }
                                )
                            }
                        },
                        onVerifyPin = { pin -> verifyCode(pin, settings.pinHash, isPattern = false) },
                        onUnlocked = { unlockSuccess() },
                        lockoutSeconds = lockoutSeconds
                    )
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

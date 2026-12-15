package ir.ftpmanager.app

import android.os.Bundle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.background
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.Badge
import androidx.compose.material3.BadgedBox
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
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.ftpmanager.app.data.AppSettings
import ir.ftpmanager.app.data.PinHasher
import ir.ftpmanager.app.transfer.TransferStatus
import ir.ftpmanager.app.ui.screens.BrowserScreen
import ir.ftpmanager.app.ui.screens.LockScreen
import ir.ftpmanager.app.ui.screens.ServerEditScreen
import ir.ftpmanager.app.ui.screens.ServersScreen
import ir.ftpmanager.app.ui.screens.SettingsScreen
import ir.ftpmanager.app.ui.screens.TransfersScreen
import ir.ftpmanager.app.ui.theme.FtpManagerTheme
import ir.ftpmanager.app.ui.theme.HeaderGradientDark
import ir.ftpmanager.app.ui.theme.HeaderGradientLight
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
            FtpManagerTheme(darkTheme = darkTheme) {
                CompositionLocalProvider(LocalLayoutDirection provides LayoutDirection.Rtl) {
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

    val lockActive = settings.lockEnabled && settings.pinHash.isNotBlank()
    var locked by remember { mutableStateOf(false) }
    var lockInitialized by remember { mutableStateOf(false) }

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
        LockScreen(
            biometricEnabled = settings.biometricEnabled,
            onBiometric = {
                promptBiometric(
                    activity = activity,
                    onSuccess = { locked = false },
                    onError = { /* keep locked */ }
                )
            },
            onVerifyPin = { pin -> PinHasher.verify(pin, settings.pinHash) },
            onUnlocked = { locked = false }
        )
        return
    }

    var tab by rememberSaveable { mutableStateOf(0) }
    var browserServerId by rememberSaveable { mutableStateOf(-1L) }
    var editing by rememberSaveable { mutableStateOf(false) }
    var editServerId by rememberSaveable { mutableStateOf(0L) }

    val transfers by app.transferManager.tasks.collectAsStateWithLifecycle(initialValue = emptyList())
    val activeTransfers = transfers.count {
        it.status == TransferStatus.RUNNING || it.status == TransferStatus.QUEUED
    }

    val background = if (darkTheme) HeaderGradientDark else HeaderGradientLight

    when {
        browserServerId > 0L -> {
            BackHandler { browserServerId = -1L }
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(background)
                    .statusBarsPadding()
                    .navigationBarsPadding()
            ) {
                BrowserScreen(
                    serverId = browserServerId,
                    onBack = { browserServerId = -1L }
                )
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
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                contentWindowInsets = WindowInsets(0, 0, 0, 0),
                bottomBar = {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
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
                    when (AppTab.entries[tab]) {
                        AppTab.SERVERS -> ServersScreen(
                            onAddServer = {
                                editServerId = 0L
                                editing = true
                            },
                            onEditServer = { id ->
                                editServerId = id
                                editing = true
                            },
                            onOpenServer = { id -> browserServerId = id }
                        )
                        AppTab.TRANSFERS -> TransfersScreen(transferManager = app.transferManager)
                        AppTab.SETTINGS -> SettingsScreen()
                    }
                }
            }
        }
    }
}

private enum class AppTab(val label: String, val icon: ImageVector) {
    SERVERS("سرورها", Icons.Rounded.Dns),
    TRANSFERS("انتقال‌ها", Icons.Rounded.SwapVert),
    SETTINGS("تنظیمات", Icons.Rounded.Settings)
}

private fun promptBiometric(
    activity: FragmentActivity,
    onSuccess: () -> Unit,
    onError: (String) -> Unit
) {
    val authenticators = BiometricManager.Authenticators.BIOMETRIC_STRONG or
        BiometricManager.Authenticators.DEVICE_CREDENTIAL
    val available = BiometricManager.from(activity)
        .canAuthenticate(authenticators) == BiometricManager.BIOMETRIC_SUCCESS
    if (!available) {
        onError("اثر انگشت در دسترس نیست")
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
                onError(errString.toString())
            }
        }
    )
    val info = BiometricPrompt.PromptInfo.Builder()
        .setTitle("قفل برنامه")
        .setSubtitle("برای ورود، هویت خود را تأیید کنید")
        .setAllowedAuthenticators(authenticators)
        .build()
    prompt.authenticate(info)
}

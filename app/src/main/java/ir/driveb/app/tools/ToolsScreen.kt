package ir.driveb.app.tools

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.NotificationsActive
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Backup
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Difference
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.EnhancedEncryption
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Password
import androidx.compose.material.icons.rounded.ManageAccounts
import androidx.compose.material.icons.rounded.Phishing
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Extension
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.saveable.rememberSaveableStateHolder
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import ir.driveb.app.App
import ir.driveb.app.i18n.tr
import ir.driveb.app.ui.components.ScreenHeader
import ir.driveb.app.ui.components.TintedIconBox
import ir.driveb.app.ui.theme.Teal

enum class ToolsPage {
    HUB, VPS_PICKER, MONITORS, ALERTS, BACKUP, SYNC, AUTO_UPLOAD, FXP,
    NET_TOOLS, SITE_REPORT, CLOUDFLARE, GLOBAL_SEARCH, DIFF, CRYPTO, QR, TOTP,
    PROFILES, LOCKED_SERVERS, ENCRYPTED_BACKUP, INTEGRATIONS,
    CPANEL, CUSTOMERS, HEALTH, SERVER_OPS
}

@Composable
fun ToolsScreen(
    onOpenVps: (Long) -> Unit,
    modifier: Modifier = Modifier
) {
    // Saved, so switching tab, locking the app or process recreation never throws the
    // user back to the tools hub.
    var page by rememberSaveable { mutableStateOf(ToolsPage.HUB) }
    val toolStateHolder = rememberSaveableStateHolder()
    val context = LocalContext.current
    val app = context.applicationContext as App
    val servers by app.serverRepository.servers.collectAsStateWithLifecycle(initialValue = emptyList())

    // Hardware/gesture back inside a tool page returns to the tools hub first.
    BackHandler(enabled = page != ToolsPage.HUB) {
        page = ToolsPage.HUB
    }

    Box(modifier = modifier.fillMaxSize()) {
        toolStateHolder.SaveableStateProvider(page.name) {
        when (page) {
            ToolsPage.HUB -> ToolsHub(
                onOpen = { page = it }
            )
            ToolsPage.VPS_PICKER -> VpsPickerPage(
                servers = servers,
                onBack = { page = ToolsPage.HUB },
                onOpenVps = onOpenVps
            )
            ToolsPage.MONITORS -> MonitorsScreen(onBack = { page = ToolsPage.HUB })
            ToolsPage.ALERTS -> AlertsScreen(servers = servers, onBack = { page = ToolsPage.HUB })
            ToolsPage.BACKUP -> BackupScreen(servers = servers, onBack = { page = ToolsPage.HUB })
            ToolsPage.SYNC -> SyncScreen(servers = servers, onBack = { page = ToolsPage.HUB })
            ToolsPage.AUTO_UPLOAD -> AutoUploadScreen(servers = servers, onBack = { page = ToolsPage.HUB })
            ToolsPage.FXP -> FxpScreen(servers = servers, onBack = { page = ToolsPage.HUB })
            ToolsPage.NET_TOOLS -> NetToolsScreen(onBack = { page = ToolsPage.HUB })
            ToolsPage.SITE_REPORT -> SiteReportScreen(servers = servers, onBack = { page = ToolsPage.HUB })
            ToolsPage.CLOUDFLARE -> CloudflareScreen(onBack = { page = ToolsPage.HUB })
            ToolsPage.GLOBAL_SEARCH -> GlobalSearchScreen(servers = servers, onBack = { page = ToolsPage.HUB })
            ToolsPage.DIFF -> DiffScreen(onBack = { page = ToolsPage.HUB })
            ToolsPage.CRYPTO -> CryptoScreen(onBack = { page = ToolsPage.HUB })
            ToolsPage.QR -> QrScreen(onBack = { page = ToolsPage.HUB })
            ToolsPage.TOTP -> TotpScreen(onBack = { page = ToolsPage.HUB })
            ToolsPage.PROFILES -> ProfilesScreen(servers = servers, onBack = { page = ToolsPage.HUB })
            ToolsPage.LOCKED_SERVERS -> LockedServersScreen(servers = servers, onBack = { page = ToolsPage.HUB })
            ToolsPage.ENCRYPTED_BACKUP -> EncryptedBackupScreen(onBack = { page = ToolsPage.HUB })
            ToolsPage.INTEGRATIONS -> IntegrationsScreen(onBack = { page = ToolsPage.HUB })
            ToolsPage.CPANEL -> CpanelScreen(onBack = { page = ToolsPage.HUB })
            ToolsPage.CUSTOMERS -> CustomersScreen(servers = servers, onBack = { page = ToolsPage.HUB })
            ToolsPage.HEALTH -> HealthDashboardScreen(servers = servers, onBack = { page = ToolsPage.HUB })
            ToolsPage.SERVER_OPS -> ServerOpsScreen(servers = servers, onBack = { page = ToolsPage.HUB })
        }
        }
    }
}

@Composable
private fun ToolsHub(onOpen: (ToolsPage) -> Unit) {
    Column(modifier = Modifier.fillMaxSize().padding(horizontal = 14.dp)) {
        ScreenHeader(
            title = tr("Tools", "ابزارها"),
            subtitle = tr("Server panel, backup, monitoring, network and security tools", "پنل سرور، پشتیبان‌گیری، پایش، شبکه و ابزارهای امنیتی")
        )
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(top = 8.dp, bottom = 110.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            HubSection(tr("Server & VPS", "سرور و VPS"))
            HubCard {
                HubRow(
                    icon = Icons.Rounded.Terminal,
                    title = tr("Server panel (SSH)", "پنل سرور (SSH)"),
                    subtitle = tr("Terminal, live dashboard, processes, services, logs, firewall, users, cron, MySQL, disk and grep", "ترمینال، داشبورد زنده، پروسه‌ها، سرویس‌ها، لاگ‌ها، فایروال، کاربران، کرون، MySQL، دیسک و جستجو در فایل‌ها"),
                    onClick = { onOpen(ToolsPage.VPS_PICKER) }
                )
                HubDivider()
                HubRow(
                    icon = Icons.Rounded.MonitorHeart,
                    title = tr("Server health dashboard", "داشبورد سلامت سرورها"),
                    subtitle = tr("CPU, RAM, disk, load and uptime of all SSH servers at a glance", "CPU، رم، دیسک، بار و آپ‌تایم همه سرورهای SSH در یک نگاه"),
                    onClick = { onOpen(ToolsPage.HEALTH) }
                )
                HubDivider()
                HubRow(
                    icon = Icons.Rounded.CloudQueue,
                    title = tr("cPanel & WHM", "cPanel و WHM"),
                    subtitle = tr("Domains, mailboxes, databases and hosting accounts with an API token", "دامنه‌ها، ایمیل‌ها، دیتابیس‌ها و حساب‌های هاستینگ با توکن API"),
                    onClick = { onOpen(ToolsPage.CPANEL) }
                )
                HubDivider()
                HubRow(
                    icon = Icons.Rounded.ManageAccounts,
                    title = tr("Customers & subscriptions", "مشتریان و اشتراک‌ها"),
                    subtitle = tr("Track plans, expiry dates, payments and export CSV", "پیگیری پلن‌ها، تاریخ انقضا، پرداخت‌ها و خروجی CSV"),
                    onClick = { onOpen(ToolsPage.CUSTOMERS) }
                )
            }

            HubSection(tr("Monitoring & alerts", "پایش و هشدار"))
            HubCard {
                HubRow(
                    icon = Icons.Rounded.MonitorHeart,
                    title = tr("Uptime & SSL monitor", "پایش آپ‌تایم و SSL"),
                    subtitle = tr("Watch sites and domains and get notified when they fail or certificates expire", "پایش سایت‌ها و دامنه‌ها و اطلاع هنگام قطعی یا نزدیک‌شدن انقضای گواهی"),
                    onClick = { onOpen(ToolsPage.MONITORS) }
                )
                HubDivider()
                HubRow(
                    icon = Icons.Rounded.NotificationsActive,
                    title = tr("Server resource alerts", "هشدار منابع سرور"),
                    subtitle = tr("CPU / RAM / disk threshold alerts on SSH servers", "هشدار آستانه CPU، RAM و دیسک روی سرورهای SSH"),
                    onClick = { onOpen(ToolsPage.ALERTS) }
                )
            }

            HubSection(tr("Backup & sync", "پشتیبان‌گیری و همگام‌سازی"))
            HubCard {
                HubRow(
                    icon = Icons.Rounded.Backup,
                    title = tr("Server backup", "پشتیبان‌گیری از سرور"),
                    subtitle = tr("One-click ZIP backup and daily scheduled backups", "پشتیبان ZIP یک‌مرحله‌ای و پشتیبان زمان‌بندی‌شده روزانه"),
                    onClick = { onOpen(ToolsPage.BACKUP) }
                )
                HubDivider()
                HubRow(
                    icon = Icons.Rounded.Sync,
                    title = tr("Two-way sync", "همگام‌سازی دوطرفه"),
                    subtitle = tr("Keep a server folder and a phone folder in sync", "همگام نگه داشتن یک پوشه سرور با پوشه گوشی"),
                    onClick = { onOpen(ToolsPage.SYNC) }
                )
                HubDivider()
                HubRow(
                    icon = Icons.Rounded.CloudUpload,
                    title = tr("Auto-upload folder", "آپلود خودکار پوشه"),
                    subtitle = tr("New files in a phone folder are uploaded to the server automatically", "فایل‌های جدید یک پوشه گوشی خودکار روی سرور آپلود می‌شوند"),
                    onClick = { onOpen(ToolsPage.AUTO_UPLOAD) }
                )
                HubDivider()
                HubRow(
                    icon = Icons.Rounded.PlayArrow,
                    title = tr("Server to server transfer", "انتقال سرور به سرور"),
                    subtitle = tr("Copy a file directly from one server to another (FXP style)", "کپی مستقیم فایل از یک سرور به سرور دیگر"),
                    onClick = { onOpen(ToolsPage.FXP) }
                )
            }

            HubSection(tr("Network & domain", "شبکه و دامنه"))
            HubCard {
                HubRow(
                    icon = Icons.Rounded.Public,
                    title = tr("DNS, Ping, HTTP, WHOIS, IP & SSL", "DNS، Ping، HTTP، WHOIS، IP و SSL"),
                    subtitle = tr("Quick network diagnostics from your phone", "تشخیص سریع شبکه از روی گوشی"),
                    onClick = { onOpen(ToolsPage.NET_TOOLS) }
                )
                HubDivider()
                HubRow(
                    icon = Icons.Rounded.Language,
                    title = tr("Website status", "وضعیت وب‌سایت"),
                    subtitle = tr(
                        "Status, speed, redirects, SSL expiry and security headers",
                        "وضعیت، سرعت، ریدایرکت‌ها، انقضای SSL و هدرهای امنیتی"
                    ),
                    onClick = { onOpen(ToolsPage.SITE_REPORT) }
                )
                HubDivider()
                HubRow(
                    icon = Icons.Rounded.CloudQueue,
                    title = tr("Cloudflare", "کلادفلر"),
                    subtitle = tr("Zones, DNS records, cache purge and developer mode with an API token", "زون‌ها، رکوردهای DNS، پاک‌سازی کش و حالت توسعه با توکن API"),
                    onClick = { onOpen(ToolsPage.CLOUDFLARE) }
                )
            }

            HubSection(tr("File tools", "ابزارهای فایل"))
            HubCard {
                HubRow(
                    icon = Icons.Rounded.Search,
                    title = tr("Global search", "جستجوی سراسری"),
                    subtitle = tr("Search file names across all servers", "جستجوی نام فایل در همه سرورها"),
                    onClick = { onOpen(ToolsPage.GLOBAL_SEARCH) }
                )
                HubDivider()
                HubRow(
                    icon = Icons.Rounded.Difference,
                    title = tr("Compare texts", "مقایسه متن‌ها"),
                    subtitle = tr("Line-by-line diff of two files or texts", "مقایسه خط‌به‌خط دو فایل یا متن"),
                    onClick = { onOpen(ToolsPage.DIFF) }
                )
                HubDivider()
                HubRow(
                    icon = Icons.Rounded.EnhancedEncryption,
                    title = tr("Encrypt & decrypt files", "رمزگذاری و رمزگشایی فایل"),
                    subtitle = tr("AES-256-GCM encryption with a password, fully offline", "رمزگذاری AES-256-GCM با رمز، کاملاً آفلاین"),
                    onClick = { onOpen(ToolsPage.CRYPTO) }
                )
                HubDivider()
                HubRow(
                    icon = Icons.Rounded.QrCode2,
                    title = tr("QR code", "کد QR"),
                    subtitle = tr("Build a QR code for any link or text", "ساخت کد QR برای هر لینک یا متن"),
                    onClick = { onOpen(ToolsPage.QR) }
                )
            }

            HubSection(tr("Security", "امنیت"))
            HubCard {
                HubRow(
                    icon = Icons.Rounded.Password,
                    title = tr("Authenticator (TOTP)", "کد تأیید دوعاملی (TOTP)"),
                    subtitle = tr("Two-factor codes stored encrypted on the device", "کدهای دوعاملی به‌صورت رمزنگاری‌شده روی دستگاه"),
                    onClick = { onOpen(ToolsPage.TOTP) }
                )
                HubDivider()
                HubRow(
                    icon = Icons.Rounded.ManageAccounts,
                    title = tr("Profiles", "پروفایل‌ها"),
                    subtitle = tr("Group servers into work and personal profiles", "دسته‌بندی سرورها در پروفایل‌های کاری و شخصی"),
                    onClick = { onOpen(ToolsPage.PROFILES) }
                )
                HubDivider()
                HubRow(
                    icon = Icons.Rounded.Lock,
                    title = tr("Locked servers", "سرورهای قفل‌شده"),
                    subtitle = tr("Require your PIN or pattern before opening these servers", "نیاز به رمز یا الگو برای باز کردن این سرورها"),
                    onClick = { onOpen(ToolsPage.LOCKED_SERVERS) }
                )
                HubDivider()
                HubRow(
                    icon = Icons.Rounded.Shield,
                    title = tr("Encrypted backup", "پشتیبان رمزگذاری‌شده"),
                    subtitle = tr("Export all servers as a password-protected file and restore it", "خروجی رمزگذاری‌شده از همه سرورها و بازیابی آن"),
                    onClick = { onOpen(ToolsPage.ENCRYPTED_BACKUP) }
                )
            }

            HubSection(tr("Server operations", "عملیات سرور"))
            HubCard {
                HubRow(
                    icon = Icons.Rounded.Download,
                    title = tr("Downloads & hosting tools", "ابزارهای دانلود و هاستینگ"),
                    subtitle = tr(
                        "aria2, qBittorrent, Transmission, yt-dlp, Docker, one-click apps, SSL, traffic, disks, batch ops, snippets, rsync and rclone",
                        "aria2، qBittorrent، Transmission، yt-dlp، داکر، نصب یک‌کلیکی، SSL، ترافیک، دیسک، عملیات گروهی، دستورها، rsync و rclone"
                    ),
                    onClick = { onOpen(ToolsPage.SERVER_OPS) }
                )
            }

            HubSection(tr("Integrations", "یکپارچه‌سازی‌ها"))
            HubCard {
                HubRow(
                    icon = Icons.Rounded.Extension,
                    title = tr("Telegram, Bale, S3 & Nextcloud", "تلگرام، بله، S3 و Nextcloud"),
                    subtitle = tr("Telegram and Bale alert bots, S3/MinIO/B2/R2 storage and Nextcloud over WebDAV", "ربات هشدار تلگرام و بله، فضای S3/MinIO/B2/R2 و Nextcloud با WebDAV"),
                    onClick = { onOpen(ToolsPage.INTEGRATIONS) }
                )
            }
        }
    }
}

@Composable
private fun HubSection(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.titleSmall,
        fontWeight = FontWeight.SemiBold,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 4.dp, top = 6.dp)
    )
}

@Composable
private fun HubCard(content: @Composable () -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = androidx.compose.foundation.BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(vertical = 2.dp)) { content() }
    }
}

@Composable
private fun HubDivider() {
    Box(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f))
    )
}

@Composable
private fun HubRow(icon: ImageVector, title: String, subtitle: String, onClick: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        TintedIconBox(icon = icon, tint = Teal)
        Spacer(Modifier.height(0.dp))
        Column(modifier = Modifier.weight(1f).padding(start = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Icon(
            Icons.Rounded.ArrowBack,
            contentDescription = null,
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp)
        )
    }
}

@Composable
private fun VpsPickerPage(
    servers: List<ir.driveb.app.model.ServerConfig>,
    onBack: () -> Unit,
    onOpenVps: (Long) -> Unit
) {
    var selected by remember { mutableStateOf(servers.firstOrNull { it.protocol == ir.driveb.app.model.ProtocolType.SFTP }?.id ?: servers.firstOrNull()?.id ?: -1L) }
    ToolsPage(title = tr("Server panel (SSH)", "پنل سرور (SSH)"), onBack = onBack) {
        Text(
            tr("The server panel works over SSH using the credentials of an SFTP server. Select a server:", "پنل سرور از طریق SSH و با اطلاعات ورود سرورهای SFTP کار می‌کند. یک سرور انتخاب کنید:"),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        ToolGap(8)
        ServerChips(servers = servers, selectedId = selected, onSelect = { selected = it })
        ToolGap(12)
        ir.driveb.app.ui.components.GradientButton(
            text = tr("Open server panel", "باز کردن پنل سرور"),
            onClick = { if (selected > 0L) onOpenVps(selected) },
            enabled = selected > 0L,
            modifier = Modifier.fillMaxWidth()
        )
        ToolGap(8)
        Text(
            tr("Tip: the panel has terminal, live overview, processes, systemd services, logs, firewall/fail2ban, users & SSH keys, updates/health, cron, MySQL, disk analyzer and server-side grep.", "نکته: پنل شامل ترمینال، نمای زنده، پروسه‌ها، سرویس‌های systemd، لاگ‌ها، فایروال/fail2ban، کاربران و کلیدهای SSH، به‌روزرسانی‌ها/سلامت، کرون، MySQL، تحلیل دیسک و جستجو در محتوای فایل‌های سرور است."),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

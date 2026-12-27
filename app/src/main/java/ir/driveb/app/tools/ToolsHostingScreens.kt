package ir.driveb.app.tools

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Memory
import androidx.compose.material.icons.rounded.MonitorHeart
import androidx.compose.material.icons.rounded.Payments
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.driveb.app.App
import ir.driveb.app.data.CryptoManager
import ir.driveb.app.i18n.tr
import ir.driveb.app.i18n.trNumber
import ir.driveb.app.model.ServerConfig
import ir.driveb.app.ui.components.AppTextField
import ir.driveb.app.ui.components.EmptyState
import ir.driveb.app.ui.components.GradientButton
import ir.driveb.app.ui.components.SectionCard
import ir.driveb.app.ui.components.SectionTitle
import ir.driveb.app.ui.components.SoftButton
import ir.driveb.app.ui.components.SwitchRow
import ir.driveb.app.ui.theme.Teal
import ir.driveb.app.util.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

// ---------------------------------------------------------------------------
// cPanel / WHM
// ---------------------------------------------------------------------------

@Composable
fun CpanelScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val saved = remember { ToolSettings.cpanel(context) }
    val existingToken = remember { runCatching { ToolSettings.cpanelToken(context) }.getOrDefault("") }
    val existingWhmToken = remember { runCatching { ToolSettings.whmToken(context) }.getOrDefault("") }

    var host by remember { mutableStateOf(saved.host) }
    var port by remember { mutableStateOf(saved.port.toString()) }
    var user by remember { mutableStateOf(saved.username) }
    var token by remember { mutableStateOf("") }
    var whm by remember { mutableStateOf(saved.whm) }
    var whmPort by remember { mutableStateOf(saved.whmPort.toString()) }
    var whmUser by remember { mutableStateOf(saved.whmUser) }
    var whmToken by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    var status by remember { mutableStateOf<String?>(null) }
    var domains by remember { mutableStateOf<List<CpanelAccount>>(emptyList()) }
    var mailboxes by remember { mutableStateOf<List<CpanelMailbox>>(emptyList()) }
    var databases by remember { mutableStateOf<List<CpanelDatabase>>(emptyList()) }
    var accounts by remember { mutableStateOf<List<CpanelAccount>>(emptyList()) }

    fun currentConfig(): CpanelConfig = CpanelConfig(
        serverId = saved.serverId,
        host = host.trim(),
        port = port.toIntOrNull()?.takeIf { it in 1..65535 } ?: 2083,
        username = user.trim(),
        tokenEnc = if (token.isNotBlank()) CryptoManager.encrypt(token.trim()) else saved.tokenEnc,
        whm = whm,
        whmPort = whmPort.toIntOrNull()?.takeIf { it in 1..65535 } ?: 2087,
        whmUser = whmUser.trim().ifBlank { "root" },
        whmTokenEnc = if (whmToken.isNotBlank()) CryptoManager.encrypt(whmToken.trim()) else saved.whmTokenEnc
    )

    fun activeToken(cfg: CpanelConfig): String =
        token.trim().ifBlank { existingToken }.ifBlank { runCatching { ToolSettings.cpanelToken(context) }.getOrDefault("") }

    fun activeWhmToken(cfg: CpanelConfig): String =
        whmToken.trim().ifBlank { existingWhmToken }.ifBlank { runCatching { ToolSettings.whmToken(context) }.getOrDefault("") }

    fun saveConfig() {
        ToolSettings.saveCpanel(context, currentConfig())
        status = tr("Connection settings saved", "تنظیمات اتصال ذخیره شد")
    }

    fun test() {
        if (busy) return
        val cfg = currentConfig()
        if (cfg.host.isBlank() || cfg.username.isBlank() || activeToken(cfg).isBlank()) {
            status = tr("Host, username and API token are required", "آدرس، نام کاربری و توکن API لازم است")
            return
        }
        busy = true
        status = tr("Testing connection...", "در حال تست اتصال...")
        scope.launch {
            val res = CpanelClient.testConnection(cfg, activeToken(cfg))
            status = if (res.ok) {
                ToolSettings.saveCpanel(context, cfg)
                tr("Connected to cPanel: ${res.data?.user.orEmpty()}", "اتصال به cPanel برقرار شد: ${res.data?.user.orEmpty()}")
            } else {
                tr("Connection failed: ${res.error}", "اتصال ناموفق بود: ${res.error}")
            }
            busy = false
        }
    }

    fun loadAll() {
        if (busy) return
        val cfg = currentConfig()
        val tok = activeToken(cfg)
        if (cfg.host.isBlank() || cfg.username.isBlank() || tok.isBlank()) {
            status = tr("Host, username and API token are required", "آدرس، نام کاربری و توکن API لازم است")
            return
        }
        busy = true
        status = tr("Loading cPanel data...", "در حال دریافت اطلاعات cPanel...")
        scope.launch {
            val d = CpanelClient.listDomains(cfg, tok)
            val m = CpanelClient.listMailboxes(cfg, tok)
            val db = CpanelClient.listDatabases(cfg, tok)
            domains = d.data.orEmpty()
            mailboxes = m.data.orEmpty()
            databases = db.data.orEmpty()
            val firstError = listOf(d, m, db).firstOrNull { !it.ok }?.error
            status = when {
                firstError != null -> tr("Some data could not be loaded: $firstError", "بخشی از اطلاعات دریافت نشد: $firstError")
                else -> tr("Loaded ${domains.size} domains, ${mailboxes.size} mailboxes, ${databases.size} databases",
                    "دریافت شد: ${trNumber(domains.size)} دامنه، ${trNumber(mailboxes.size)} ایمیل، ${trNumber(databases.size)} دیتابیس")
            }
            busy = false
        }
    }

    fun loadWhm(query: String) {
        if (busy) return
        val cfg = currentConfig()
        val tok = activeWhmToken(cfg)
        if (cfg.host.isBlank() || tok.isBlank()) {
            status = tr("Host and WHM API token are required", "آدرس و توکن API وایت‌لیست WHM لازم است")
            return
        }
        busy = true
        status = tr("Loading WHM accounts...", "در حال دریافت حساب‌های WHM...")
        scope.launch {
            val res = CpanelClient.whmListAccounts(cfg, tok, query)
            accounts = res.data.orEmpty()
            status = if (res.ok) tr("${accounts.size} hosting accounts", "${trNumber(accounts.size)} حساب هاستینگ")
            else tr("WHM request failed: ${res.error}", "درخواست WHM ناموفق بود: ${res.error}")
            busy = false
        }
    }

    fun whmSet(account: CpanelAccount, suspendIt: Boolean) {
        if (busy) return
        val cfg = currentConfig()
        val tok = activeWhmToken(cfg)
        busy = true
        scope.launch {
            val res = CpanelClient.whmSuspend(cfg, tok, account.user, suspendIt)
            status = if (res.ok) {
                tr(if (suspendIt) "Account suspended: ${account.user}" else "Account unsuspended: ${account.user}",
                    if (suspendIt) "حساب معلق شد: ${account.user}" else "تعلیق حساب برداشته شد: ${account.user}")
            } else tr("Operation failed: ${res.error}", "عملیات ناموفق بود: ${res.error}")
            if (res.ok) accounts = accounts.map { if (it.user == account.user) it.copy(suspended = suspendIt) else it }
            busy = false
        }
    }

    ToolsPage(
        title = tr("cPanel & WHM", "cPanel و WHM"),
        onBack = onBack,
        subtitle = tr("Manage hosting accounts, domains, mailboxes and databases with an API token",
            "مدیریت حساب‌های هاستینگ، دامنه‌ها، ایمیل‌ها و دیتابیس‌ها با توکن API")
    ) {
        SectionCard {
            SectionTitle(tr("cPanel connection", "اتصال cPanel"))
            ToolGap(8)
            AppTextField(host, { host = it.trim().take(120) }, tr("Host (e.g. example.com)", "آدرس سرور (مثلاً example.com)"))
            ToolGap(8)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(user, { user = it.trim().take(64) }, tr("cPanel username", "نام کاربری cPanel"), modifier = Modifier.weight(1f))
                AppTextField(port, { port = it.filter { c -> c.isDigit() }.take(5) }, tr("Port", "پورت"), modifier = Modifier.width(90.dp), keyboardType = KeyboardType.Number)
            }
            ToolGap(8)
            AppTextField(token, { token = it.trim().take(200) }, tr("API token (leave empty to keep saved)", "توکن API (خالی بگذارید تا ذخیره‌شده بماند)"), isPassword = true)
            ToolGap(6)
            Text(
                tr("Create an API token in cPanel → Security → Manage API Tokens. The token is stored encrypted on this device.",
                    "توکن API را در cPanel ← امنیت ← Manage API Tokens بسازید. توکن به‌صورت رمزنگاری‌شده روی دستگاه ذخیره می‌شود."),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            ToolGap(10)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GradientButton(
                    text = tr("Test", "تست اتصال"),
                    onClick = { test() },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    height = 44
                )
                SoftButton(
                    text = tr("Save", "ذخیره"),
                    onClick = { saveConfig() },
                    enabled = !busy,
                    modifier = Modifier.weight(1f),
                    height = 44
                )
            }
            ToolGap(8)
            SoftButton(
                text = tr("Load domains, mailboxes & databases", "دریافت دامنه‌ها، ایمیل‌ها و دیتابیس‌ها"),
                onClick = { loadAll() },
                enabled = !busy,
                icon = Icons.Rounded.Refresh,
                modifier = Modifier.fillMaxWidth(),
                height = 42
            )
        }

        busyOrStatus(busy, status)

        if (domains.isNotEmpty()) {
            ToolGap(12)
            SectionTitle(tr("Domains (${domains.size})", "دامنه‌ها (${trNumber(domains.size)})"))
            ToolGap(6)
            domains.forEach { d ->
                SectionCard(modifier = Modifier.padding(bottom = 6.dp), padding = 12) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Dns, contentDescription = null, tint = Teal)
                        Spacer(Modifier.width(10.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text(d.domain, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(d.plan, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }

        if (mailboxes.isNotEmpty()) {
            ToolGap(10)
            SectionTitle(tr("Email accounts (${mailboxes.size})", "حساب‌های ایمیل (${trNumber(mailboxes.size)})"))
            ToolGap(6)
            mailboxes.forEach { m ->
                SectionCard(modifier = Modifier.padding(bottom = 6.dp), padding = 12) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(m.email, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                if (m.quotaMb > 0) tr("${trNumber(m.usedMb)} of ${trNumber(m.quotaMb)} MB", "${trNumber(m.usedMb)} از ${trNumber(m.quotaMb)} مگابایت")
                                else tr("${trNumber(m.usedMb)} MB used", "${trNumber(m.usedMb)} مگابایت استفاده"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (m.suspended) {
                            Text(tr("Suspended", "معلق"), style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
                        }
                    }
                }
            }
        }

        if (databases.isNotEmpty()) {
            ToolGap(10)
            SectionTitle(tr("Databases (${databases.size})", "دیتابیس‌ها (${trNumber(databases.size)})"))
            ToolGap(6)
            databases.forEach { db ->
                SectionCard(modifier = Modifier.padding(bottom = 6.dp), padding = 12) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Storage, contentDescription = null, tint = Teal, modifier = Modifier.size(20.dp))
                        Spacer(Modifier.width(10.dp))
                        Text(db.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                        Text("${trNumber(db.sizeMb)} MB", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
        }

        ToolGap(14)
        SectionCard {
            SectionTitle(tr("WHM (hosting accounts)", "WHM (حساب‌های هاستینگ)"))
            ToolGap(6)
            SwitchRow(
                title = tr("Enable WHM", "فعال‌سازی WHM"),
                checked = whm,
                onCheckedChange = { whm = it }
            )
            if (whm) {
                ToolGap(8)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    AppTextField(whmUser, { whmUser = it.trim().take(64) }, tr("WHM username", "نام کاربری WHM"), modifier = Modifier.weight(1f))
                    AppTextField(whmPort, { whmPort = it.filter { c -> c.isDigit() }.take(5) }, tr("Port", "پورت"), modifier = Modifier.width(90.dp), keyboardType = KeyboardType.Number)
                }
                ToolGap(8)
                AppTextField(whmToken, { whmToken = it.trim().take(200) }, tr("WHM API token (leave empty to keep saved)", "توکن API وایت‌لیست WHM (برای حفظ توکن ذخیره‌شده خالی بگذارید)"), isPassword = true)
                ToolGap(8)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    GradientButton(
                        text = tr("Search accounts", "جستجوی حساب‌ها"),
                        onClick = { loadWhm("") },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                        height = 42
                    )
                    SoftButton(
                        text = tr("Link server", "اتصال سرور"),
                        onClick = { saveConfig() },
                        enabled = !busy,
                        modifier = Modifier.weight(1f),
                        height = 42
                    )
                }
            }
        }

        if (accounts.isNotEmpty()) {
            ToolGap(10)
            accounts.forEach { acc ->
                SectionCard(modifier = Modifier.padding(bottom = 8.dp), padding = 12) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(acc.domain, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text(
                                listOf(acc.user, acc.plan, acc.ip).filter { it.isNotBlank() }.joinToString(" • "),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            if (acc.diskLimitMb > 0) {
                                Text(
                                    tr("Disk ${trNumber(acc.diskUsedMb)} / ${trNumber(acc.diskLimitMb)} MB", "دیسک ${trNumber(acc.diskUsedMb)} از ${trNumber(acc.diskLimitMb)} مگابایت"),
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                        Surface(
                            onClick = { whmSet(acc, !acc.suspended) },
                            enabled = !busy && acc.user.isNotBlank(),
                            shape = RoundedCornerShape(12.dp),
                            color = if (acc.suspended) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.errorContainer
                        ) {
                            Text(
                                if (acc.suspended) tr("Unsuspend", "رفع تعلیق") else tr("Suspend", "تعلیق"),
                                modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (acc.suspended) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onErrorContainer
                            )
                        }
                    }
                }
            }
        }
        ToolGap(20)
    }
}

@Composable
private fun busyOrStatus(busy: Boolean, status: String?) {
    if (busy || status != null) {
        ToolGap(10)
        SectionCard(padding = 12) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                if (busy) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(10.dp))
                }
                Text(
                    status ?: tr("Working...", "در حال انجام..."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

// ---------------------------------------------------------------------------
// Customers & subscriptions
// ---------------------------------------------------------------------------

@Composable
fun CustomersScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var list by remember { mutableStateOf(ToolSettings.customers(context)) }
    var name by remember { mutableStateOf("") }
    var contact by remember { mutableStateOf("") }
    var service by remember { mutableStateOf("") }
    var amount by remember { mutableStateOf("") }
    var days by remember { mutableStateOf("30") }
    var note by remember { mutableStateOf("") }
    var serverId by remember { mutableStateOf(servers.firstOrNull()?.id ?: 0L) }
    var message by remember { mutableStateOf<String?>(null) }
    var filter by remember { mutableStateOf("all") }

    val now = System.currentTimeMillis()
    fun reload() { list = ToolSettings.customers(context) }

    fun add() {
        if (name.isBlank()) {
            message = tr("Customer name is required", "نام مشتری لازم است")
            return
        }
        val dayCount = days.toIntOrNull()?.coerceIn(1, 3650) ?: 30
        val expire = now + dayCount * 86_400_000L
        val entry = Customer(
            id = java.util.UUID.randomUUID().toString(),
            name = name.trim(),
            contact = contact.trim(),
            service = service.trim(),
            serverId = serverId,
            amount = amount.toLongOrNull()?.coerceAtLeast(0L) ?: 0L,
            startAt = now,
            expireAt = expire,
            note = note.trim(),
            createdAt = now
        )
        ToolSettings.saveCustomers(context, list + entry)
        reload()
        name = ""; contact = ""; service = ""; amount = ""; note = ""
        message = tr("Customer saved", "مشتری ذخیره شد")
    }

    val shown = when (filter) {
        "expired" -> list.filter { it.expireAt in 1..now }
        "soon" -> list.filter { it.expireAt > now && it.expireAt - now <= 7 * 86_400_000L }
        "active" -> list.filter { it.expireAt == 0L || it.expireAt > now }
        else -> list
    }

    fun exportCsv() {
        if (list.isEmpty()) {
            message = tr("No customers to export", "مشتری برای خروجی وجود ندارد")
            return
        }
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = ToolSettings.exportDir(context)
                    val file = File(dir, "driveb-customers-${System.currentTimeMillis()}.csv")
                    val df = SimpleDateFormat("yyyy-MM-dd", Locale.US)
                    val sb = StringBuilder("name,contact,service,server,amount,start,expire,paid,note\n")
                    for (c in list) {
                        val serverName = servers.firstOrNull { it.id == c.serverId }?.name.orEmpty()
                        fun cell(v: String) = "\"" + v.replace("\"", "\"\"") + "\""
                        sb.append(listOf(
                            cell(c.name), cell(c.contact), cell(c.service), cell(serverName),
                            c.amount.toString(),
                            if (c.startAt > 0) df.format(Date(c.startAt)) else "",
                            if (c.expireAt > 0) df.format(Date(c.expireAt)) else "",
                            if (c.paid) "yes" else "no",
                            cell(c.note)
                        ).joinToString(",")).append('\n')
                    }
                    file.writeText(sb.toString())
                    file
                }
            }
            result.onSuccess { file ->
                message = tr("CSV saved: ${file.name}", "فایل CSV ذخیره شد: ${file.name}")
                shareFileFromTools(context, file, "text/csv")
            }.onFailure {
                message = tr("Export failed: ${it.message}", "خروجی‌گیری ناموفق بود: ${it.message}")
            }
        }
    }

    ToolsPage(
        title = tr("Customers & subscriptions", "مشتریان و اشتراک‌ها"),
        onBack = onBack,
        subtitle = tr("Keep track of customers, plans, expiry dates and payments on this device",
            "پیگیری مشتریان، پلن‌ها، تاریخ انقضا و پرداخت‌ها روی همین دستگاه")
    ) {
        SectionCard {
            SectionTitle(tr("Add customer", "افزودن مشتری"))
            ToolGap(8)
            AppTextField(name, { name = it.take(80) }, tr("Name", "نام"))
            ToolGap(8)
            AppTextField(contact, { contact = it.take(120) }, tr("Contact (phone or email, optional)", "راه ارتباطی (تلفن یا ایمیل، اختیاری)"))
            ToolGap(8)
            AppTextField(service, { service = it.take(80) }, tr("Service / plan (e.g. 100 GB VPS)", "سرویس / پلن (مثلاً VPS 100 گیگ)"))
            ToolGap(8)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                AppTextField(amount, { amount = it.filter { c -> c.isDigit() }.take(12) }, tr("Amount", "مبلغ"), modifier = Modifier.weight(1f), keyboardType = KeyboardType.Number)
                AppTextField(days, { days = it.filter { c -> c.isDigit() }.take(4) }, tr("Days", "مدت (روز)"), modifier = Modifier.width(110.dp), keyboardType = KeyboardType.Number)
            }
            ToolGap(8)
            AppTextField(note, { note = it.take(200) }, tr("Note (optional)", "یادداشت (اختیاری)"))
            if (servers.isNotEmpty()) {
                ToolGap(8)
                Text(tr("Server", "سرور"), style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                ToolGap(4)
                ServerChips(servers = servers, selectedId = serverId, onSelect = { serverId = it })
            }
            ToolGap(10)
            GradientButton(
                text = tr("Save customer", "ذخیره مشتری"),
                onClick = { add() },
                enabled = name.isNotBlank(),
                icon = Icons.Rounded.Add,
                modifier = Modifier.fillMaxWidth(),
                height = 44
            )
            message?.let {
                ToolGap(8)
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        ToolGap(12)
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            listOf(
                "all" to tr("All", "همه"),
                "active" to tr("Active", "فعال"),
                "soon" to tr("Expiring soon", "نزدیک انقضا"),
                "expired" to tr("Expired", "منقضی")
            ).forEach { (key, label) ->
                val selected = filter == key
                Surface(
                    onClick = { filter = key },
                    shape = RoundedCornerShape(50),
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.6f),
                    contentColor = if (selected) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant
                ) {
                    Text(label, modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp), style = MaterialTheme.typography.labelMedium)
                }
            }
        }

        ToolGap(10)
        Row(verticalAlignment = Alignment.CenterVertically) {
            SectionTitle(tr("${shown.size} customers", "${trNumber(shown.size)} مشتری"), modifier = Modifier.weight(1f))
            SoftButton(tr("CSV", "خروجی CSV"), onClick = { exportCsv() }, icon = Icons.Rounded.Download, height = 36, enabled = list.isNotEmpty())
        }
        if (shown.isEmpty()) {
            EmptyState(
                title = tr("No customers", "مشتری وجود ندارد"),
                subtitle = tr("Add your first customer above", "اولین مشتری را در بالا اضافه کنید"),
                icon = Icons.Rounded.Payments
            )
        }
        shown.forEach { c ->
            val expired = c.expireAt in 1..now
            val soon = !expired && c.expireAt > now && c.expireAt - now <= 7 * 86_400_000L
            SectionCard(modifier = Modifier.padding(bottom = 8.dp), padding = 12) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(c.name, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        val serverName = servers.firstOrNull { it.id == c.serverId }?.name.orEmpty()
                        val sub = listOf(c.service, serverName, c.contact).filter { it.isNotBlank() }.joinToString(" • ")
                        if (sub.isNotBlank()) {
                            Text(sub, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        }
                        Text(
                            if (c.expireAt > 0) {
                                val date = SimpleDateFormat("yyyy/MM/dd", Locale.US).format(Date(c.expireAt))
                                if (expired) tr("Expired $date", "منقضی شده $date")
                                else tr("Expires $date", "انقضا $date")
                            } else tr("No expiry", "بدون انقضا"),
                            style = MaterialTheme.typography.bodySmall,
                            color = if (expired) MaterialTheme.colorScheme.error else if (soon) Teal else MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        if (c.amount > 0) {
                            Text(
                                tr("Amount: ${trNumber(c.amount)}", "مبلغ: ${trNumber(c.amount)}"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    Column(horizontalAlignment = Alignment.End) {
                        Surface(
                            onClick = {
                                val next = list.map { if (it.id == c.id) it.copy(paid = !it.paid) else it }
                                ToolSettings.saveCustomers(context, next)
                                reload()
                            },
                            shape = RoundedCornerShape(10.dp),
                            color = if (c.paid) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.7f)
                        ) {
                            Text(
                                if (c.paid) tr("Paid", "پرداخت شد") else tr("Unpaid", "پرداخت نشده"),
                                modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                color = if (c.paid) MaterialTheme.colorScheme.onPrimaryContainer else MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Spacer(Modifier.height(6.dp))
                        SoftButton(
                            text = tr("Delete", "حذف"),
                            onClick = {
                                ToolSettings.saveCustomers(context, list.filterNot { it.id == c.id })
                                reload()
                            },
                            icon = Icons.Rounded.Delete,
                            height = 34
                        )
                    }
                }
            }
        }
        ToolGap(20)
    }
}

// ---------------------------------------------------------------------------
// Multi-server health dashboard
// ---------------------------------------------------------------------------

@Composable
fun HealthDashboardScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val sshServers = remember(servers) { servers.filter { it.protocol == ir.driveb.app.model.ProtocolType.SFTP } }
    var snapshots by remember { mutableStateOf<Map<Long, ServerStatsSnapshot>>(emptyMap()) }
    var busy by remember { mutableStateOf(false) }
    var checkedAt by remember { mutableStateOf(0L) }

    fun loadCached() {
        snapshots = sshServers.mapNotNull { s -> ToolSettings.statsFor(context, s.id)?.let { s.id to it } }.toMap()
    }

    fun checkAll() {
        if (busy) return
        busy = true
        scope.launch {
            val result = coroutineScope {
                sshServers.map { server ->
                    async(Dispatchers.IO) { server.id to ServerStats.refresh(context, server) }
                }.awaitAll()
            }
            snapshots = result.toMap()
            checkedAt = System.currentTimeMillis()
            busy = false
        }
    }

    androidx.compose.runtime.LaunchedEffect(Unit) {
        loadCached()
        if (snapshots.isEmpty()) checkAll()
    }

    ToolsPage(
        title = tr("Server health", "سلامت سرورها"),
        onBack = onBack,
        subtitle = tr("CPU, memory and disk of all SSH servers at a glance", "CPU، رم و دیسک همه سرورهای SSH در یک نگاه")
    ) {
        if (sshServers.isEmpty()) {
            EmptyState(
                title = tr("No SSH servers", "سرور SSH وجود ندارد"),
                subtitle = tr("Add an SFTP server to monitor its resources", "برای پایش منابع، یک سرور SFTP اضافه کنید"),
                icon = Icons.Rounded.MonitorHeart
            )
            return@ToolsPage
        }
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GradientButton(
                text = if (busy) tr("Checking...", "در حال بررسی...") else tr("Check all servers", "بررسی همه سرورها"),
                onClick = { checkAll() },
                enabled = !busy,
                icon = Icons.Rounded.Refresh,
                modifier = Modifier.weight(1f),
                height = 44
            )
        }
        if (checkedAt > 0L) {
            ToolGap(6)
            Text(
                tr("Last check: ${Format.date(checkedAt)}", "آخرین بررسی: ${Format.date(checkedAt)}"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        ToolGap(10)
        sshServers.sortedByDescending { s ->
            val snap = snapshots[s.id]
            if (snap == null || snap.error.isNotBlank()) 1f else maxOf(snap.cpuPercent.toFloat(), snap.memPercent, snap.diskPercent)
        }.forEach { server ->
            val snap = snapshots[server.id]
            SectionCard(modifier = Modifier.padding(bottom = 10.dp), padding = 14) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Rounded.Dns, contentDescription = null, tint = Teal)
                    Spacer(Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(server.name.ifBlank { server.host }, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(
                            listOf(snap?.hostname.orEmpty(), snap?.osName.orEmpty()).filter { it.isNotBlank() }.joinToString(" • ").ifBlank { server.host },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    if (snap == null) {
                        if (busy) CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                    } else if (snap.error.isNotBlank()) {
                        Icon(Icons.Rounded.ErrorOutline, contentDescription = tr("Offline", "آفلاین"), tint = MaterialTheme.colorScheme.error)
                    }
                }
                if (snap == null) {
                    ToolGap(6)
                    Text(tr("No data yet", "هنوز داده‌ای نیست"), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                } else if (snap.error.isNotBlank() && snap.cpuPercent == 0.0 && snap.memTotalKb == 0L) {
                    ToolGap(6)
                    Text(
                        tr("Could not reach the server: ${snap.error}", "سرور در دسترس نیست: ${snap.error}"),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                } else {
                    ToolGap(8)
                    HealthBar(tr("CPU", "CPU"), snap.cpuPercent.toFloat() / 100f, "${snap.cpuPercent.toInt()}%")
                    HealthBar(tr("RAM", "رم"), snap.memPercent, "${(snap.memPercent * 100).toInt()}%")
                    HealthBar(tr("Disk", "دیسک"), snap.diskPercent, "${(snap.diskPercent * 100).toInt()}%")
                    ToolGap(4)
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Rounded.Memory, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(14.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(
                            listOf(
                                tr("Load ${String.format(Locale.US, "%.2f", snap.load1)}", "بار ${String.format(Locale.US, "%.2f", snap.load1)}"),
                                tr("Uptime ${FormatUptime(snap.uptimeSeconds)}", "روشن ${FormatUptime(snap.uptimeSeconds)}"),
                                Format.date(snap.updatedAt)
                            ).joinToString(" • "),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
        }
        ToolGap(20)
    }
}

@Composable
private fun HealthBar(label: String, fraction: Float, value: String) {
    val f = fraction.coerceIn(0f, 1f)
    val color = when {
        f >= 0.9f -> MaterialTheme.colorScheme.error
        f >= 0.7f -> Teal
        else -> MaterialTheme.colorScheme.primary
    }
    Column(modifier = Modifier.padding(vertical = 3.dp)) {
        Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodySmall, fontWeight = FontWeight.SemiBold)
        }
        Spacer(Modifier.height(3.dp))
        androidx.compose.material3.LinearProgressIndicator(
            progress = { f },
            modifier = Modifier.fillMaxWidth().height(6.dp),
            color = color,
            trackColor = MaterialTheme.colorScheme.surfaceVariant
        )
    }
}

private fun FormatUptime(seconds: Long): String {
    if (seconds <= 0) return "—"
    val d = seconds / 86400
    val h = (seconds % 86400) / 3600
    val m = (seconds % 3600) / 60
    return when {
        d > 0 -> tr("${d}d ${h}h", "${trNumber(d)} روز ${trNumber(h)} ساعت")
        h > 0 -> tr("${h}h ${m}m", "${trNumber(h)} ساعت ${trNumber(m)} دقیقه")
        else -> tr("${m}m", "${trNumber(m)} دقیقه")
    }
}

// ---------------------------------------------------------------------------
// Expiry reminders worker (called from ToolsWorkers)
// ---------------------------------------------------------------------------

/** Notifies when a customer subscription expires in a few days or has just expired. */
object CustomerReminders {
    private const val PREFS = "driveb_tools_runtime"
    private const val KEY_LAST = "customer_reminder_day"

    fun runIfDue(context: android.content.Context) {
        val prefs = context.getSharedPreferences(PREFS, android.content.Context.MODE_PRIVATE)
        val cal = Calendar.getInstance()
        val day = cal.get(Calendar.YEAR) * 10000 + cal.get(Calendar.MONTH) * 100 + cal.get(Calendar.DAY_OF_MONTH)
        if (prefs.getLong(KEY_LAST, 0L) == day.toLong()) return
        val customers = runCatching { ToolSettings.customers(context) }.getOrDefault(emptyList())
        if (customers.isEmpty()) return
        val now = System.currentTimeMillis()
        val threeDays = 3 * 86_400_000L
        for (c in customers) {
            if (c.expireAt <= 0L) continue
            val left = c.expireAt - now
            when {
                left in 0..threeDays -> Notifications.show(
                    context,
                    ("customer|${c.id}").hashCode() and 0x7fffffff,
                    tr("Subscription expiring", "اشتراک نزدیک انقضا"),
                    tr("${c.name} expires in ${(left / 86_400_000L) + 1} day(s)", "اشتراک ${c.name} تا ${trNumber((left / 86_400_000L) + 1)} روز دیگر تمام می‌شود")
                )
                left < 0 && left > -3 * 86_400_000L && !c.paid -> Notifications.show(
                    context,
                    ("customer|${c.id}").hashCode() and 0x7fffffff,
                    tr("Subscription expired", "اشتراک منقضی شد"),
                    tr("${c.name} has expired", "اشتراک ${c.name} منقضی شده است")
                )
            }
        }
        prefs.edit().putLong(KEY_LAST, day.toLong()).apply()
    }
}

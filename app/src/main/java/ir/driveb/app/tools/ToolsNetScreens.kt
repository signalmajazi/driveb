package ir.driveb.app.tools

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Cancel
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import ir.driveb.app.i18n.tr
import ir.driveb.app.i18n.trNumber
import ir.driveb.app.model.ServerConfig
import ir.driveb.app.ui.components.AppTextField
import ir.driveb.app.ui.components.GradientButton
import ir.driveb.app.ui.components.SectionCard
import ir.driveb.app.ui.components.SoftButton
import ir.driveb.app.ui.components.SwitchRow
import ir.driveb.app.util.Format
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun NetToolsScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var target by remember { mutableStateOf("") }
    var output by remember { mutableStateOf("") }
    var outputTitle by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf("") }

    fun run(label: String, en: String, fa: String, block: suspend (String) -> String) {
        val value = target.trim()
        if (value.isEmpty() || busy.isNotBlank()) return
        busy = label
        outputTitle = tr(en, fa)
        output = ""
        scope.launch {
            val result = runCatching { block(value) }.getOrElse { it.message ?: tr("Failed", "ناموفق") }
            output = result
            busy = ""
        }
    }

    ToolsPage(
        title = tr("Network tools", "ابزارهای شبکه"),
        onBack = onBack,
        subtitle = tr("Enter a domain, host or IP and pick a tool", "یک دامنه، هاست یا IP وارد کنید و یک ابزار را انتخاب کنید")
    ) {
        SectionCard {
            AppTextField(
                value = target,
                onValueChange = { target = it },
                label = tr("Domain / host / IP", "دامنه / هاست / IP")
            )
            ToolGap(10)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftButton(
                    text = "DNS",
                    onClick = { run("DNS", "DNS records", "رکوردهای DNS") { NetTools.dnsLookup(it) } },
                    enabled = target.isNotBlank() && busy.isBlank(),
                    modifier = Modifier.weight(1f),
                    height = 44
                )
                SoftButton(
                    text = "Ping",
                    onClick = { run("Ping", "Ping", "Ping") { NetTools.ping(it) } },
                    enabled = target.isNotBlank() && busy.isBlank(),
                    modifier = Modifier.weight(1f),
                    height = 44
                )
                SoftButton(
                    text = "HTTP",
                    onClick = {
                        run("HTTP", "HTTP probe", "بررسی HTTP") {
                            val r = NetTools.httpProbe(it)
                            if (r.error != null) "Error: ${r.error}"
                            else buildString {
                                appendLine("Status: ${r.status}")
                                appendLine("Final URL: ${r.finalUrl}")
                                appendLine("Latency: ${r.latencyMs} ms")
                                appendLine()
                                append(r.headers)
                            }
                        }
                    },
                    enabled = target.isNotBlank() && busy.isBlank(),
                    modifier = Modifier.weight(1f),
                    height = 44
                )
            }
            ToolGap(8)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                SoftButton(
                    text = "WHOIS",
                    onClick = { run("WHOIS", "WHOIS", "WHOIS") { NetTools.whois(it) } },
                    enabled = target.isNotBlank() && busy.isBlank(),
                    modifier = Modifier.weight(1f),
                    height = 44
                )
                SoftButton(
                    text = tr("IP info", "اطلاعات IP"),
                    onClick = { run("IP", "IP information", "اطلاعات IP") { NetTools.ipInfo(it) } },
                    enabled = target.isNotBlank() && busy.isBlank(),
                    modifier = Modifier.weight(1f),
                    height = 44
                )
                SoftButton(
                    text = "SSL",
                    onClick = {
                        run("SSL", "SSL certificate", "گواهی SSL") {
                            val host = it.removePrefix("https://").removePrefix("http://").substringBefore('/').substringBefore(':')
                            val cert = NetTools.certificate(host)
                            if (cert == null) tr("Could not read the certificate", "خواندن گواهی ممکن نشد")
                            else buildString {
                                appendLine("Subject: ${cert.subject}")
                                appendLine("Issuer: ${cert.issuer}")
                                appendLine("Expires: ${NetTools.formatCertDate(cert.expiresAt)}")
                                appendLine("Days left: ${cert.daysLeft}")
                            }
                        }
                    },
                    enabled = target.isNotBlank() && busy.isBlank(),
                    modifier = Modifier.weight(1f),
                    height = 44
                )
            }
        }

        ToolGap(12)
        if (busy.isNotBlank()) {
            Text(tr("Running $busy...", "در حال اجرای $busy..."), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (output.isNotBlank() || outputTitle.isNotBlank()) {
            SectionCard {
                Row(modifier = Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                    Text(outputTitle, style = MaterialTheme.typography.titleSmall)
                    Text(
                        tr("Copy", "کپی"),
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.clickable {
                            copyFromTools(
                                context,
                                output,
                                tr("Copied", "کپی شد")
                            )
                        }
                    )
                }
                if (output.isNotBlank()) OutputBlock(output)
            }
        }
    }
}

@Composable
fun CloudflareScreen(onBack: () -> Unit) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    var token by remember { mutableStateOf(ToolSettings.cloudflareToken(context)) }
    var message by remember { mutableStateOf<String?>(null) }
    var zones by remember { mutableStateOf<List<CfZone>>(emptyList()) }
    var selectedZone by remember { mutableStateOf<CfZone?>(null) }
    var records by remember { mutableStateOf<List<CfDnsRecord>>(emptyList()) }
    var devMode by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    fun withToken(label: String, block: suspend (String) -> Unit) {
        val clean = token.trim()
        if (clean.isBlank() || busy) return
        busy = true
        message = label
        val failedText = tr("Request failed", "درخواست ناموفق بود")
        scope.launch {
            val error = runCatching {
                withContext(Dispatchers.IO) { block(clean) }
            }.exceptionOrNull()
            message = error?.let { it.message ?: failedText }
            busy = false
        }
    }

    ToolsPage(
        title = tr("Cloudflare", "کلادفلر"),
        onBack = onBack,
        subtitle = tr("Manage DNS records, purge cache and toggle developer mode with an API token", "مدیریت رکوردهای DNS، پاک‌سازی کش و حالت توسعه با توکن API")
    ) {
        SectionCard {
            AppTextField(
                value = token,
                onValueChange = { token = it },
                label = tr("API token", "توکن API"),
                isPassword = true
            )
            ToolGap(10)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                GradientButton(
                    text = tr("Save token", "ذخیره توکن"),
                    onClick = {
                        ToolSettings.setCloudflareToken(context, token)
                        message = tr("Token saved encrypted on the device", "توکن به‌صورت رمزنگاری‌شده روی دستگاه ذخیره شد")
                    },
                    enabled = token.isNotBlank(),
                    modifier = Modifier.weight(1f),
                    height = 46
                )
                SoftButton(
                    text = tr("Verify", "بررسی"),
                    onClick = {
                        withToken("") { clean ->
                            val status = CloudflareClient.verifyToken(clean)
                            message = tr("Token status: $status", "وضعیت توکن: $status")
                        }
                    },
                    enabled = token.isNotBlank() && !busy,
                    modifier = Modifier.weight(1f),
                    height = 46
                )
            }
            ToolGap(10)
            SoftButton(
                text = tr("Load zones", "بارگذاری زون‌ها"),
                onClick = {
                    withToken("") { clean ->
                        val list = CloudflareClient.listZones(clean)
                        zones = list
                        message = tr("${list.size} zones", "${list.size} زون")
                    }
                },
                enabled = token.isNotBlank() && !busy,
                modifier = Modifier.fillMaxWidth()
            )
            message?.let {
                ToolGap(8)
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }

        if (zones.isNotEmpty()) {
            ToolGap(12)
            SectionCard {
                Text(tr("Zones", "زون‌ها"), style = MaterialTheme.typography.titleSmall)
                ToolGap(6)
                zones.forEach { z ->
                    val selected = selectedZone?.id == z.id
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable {
                                selectedZone = z
                                records = emptyList()
                            }
                            .padding(vertical = 6.dp)
                    ) {
                        Text(
                            (if (selected) "● " else "○ ") + z.name,
                            style = MaterialTheme.typography.bodyMedium,
                            color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "  ${z.status}",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        val zone = selectedZone
        if (zone != null) {
            ToolGap(12)
            SectionCard {
                Text(zone.name, style = MaterialTheme.typography.titleSmall)
                ToolGap(8)
                SwitchRow(
                    title = tr("Developer mode", "حالت توسعه"),
                    checked = devMode,
                    onCheckedChange = { on ->
                        devMode = on
                        withToken("") { clean ->
                            message = CloudflareClient.setDevMode(clean, zone.id, on)
                        }
                    }
                )
                ToolGap(8)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    SoftButton(
                        text = tr("Load DNS records", "بارگذاری رکوردهای DNS"),
                        onClick = {
                            withToken("") { clean ->
                                val list = CloudflareClient.listDns(clean, zone.id)
                                records = list
                                message = tr("${list.size} records", "${list.size} رکورد")
                            }
                        },
                        enabled = token.isNotBlank() && !busy,
                        modifier = Modifier.weight(1f),
                        height = 44
                    )
                    SoftButton(
                        text = tr("Purge cache", "پاک‌سازی کش"),
                        onClick = {
                            withToken("") { clean ->
                                message = CloudflareClient.purgeCache(clean, zone.id)
                            }
                        },
                        enabled = token.isNotBlank() && !busy,
                        modifier = Modifier.weight(1f),
                        height = 44
                    )
                }
                if (records.isNotEmpty()) {
                    ToolGap(8)
                    records.forEach { r ->
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            Text(
                                "${r.type}  ${r.name}" + if (r.proxied) "  ☁" else "",
                                style = MaterialTheme.typography.bodySmall,
                                fontWeight = FontWeight.SemiBold
                            )
                            Text(r.content, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }
        }
    }
}

@Composable
fun SiteReportScreen(servers: List<ServerConfig>, onBack: () -> Unit) {
    val scope = rememberCoroutineScope()
    var url by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<SiteReport?>(null) }
    var busy by remember { mutableStateOf(false) }

    fun check() {
        val target = url.trim()
        if (target.isEmpty() || busy) return
        busy = true
        report = null
        scope.launch {
            val result = runCatching { NetTools.siteReport(target) }
                .getOrElse { SiteReport(error = it.message ?: tr("Failed", "ناموفق")) }
            report = result
            busy = false
        }
    }

    ToolsPage(
        title = tr("Website status", "وضعیت وب‌سایت"),
        onBack = onBack,
        subtitle = tr(
            "HTTP status, speed, SSL, redirects and security headers in one check",
            "کد وضعیت، سرعت، SSL، ریدایرکت‌ها و هدرهای امنیتی در یک بررسی"
        )
    ) {
        val siteServers = servers.filter { it.publicBaseUrl.isNotBlank() || it.host.isNotBlank() }
        if (siteServers.isNotEmpty()) {
            SectionCard {
                Text(
                    tr("Check a site from your servers", "بررسی سایت یکی از سرورهای شما"),
                    style = MaterialTheme.typography.titleSmall
                )
                ToolGap(8)
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    siteServers.forEach { server ->
                        val siteUrl = server.publicBaseUrl.ifBlank { "https://${server.host}" }
                        val isSelected = url.trim() == siteUrl
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                url = siteUrl
                                check()
                            },
                            label = { Text(server.name.ifBlank { server.host }, maxLines = 1) },
                            leadingIcon = if (isSelected) {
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
                                selectedLeadingIconColor = MaterialTheme.colorScheme.onPrimary
                            )
                        )
                    }
                }
            }
            ToolGap(12)
        }
        SectionCard {
            AppTextField(
                value = url,
                onValueChange = { url = it },
                label = tr("Website address", "آدرس وب‌سایت")
            )
            ToolGap(10)
            GradientButton(
                text = if (busy) tr("Checking...", "در حال بررسی...") else tr("Check website", "بررسی وب‌سایت"),
                onClick = { check() },
                enabled = url.isNotBlank() && !busy,
                modifier = Modifier.fillMaxWidth(),
                height = 46
            )
        }

        val r = report
        ToolGap(12)
        if (r == null) {
            if (!busy) {
                Text(
                    tr(
                        "Enter your website address (for example example.com) to see its status, speed, certificate and security headers.",
                        "آدرس وب‌سایت خود را وارد کنید (مثلاً example.com) تا وضعیت، سرعت، گواهی و هدرهای امنیتی آن را ببینید."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            return@ToolsPage
        }

        val statusColor = when {
            r.error != null -> MaterialTheme.colorScheme.error
            r.status in 200..299 -> Color(0xFF1B9C5A)
            r.status in 300..399 -> Color(0xFFD98A00)
            else -> MaterialTheme.colorScheme.error
        }
        SectionCard {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(14.dp))
                        .background(statusColor.copy(alpha = 0.14f)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        when {
                            r.error != null -> Icons.Rounded.Cancel
                            r.status in 200..299 -> Icons.Rounded.CheckCircle
                            else -> Icons.Rounded.Warning
                        },
                        contentDescription = null,
                        tint = statusColor,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        when {
                            r.error != null -> tr("Connection failed", "اتصال ناموفق")
                            r.status in 200..299 -> tr("Website is reachable", "وب‌سایت در دسترس است")
                            else -> tr("Website answered with an error", "وب‌سایت با خطا پاسخ داد")
                        },
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.SemiBold
                    )
                    Text(
                        if (r.error != null) r.error else "HTTP ${r.status} • ${r.totalMs} ms",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            if (r.error != null) return@SectionCard
            ToolGap(10)
            ToolLine(tr("Final address", "آدرس نهایی"), r.finalUrl)
            ToolLine(tr("Response time", "زمان پاسخ"), "${r.totalMs} ms")
            if (r.title.isNotBlank()) ToolLine(tr("Page title", "عنوان صفحه"), r.title)
            if (r.platform.isNotBlank()) ToolLine(tr("Platform", "پلتفرم"), r.platform)
            if (r.server.isNotBlank()) ToolLine(tr("Server", "سرور"), r.server)
            if (r.contentType.isNotBlank()) ToolLine(tr("Content type", "نوع محتوا"), r.contentType)
            if (r.contentLength > 0L) ToolLine(tr("Page size", "حجم صفحه"), Format.size(r.contentLength))
            ToolLine(
                tr("Compression", "فشرده‌سازی"),
                if (r.gzip) tr("gzip enabled", "gzip فعال") else tr("disabled", "غیرفعال")
            )
            ToolLine(tr("Redirects", "ریدایرکت‌ها"), trNumber(r.redirects.size).toString())
        }

        if (r.redirects.isNotEmpty()) {
            ToolGap(12)
            SectionCard {
                Text(tr("Redirect chain", "زنجیره ریدایرکت"), style = MaterialTheme.typography.titleSmall)
                ToolGap(8)
                r.redirects.forEachIndexed { index, step ->
                    Text(
                        "${trNumber(index + 1)}. $step",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(vertical = 3.dp)
                    )
                }
            }
        }

        val days = r.certDaysLeft
        if (days != null) {
            ToolGap(12)
            SectionCard {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = if (days >= 15) Color(0xFF1B9C5A) else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(tr("SSL certificate", "گواهی SSL"), style = MaterialTheme.typography.titleSmall)
                }
                ToolGap(8)
                ToolLine(
                    tr("Days left", "روز باقی‌مانده"),
                    trNumber(days.toInt()).toString()
                )
                ToolLine(tr("Expires", "انقضا"), NetTools.formatCertDate(r.certExpiresAt))
                if (r.certIssuer.isNotBlank()) ToolLine(tr("Issuer", "صادرکننده"), r.certIssuer)
            }
        }

        ToolGap(12)
        SectionCard {
            Text(tr("Security headers", "هدرهای امنیتی"), style = MaterialTheme.typography.titleSmall)
            ToolGap(8)
            r.headers.forEach { (name, value) ->
                val present = value.isNotBlank()
                Row(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (present) Icons.Rounded.CheckCircle else Icons.Rounded.Cancel,
                        contentDescription = null,
                        tint = if (present) Color(0xFF1B9C5A) else MaterialTheme.colorScheme.error,
                        modifier = Modifier.size(16.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            name,
                            style = MaterialTheme.typography.bodySmall,
                            fontWeight = FontWeight.Medium
                        )
                        if (present) {
                            Text(
                                value,
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
            if (r.missingHeaders.isNotEmpty()) {
                ToolGap(6)
                Text(
                    tr(
                        "Missing: ${r.missingHeaders.joinToString(", ")}",
                        "جاافتاده: ${r.missingHeaders.joinToString("، ")}"
                    ),
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }
    }
}

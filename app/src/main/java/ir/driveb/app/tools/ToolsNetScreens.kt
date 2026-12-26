package ir.driveb.app.tools

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import ir.driveb.app.i18n.tr
import ir.driveb.app.ui.components.AppTextField
import ir.driveb.app.ui.components.GradientButton
import ir.driveb.app.ui.components.SectionCard
import ir.driveb.app.ui.components.SoftButton
import ir.driveb.app.ui.components.SwitchRow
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

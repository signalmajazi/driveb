package ir.driveb.app.ui.screens

import ir.driveb.app.i18n.tr
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import ir.driveb.app.ui.components.AppAlertDialog as AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.Switch
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.graphics.Color
import ir.driveb.app.App
import ir.driveb.app.data.remote.ConnectionManager
import ir.driveb.app.model.ProtocolType
import ir.driveb.app.model.ServerConfig
import ir.driveb.app.ui.components.AppTextField
import ir.driveb.app.ui.components.GradientButton
import ir.driveb.app.ui.components.ScreenHeader
import ir.driveb.app.ui.components.SectionCard
import ir.driveb.app.ui.components.SectionTitle
import ir.driveb.app.ui.components.SoftButton
import ir.driveb.app.ui.components.SwitchRow
import kotlinx.coroutines.launch

@Composable
fun ServerEditScreen(
    serverId: Long?,
    onDone: () -> Unit
) {
    val context = androidx.compose.ui.platform.LocalContext.current
    val app = remember { context.applicationContext as App }
    val scope = rememberCoroutineScope()
    var form by remember { mutableStateOf<ServerConfig?>(null) }
    var testState by remember { mutableStateOf<TestState?>(null) }
    var saving by remember { mutableStateOf(false) }
    var showDeleteConfirm by remember { mutableStateOf(false) }
    var passwordVisible by remember { mutableStateOf(false) }

    LaunchedEffect(serverId) {
        form = if (serverId != null && serverId != 0L) {
            app.serverRepository.get(serverId) ?: ServerConfig(initialPath = "/")
        } else {
            ServerConfig(initialPath = "/", protocol = ProtocolType.FTP, port = 21)
        }
    }

    val current = form
    if (current == null) {
        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
            CircularProgressIndicator()
        }
        return
    }

    fun update(transform: (ServerConfig) -> ServerConfig) {
        form = transform(current)
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .padding(horizontal = 16.dp)
    ) {
        ScreenHeader(
            title = if (serverId == null || serverId == 0L) tr("Add server", "افزودن سرور") else tr("Edit server", "ویرایش سرور"),
            subtitle = tr("FTP / FTPS / SFTP / WebDAV / S3 connection details", "اطلاعات اتصال FTP / FTPS / SFTP / WebDAV / S3"),
            onBack = onDone
        )
        Spacer(Modifier.height(8.dp))
        LazyColumn(
            modifier = Modifier.fillMaxSize(),
            contentPadding = PaddingValues(bottom = 40.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            item(key = "connection") {
                SectionCard {
                    SectionTitle(tr("Connection details", "اطلاعات اتصال"))
                    Spacer(Modifier.height(12.dp))
                    AppTextField(
                        value = current.name,
                        onValueChange = { value -> update { it.copy(name = value) } },
                        label = tr("Server display name", "نام نمایشی سرور"),
                        leadingIcon = Icons.Rounded.Dns
                    )
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        AppTextField(
                            value = current.host,
                            onValueChange = { value -> update { it.copy(host = value.trim()) } },
                            label = tr("Server address (Host / IP)", "آدرس سرور (Host / IP)"),
                            modifier = Modifier.weight(1.6f)
                        )
                        AppTextField(
                            value = current.port.toString(),
                            onValueChange = { value ->
                                val digits = value.filter { it.isDigit() }.take(5)
                                update { it.copy(port = digits.toIntOrNull() ?: it.port) }
                            },
                            label = tr("Port", "پورت"),
                            modifier = Modifier.weight(0.8f),
                            keyboardType = KeyboardType.Number
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        ProtocolType.values().forEach { item ->
                            FilterChip(
                                selected = current.protocol == item,
                                onClick = {
                                    testState = null
                                    update {
                                        it.copy(
                                            protocol = item,
                                            port = item.defaultPort,
                                            implicitTls = if (item == ProtocolType.FTPS) it.implicitTls else false
                                        )
                                    }
                                },
                                label = { Text(item.label) }
                            )
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    AppTextField(
                        value = current.initialPath,
                        onValueChange = { value -> update { it.copy(initialPath = value) } },
                        label = tr("Start path (e.g. /public_html)", "مسیر شروع (مثلاً /public_html)")
                    )
                    if (current.protocol == ProtocolType.S3) {
                        Spacer(Modifier.height(10.dp))
                        AppTextField(
                            value = current.region,
                            onValueChange = { value -> update { it.copy(region = value.trim()) } },
                            label = tr("Region (e.g. us-east-1, ir-thr-at1)", "منطقه / Region (مثلاً us-east-1)"),
                            leadingIcon = Icons.Rounded.Public
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr(
                                "For S3-compatible storage, the host is the endpoint (e.g. s3.ir-thr-at1.arvanstorage.ir), the username is the Access Key and the password is the Secret Key.",
                                "برای فضای S3 سازگار، آدرس سرور همان Endpoint است (مثلاً s3.ir-thr-at1.arvanstorage.ir)، نام کاربری Access Key و رمز همان Secret Key است."
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    AppTextField(
                        value = current.groupName,
                        onValueChange = { value -> update { it.copy(groupName = value) } },
                        label = tr("Group (optional)", "گروه (اختیاری)"),
                        leadingIcon = Icons.Rounded.Folder
                    )
                    Spacer(Modifier.height(10.dp))
                    AppTextField(
                        value = current.publicBaseUrl,
                        onValueChange = { value -> update { it.copy(publicBaseUrl = value.trim()) } },
                        label = tr("Public site URL for copying links (optional)", "آدرس عمومی سایت برای کپی لینک (اختیاری)"),
                        leadingIcon = Icons.Rounded.Link
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        tr(
                        "e.g. https://example.com or https://example.com/files — if left empty, links are built from the server address.",
                        "مثلاً https://example.com یا https://example.com/files — اگر خالی بماند، لینک از روی آدرس سرور ساخته می‌شود."
                    ),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            item(key = "auth") {
                SectionCard {
                    SectionTitle(tr("Login & security", "ورود و امنیت"))
                    Spacer(Modifier.height(12.dp))
                    AppTextField(
                        value = current.username,
                        onValueChange = { value -> update { it.copy(username = value.trim()) } },
                        label = tr("Username", "نام کاربری")
                    )
                    Spacer(Modifier.height(10.dp))
                    AppTextField(
                        value = current.password,
                        onValueChange = { value -> update { it.copy(password = value) } },
                        label = tr("Password", "رمز عبور"),
                        isPassword = true,
                        passwordVisible = passwordVisible,
                        trailingIcon = {
                            IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                Icon(
                                    if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                    contentDescription = tr("Show password", "نمایش رمز")
                                )
                            }
                        }
                    )
                    if (current.protocol == ProtocolType.SFTP) {
                        Spacer(Modifier.height(10.dp))
                        AppTextField(
                            value = current.privateKey,
                            onValueChange = { value -> update { it.copy(privateKey = value) } },
                            label = tr("SSH private key (optional — OpenSSH / PEM)", "کلید خصوصی SSH (اختیاری - OpenSSH / PEM)"),
                            singleLine = false,
                            minLines = 4
                        )
                        Spacer(Modifier.height(10.dp))
                        AppTextField(
                            value = current.keyPassphrase,
                            onValueChange = { value -> update { it.copy(keyPassphrase = value) } },
                            label = tr("Private key passphrase (optional)", "رمز کلید خصوصی (اختیاری)"),
                            isPassword = true,
                            passwordVisible = passwordVisible
                        )
                        Spacer(Modifier.height(6.dp))
                        Text(
                            tr("If a private key is provided, the account is authenticated by key.", "اگر کلید خصوصی وارد شود، احراز هویت با کلید انجام می‌شود."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    if (current.protocol == ProtocolType.FTPS) {
                        SwitchRow(
                            title = tr("Implicit TLS", "TLS مخفی (Implicit)"),
                            subtitle = tr("Only if your server uses port 990 or Implicit FTPS", "فقط اگر سرور شما پورت 990 یا Implicit FTPS دارد"),
                            checked = current.implicitTls,
                            onCheckedChange = { value -> update { it.copy(implicitTls = value) } }
                        )
                    }
                    if (current.protocol == ProtocolType.WEBDAV) {
                        SwitchRow(
                            title = tr("Secure HTTPS", "اتصال امن HTTPS"),
                            subtitle = tr("WebDAV over SSL/TLS (usually port 443)", "WebDAV روی SSL/TLS (معمولاً پورت 443)"),
                            checked = current.implicitTls,
                            onCheckedChange = { value ->
                                update {
                                    it.copy(
                                        implicitTls = value,
                                        port = if (it.port == 80 || it.port == 443) {
                                            if (value) 443 else 80
                                        } else {
                                            it.port
                                        }
                                    )
                                }
                            }
                        )
                    }
                    if (current.protocol == ProtocolType.FTP || current.protocol == ProtocolType.FTPS) {
                        SwitchRow(
                            title = tr("Passive mode", "حالت Passive"),
                            subtitle = tr("Recommended for most servers and networks", "توصیه‌شده برای اکثر سرورها و شبکه‌ها"),
                            checked = current.passive,
                            onCheckedChange = { value -> update { it.copy(passive = value) } }
                        )
                    }
                    SwitchRow(
                        title = tr("Favorite server", "سرور محبوب"),
                        subtitle = tr("Show at the top of the list", "نمایش در بالای لیست"),
                        checked = current.favorite,
                        onCheckedChange = { value -> update { it.copy(favorite = value) } }
                    )
                }
            }

            item(key = "actions") {
                SectionCard {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                        GradientButton(
                            text = if (saving) tr("Saving...", "در حال ذخیره...") else tr("Save server", "ذخیره سرور"),
                            onClick = {
                                if (current.host.isBlank() || saving) return@GradientButton
                                saving = true
                                scope.launch {
                                    val toSave = current.copy(
                                        name = current.name.ifBlank { current.host },
                                        port = if (current.port > 0) current.port else current.protocol.defaultPort,
                                        initialPath = current.initialPath.ifBlank { "/" }
                                    )
                                    app.serverRepository.save(toSave)
                                    saving = false
                                    onDone()
                                }
                            },
                            modifier = Modifier.weight(1f),
                            enabled = current.host.isNotBlank() && !saving
                        )
                        SoftButton(
                            text = tr("Test connection", "تست اتصال"),
                            onClick = {
                                if (current.host.isBlank()) return@SoftButton
                                testState = TestState(testing = true)
                                scope.launch {
                                    val result = ConnectionManager.test(current)
                                    testState = if (result.isSuccess) {
                                        TestState(result = result.getOrNull() ?: tr("Connection successful ✓", "اتصال موفق بود ✓"), ok = true)
                                    } else {
                                        TestState(result = result.exceptionOrNull()?.message ?: tr("Connection failed", "اتصال ناموفق بود"), ok = false)
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            icon = Icons.Rounded.Bolt,
                            enabled = current.host.isNotBlank() && testState?.testing != true
                        )
                    }
                    val test = testState
                    if (test != null) {
                        Spacer(Modifier.height(10.dp))
                        if (test.testing) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                                Spacer(Modifier.width(8.dp))
                                Text(tr("Testing connection...", "در حال تست اتصال..."), style = MaterialTheme.typography.bodySmall)
                            }
                        } else {
                            Text(
                                text = test.result ?: "",
                                style = MaterialTheme.typography.bodySmall,
                                color = if (test.ok) Color(0xFF0E9F6E) else MaterialTheme.colorScheme.error
                            )
                        }
                    }
                    if (serverId != null && serverId != 0L) {
                        Spacer(Modifier.height(12.dp))
                        SoftButton(
                            text = tr("Delete server", "حذف سرور"),
                            onClick = { showDeleteConfirm = true },
                            modifier = Modifier.fillMaxWidth(),
                            icon = Icons.Rounded.Delete
                        )
                    }
                }
            }
        }
    }

    if (showDeleteConfirm && serverId != null) {
        AlertDialog(
            onDismissRequest = { showDeleteConfirm = false },
            title = { Text(tr("Delete server", "حذف سرور")) },
            text = { Text(tr("Delete server \"${current.name.ifBlank { current.host }}\"?", "سرور «${current.name.ifBlank { current.host }}» حذف شود؟")) },
            confirmButton = {
                TextButton(onClick = {
                    showDeleteConfirm = false
                    scope.launch {
                        ConnectionManager.disconnect(serverId)
                        app.serverRepository.delete(serverId)
                        onDone()
                    }
                }) {
                    Text(tr("Delete", "حذف"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { showDeleteConfirm = false }) { Text(tr("Cancel", "انصراف")) }
            }
        )
    }
}

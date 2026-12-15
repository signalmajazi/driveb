package ir.driveb.app.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Dns
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.driveb.app.data.remote.ConnectionManager
import ir.driveb.app.model.ProtocolType
import ir.driveb.app.model.ServerConfig
import ir.driveb.app.ui.components.AppTextField
import ir.driveb.app.ui.components.EmptyState
import ir.driveb.app.ui.components.GradientButton
import ir.driveb.app.ui.components.ProtocolBadge
import ir.driveb.app.ui.components.SectionCard
import ir.driveb.app.ui.components.SectionTitle
import ir.driveb.app.ui.components.SoftButton
import ir.driveb.app.ui.components.TintedIconBox
import ir.driveb.app.ui.theme.BrandGradient
import kotlinx.coroutines.launch

@Composable
fun ServersScreen(
    onAddServer: () -> Unit,
    onEditServer: (Long) -> Unit,
    onOpenServer: (Long) -> Unit,
    viewModel: ServersViewModel = viewModel()
) {
    val servers by viewModel.servers.collectAsStateWithLifecycle()
    val tests by viewModel.tests.collectAsStateWithLifecycle()
    val quickState by viewModel.quickConnect.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<ServerConfig?>(null) }

    val filtered = remember(servers, query) {
        if (query.isBlank()) servers
        else servers.filter {
            it.name.contains(query, ignoreCase = true) ||
                it.host.contains(query, ignoreCase = true) ||
                it.groupName.contains(query, ignoreCase = true)
        }
    }
    val grouped = remember(filtered) { filtered.groupBy { it.groupName.ifBlank { "بدون گروه" } } }

    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 96.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item(key = "header") {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Box(
                    modifier = Modifier
                        .size(48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(BrandGradient),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Dns,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(26.dp)
                    )
                }
                Spacer(Modifier.width(12.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text("DriveB", style = MaterialTheme.typography.titleLarge)
                    Text(
                        "مدیریت سرور، دانلود و آپلود فایل",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Surface(
                    onClick = onAddServer,
                    shape = RoundedCornerShape(16.dp),
                    color = Color.Transparent,
                    contentColor = Color.White,
                    modifier = Modifier.size(48.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(BrandGradient, RoundedCornerShape(16.dp)),
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(Icons.Rounded.Add, contentDescription = "افزودن سرور", tint = Color.White)
                    }
                }
            }
        }

        item(key = "search") {
            AppTextField(
                value = query,
                onValueChange = { query = it },
                label = "جستجوی سرور...",
                leadingIcon = Icons.Rounded.Search,
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Rounded.Clear, contentDescription = "پاک کردن")
                        }
                    }
                } else null
            )
        }

        item(key = "quick") {
            QuickConnectCard(
                externalBusy = quickState.testing,
                externalState = quickState.takeIf { it.result != null && !it.testing && !it.ok },
                onConnect = { config, onSuccess -> viewModel.quickConnect(config, onSuccess) },
                onConnected = onOpenServer
            )
        }

        if (servers.isEmpty()) {
            item(key = "empty") {
                SectionCard {
                    EmptyState(
                        title = "هنوز سروری اضافه نشده",
                        subtitle = "از «اتصال سریع» بالا یا دکمه + گوشه صفحه، اولین سرور FTP / FTPS / SFTP خود را اضافه کنید.",
                        icon = Icons.Rounded.Dns
                    )
                }
            }
        } else {
            grouped.forEach { (groupName, groupServers) ->
                item(key = "group_$groupName") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(top = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            text = "$groupName • ${groupServers.size} سرور",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                items(groupServers, key = { it.id }) { server ->
                    ServerCard(
                        server = server,
                        test = tests[server.id],
                        onOpen = { onOpenServer(server.id) },
                        onEdit = { onEditServer(server.id) },
                        onDelete = { deleteTarget = server },
                        onToggleFavorite = { viewModel.toggleFavorite(server) },
                        onTest = { viewModel.testConnection(server) },
                        onDisconnect = { viewModel.disconnect(server) }
                    )
                }
            }
        }
    }

    val target = deleteTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text("حذف سرور") },
            text = { Text("سرور «${target.name.ifBlank { target.host }}» حذف شود؟") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(target)
                    deleteTarget = null
                }) {
                    Text("حذف", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text("انصراف") }
            }
        )
    }
}

@Composable
private fun QuickConnectCard(
    externalBusy: Boolean = false,
    externalState: TestState? = null,
    onConnect: (ServerConfig, (Long) -> Unit) -> Unit,
    onConnected: (Long) -> Unit
) {
    var host by rememberSaveable { mutableStateOf("") }
    var port by rememberSaveable { mutableStateOf("21") }
    var protocol by rememberSaveable { mutableStateOf(ProtocolType.FTP) }
    var username by rememberSaveable { mutableStateOf("") }
    var password by rememberSaveable { mutableStateOf("") }
    var passwordVisible by rememberSaveable { mutableStateOf(false) }
    var testState by remember { mutableStateOf<TestState?>(null) }
    val scope = rememberCoroutineScope()
    val activeTest = testState ?: externalState
    val busyNow = externalBusy || testState?.testing == true

    fun buildConfig(): ServerConfig = ServerConfig(
        name = host.trim(),
        host = host.trim(),
        port = port.toIntOrNull() ?: protocol.defaultPort,
        protocol = protocol,
        username = username.trim(),
        password = password,
        initialPath = "/",
        passive = true
    )

    SectionCard {
        SectionTitle("اتصال سریع")
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppTextField(
                value = host,
                onValueChange = { host = it },
                label = "آدرس سرور (Host)",
                modifier = Modifier.weight(1.6f)
            )
            AppTextField(
                value = port,
                onValueChange = { value -> port = value.filter { it.isDigit() }.take(5) },
                label = "پورت",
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
                    selected = protocol == item,
                    onClick = {
                        protocol = item
                        port = item.defaultPort.toString()
                        testState = null
                    },
                    label = { Text(item.label) }
                )
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppTextField(
                value = username,
                onValueChange = { username = it },
                label = "نام کاربری",
                modifier = Modifier.weight(1f)
            )
            AppTextField(
                value = password,
                onValueChange = { password = it },
                label = "رمز عبور",
                modifier = Modifier.weight(1f),
                isPassword = true,
                passwordVisible = passwordVisible,
                trailingIcon = {
                    IconButton(onClick = { passwordVisible = !passwordVisible }) {
                        Icon(
                            if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                            contentDescription = "نمایش رمز"
                        )
                    }
                }
            )
        }
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GradientButton(
                text = "اتصال",
                onClick = {
                    testState = null
                    onConnect(buildConfig(), onConnected)
                },
                modifier = Modifier.weight(1.3f),
                icon = Icons.Rounded.Bolt,
                enabled = host.isNotBlank() && !busyNow,
                height = 48
            )
            SoftButton(
                text = "تست اتصال",
                onClick = {
                    if (host.isBlank()) return@SoftButton
                    testState = TestState(testing = true)
                    scope.launch {
                        val result = ConnectionManager.test(buildConfig())
                        testState = if (result.isSuccess) {
                            TestState(result = result.getOrNull() ?: "اتصال موفق بود ✓", ok = true)
                        } else {
                            TestState(result = result.exceptionOrNull()?.message ?: "اتصال ناموفق بود", ok = false)
                        }
                    }
                },
                modifier = Modifier.weight(1f),
                height = 48,
                enabled = host.isNotBlank() && !busyNow
            )
        }
        if (busyNow) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(8.dp))
                Text("در حال تست اتصال...", style = MaterialTheme.typography.bodySmall)
            }
        } else if (activeTest != null) {
            Spacer(Modifier.height(8.dp))
            Text(
                text = activeTest.result ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = if (activeTest.ok) Color(0xFF0E9F6E) else MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun ServerCard(
    server: ServerConfig,
    test: TestState?,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTest: () -> Unit,
    onDisconnect: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val name = server.name.ifBlank { server.host }
    val accent = when (server.protocol) {
        ProtocolType.FTP -> Color(0xFF2563EB)
        ProtocolType.FTPS -> Color(0xFF7C3AED)
        ProtocolType.SFTP -> Color(0xFF0E9F6E)
        ProtocolType.WEBDAV -> Color(0xFF0891B2)
    }

    SectionCard {
        Row(verticalAlignment = Alignment.Top) {
            TintedIconBox(
                icon = Icons.Rounded.Dns,
                tint = accent,
                background = accent.copy(alpha = 0.12f),
                size = 46
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleMedium,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f)
                    )
                    IconButton(onClick = onToggleFavorite, modifier = Modifier.size(34.dp)) {
                        Icon(
                            imageVector = if (server.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                            contentDescription = "علاقه‌مندی",
                            tint = if (server.favorite) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
                Text(
                    text = "${server.host}:${server.port}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(6.dp))
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    ProtocolBadge(server.protocol)
                    if (server.username.isNotBlank()) {
                        Text(
                            text = server.username,
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Box {
                IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(34.dp)) {
                    Icon(Icons.Rounded.MoreVert, contentDescription = "گزینه‌ها")
                }
                DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                    DropdownMenuItem(
                        text = { Text("ویرایش سرور") },
                        leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onEdit()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("قطع اتصال") },
                        leadingIcon = { Icon(Icons.Rounded.LinkOff, contentDescription = null) },
                        onClick = {
                            menuOpen = false
                            onDisconnect()
                        }
                    )
                    DropdownMenuItem(
                        text = { Text("حذف", color = MaterialTheme.colorScheme.error) },
                        leadingIcon = { Icon(Icons.Rounded.Delete, contentDescription = null, tint = MaterialTheme.colorScheme.error) },
                        onClick = {
                            menuOpen = false
                            onDelete()
                        }
                    )
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            GradientButton(
                text = "مدیریت فایل‌ها",
                onClick = onOpen,
                modifier = Modifier.weight(1.3f),
                icon = Icons.Rounded.FolderOpen,
                height = 46
            )
            SoftButton(
                text = "تست اتصال",
                onClick = onTest,
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.Bolt,
                height = 46,
                enabled = test?.testing != true
            )
        }
        if (test != null) {
            Spacer(Modifier.height(8.dp))
            if (test.testing) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text("در حال تست اتصال...", style = MaterialTheme.typography.bodySmall)
                }
            } else {
                Text(
                    text = test.result ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = if (test.ok) Color(0xFF0E9F6E) else MaterialTheme.colorScheme.error,
                    fontWeight = FontWeight.Medium
                )
            }
        }
    }
}

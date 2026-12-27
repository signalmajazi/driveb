package ir.driveb.app.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Bolt
import androidx.compose.material.icons.rounded.Clear
import androidx.compose.material.icons.rounded.Cloud
import androidx.compose.material.icons.rounded.CloudQueue
import androidx.compose.material.icons.rounded.CloudUpload
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ExpandLess
import androidx.compose.material.icons.rounded.ExpandMore
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.LinkOff
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Public
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.StarBorder
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material.icons.rounded.Terminal
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import ir.driveb.app.ui.components.AppAlertDialog as AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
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
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import ir.driveb.app.R
import ir.driveb.app.i18n.tr
import ir.driveb.app.i18n.trNumber
import ir.driveb.app.tools.ToolSettings
import ir.driveb.app.data.remote.ConnectionManager
import ir.driveb.app.data.remote.ConnectionStats
import ir.driveb.app.model.ProtocolType
import ir.driveb.app.model.ServerConfig
import ir.driveb.app.transfer.TransferStatus
import ir.driveb.app.transfer.TransferTask
import ir.driveb.app.ui.components.AppTextField
import ir.driveb.app.ui.components.GradientButton
import ir.driveb.app.ui.components.InfoRow
import ir.driveb.app.ui.components.MetricTile
import ir.driveb.app.ui.components.ProtocolBadge
import ir.driveb.app.ui.components.SectionCard
import ir.driveb.app.ui.components.SectionTitle
import ir.driveb.app.ui.components.SoftButton
import ir.driveb.app.ui.components.SoftIconButton
import ir.driveb.app.ui.components.TintedIconBox
import ir.driveb.app.ui.theme.BrandGradient
import ir.driveb.app.ui.theme.Teal
import ir.driveb.app.ui.theme.TealDark
import ir.driveb.app.ui.theme.TealSoft
import ir.driveb.app.util.Format
import kotlinx.coroutines.delay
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
    val connections by viewModel.connections.collectAsStateWithLifecycle()
    val transfers by viewModel.transfers.collectAsStateWithLifecycle()
    val toolTick by ToolSettings.tick.collectAsStateWithLifecycle()
    var query by rememberSaveable { mutableStateOf("") }
    var deleteTarget by remember { mutableStateOf<ServerConfig?>(null) }
    var collapsedGroups by remember { mutableStateOf(setOf<String>()) }

    val context = LocalContext.current
    val activeProfileId = ToolSettings.activeProfileId(context)
    val activeProfileIds: Set<Long>? = ToolSettings.profiles(context)
        .firstOrNull { it.id == activeProfileId }?.serverIds?.toSet()
    val visibleServers = if (activeProfileIds == null) servers else servers.filter { it.id in activeProfileIds }
    val filtered = remember(visibleServers, query) {
        if (query.isBlank()) visibleServers
        else visibleServers.filter {
            it.name.contains(query, ignoreCase = true) ||
                it.host.contains(query, ignoreCase = true) ||
                it.groupName.contains(query, ignoreCase = true)
        }
    }
    val serversById = remember(visibleServers) { visibleServers.associateBy { it.id } }
    val connectedStats = remember(connections, serversById) {
        connections.values
            .filter { it.serverId in serversById }
            .sortedBy { it.connectedAt }
    }
    val activeTransfers = transfers.count {
        it.status == TransferStatus.RUNNING || it.status == TransferStatus.QUEUED
    }
    val grouped = remember(filtered) {
        // Put favourites' groups first, keep insertion order otherwise.
        filtered.groupBy { it.groupName.ifBlank { "" } }
    }
    val favorites = remember(visibleServers, query) {
        if (query.isNotBlank()) emptyList() else visibleServers.filter { it.favorite }
    }

    val contextForToday = LocalContext.current
    val todayItems = remember(toolTick, transfers, servers) {
        buildTodayItems(contextForToday, servers, transfers)
    }

    // The top bar and search stay pinned while the list scrolls.
    Column(modifier = Modifier.fillMaxSize()) {
    Column(modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 8.dp)) {
        HomeHeader(onAddServer = onAddServer)
        Spacer(Modifier.height(8.dp))
        SearchBar(query = query, onQueryChange = { query = it })
    }
    Spacer(Modifier.height(6.dp))
    LazyColumn(
        modifier = Modifier.fillMaxSize(),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 2.dp, bottom = 104.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        // Quick connect sits right under the search bar so the primary action is close to the thumb.
        item(key = "quick") {
            QuickConnectCard(
                externalBusy = quickState.testing,
                externalState = quickState.takeIf { it.result != null && !it.testing && !it.ok },
                onConnect = { config, onSuccess -> viewModel.quickConnect(config, onSuccess) },
                onConnected = onOpenServer
            )
        }

        if (todayItems.isNotEmpty()) {
            item(key = "today") {
                TodayCard(items = todayItems)
            }
        }

        if (visibleServers.isNotEmpty()) {
            item(key = "summary") {
                SummaryRow(
                    serversCount = visibleServers.size,
                    connectedCount = connectedStats.size,
                    transfersCount = activeTransfers
                )
            }
        }

        if (favorites.isNotEmpty()) {
            item(key = "favorites") {
                FavoritesRow(servers = favorites, onOpenServer = onOpenServer)
            }
        }

        items(connectedStats, key = { "conn_${it.serverId}" }) { stats ->
            val server = serversById[stats.serverId]
            if (server != null) {
                ConnectedServerCard(
                    server = server,
                    stats = stats,
                    transfers = transfers,
                    onOpen = { onOpenServer(server.id) },
                    onDisconnect = { viewModel.disconnect(server) },
                    onRefresh = { viewModel.refreshStats(server.id) }
                )
            }
        }

        if (servers.isEmpty()) {
            item(key = "empty") {
                EmptyServersCard(onAddServer = onAddServer)
            }
        } else {
            grouped.forEach { (groupName, groupServers) ->
                val isCollapsed = groupName in collapsedGroups
                item(key = "group_$groupName") {
                    GroupHeader(
                        name = groupName.ifBlank { tr("Ungrouped", "بدون گروه") },
                        count = groupServers.size,
                        collapsed = isCollapsed,
                        onToggle = {
                            collapsedGroups = if (isCollapsed) collapsedGroups - groupName
                            else collapsedGroups + groupName
                        }
                    )
                }
                if (!isCollapsed) {
                    items(groupServers, key = { it.id }) { server ->
                        ServerCard(
                            server = server,
                            test = tests[server.id],
                            connected = server.id in connections,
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

    }
    }

    val target = deleteTarget
    if (target != null) {
        AlertDialog(
            onDismissRequest = { deleteTarget = null },
            title = { Text(tr("Delete server", "حذف سرور")) },
            text = { Text(tr("Delete server \"${target.name.ifBlank { target.host }}\"?", "سرور «${target.name.ifBlank { target.host }}» حذف شود؟")) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.delete(target)
                    deleteTarget = null
                }) {
                    Text(tr("Delete", "حذف"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deleteTarget = null }) { Text(tr("Cancel", "انصراف")) }
            }
        )
    }
}

// ---------- Header / search / summary ----------

@Composable
private fun HomeHeader(onAddServer: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(46.dp)
                .clip(RoundedCornerShape(15.dp))
                .background(BrandGradient),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                Icons.Rounded.CloudUpload,
                contentDescription = null,
                tint = Color.White,
                modifier = Modifier.size(25.dp)
            )
        }
        Spacer(Modifier.width(11.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text("DriveB", style = MaterialTheme.typography.titleLarge)
            Text(
                tr("Your servers, one tap away", "مدیریت فایل سرورها"),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Surface(
            onClick = onAddServer,
            shape = RoundedCornerShape(15.dp),
            color = Color.Transparent,
            contentColor = Color.White,
            modifier = Modifier.size(46.dp)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(BrandGradient, RoundedCornerShape(15.dp)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Add,
                    contentDescription = tr("Add server", "افزودن سرور"),
                    tint = Color.White,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

@Composable
private fun SearchBar(query: String, onQueryChange: (String) -> Unit) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.9f))
    ) {
        Row(
            modifier = Modifier
                .height(46.dp)
                .padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Search,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                if (query.isEmpty()) {
                    Text(
                        tr("Search servers, hosts or groups...", "جستجوی سرور، آدرس یا گروه..."),
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                        maxLines = 1
                    )
                }
                BasicTextField(
                    value = query,
                    onValueChange = onQueryChange,
                    singleLine = true,
                    textStyle = TextStyle(
                        fontSize = 13.5.sp,
                        color = MaterialTheme.colorScheme.onSurface,
                        fontWeight = FontWeight.Medium
                    ),
                    cursorBrush = SolidColor(Teal),
                    modifier = Modifier.fillMaxWidth()
                )
            }
            if (query.isNotEmpty()) {
                Spacer(Modifier.width(6.dp))
                Icon(
                    Icons.Rounded.Clear,
                    contentDescription = tr("Clear search", "پاک کردن جستجو"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .size(20.dp)
                        .clip(CircleShape)
                        .clickable { onQueryChange("") }
                )
            }
        }
    }
}

@Composable
private fun SummaryRow(serversCount: Int, connectedCount: Int, transfersCount: Int) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        SummaryTile(
            label = tr("Servers", "سرورها"),
            value = trNumber(serversCount),
            icon = Icons.Rounded.Cloud,
            accent = Color(0xFF2563EB),
            modifier = Modifier.weight(1f)
        )
        SummaryTile(
            label = tr("Connected", "متصل"),
            value = trNumber(connectedCount),
            icon = Icons.Rounded.Shield,
            accent = Color(0xFF0E9F6E),
            modifier = Modifier.weight(1f)
        )
        SummaryTile(
            label = tr("Active transfers", "انتقال فعال"),
            value = trNumber(transfersCount),
            icon = Icons.Rounded.SwapVert,
            accent = Teal,
            modifier = Modifier.weight(1f)
        )
    }
}

@Composable
private fun SummaryTile(
    label: String,
    value: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.9f))
    ) {
        Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 9.dp)) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(13.dp))
                Text(
                    label,
                    fontSize = 10.sp,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Spacer(Modifier.height(3.dp))
            Text(
                value,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

// ---------- Connected server live stats ----------

@Composable
private fun ConnectedServerCard(
    server: ServerConfig,
    stats: ConnectionStats,
    transfers: List<TransferTask>,
    onOpen: () -> Unit,
    onDisconnect: () -> Unit,
    onRefresh: () -> Unit
) {
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(stats.connectedAt) {
        while (true) {
            delay(1000L)
            now = System.currentTimeMillis()
        }
    }
    val accent = protocolAccent(server.protocol)
    val name = server.name.ifBlank { server.host }
    val info = stats.info
    val running = transfers.filter { it.serverId == server.id && it.status == TransferStatus.RUNNING }
    val activeCount = transfers.count {
        it.serverId == server.id && (it.status == TransferStatus.RUNNING || it.status == TransferStatus.QUEUED)
    }
    val speed = running.sumOf { it.speedBps }
    val duration = formatDuration(now - stats.connectedAt)
    val ping = stats.pingMs?.let { "$it ms" } ?: if (stats.refreshing) "..." else "—"
    val path = stats.currentPath?.takeIf { it.isNotBlank() } ?: server.initialPath.ifBlank { "/" }
    val security = (info.security ?: protocolSecurity(server.protocol)).substringBefore(" (")

    var expanded by rememberSaveable(server.id) { mutableStateOf(false) }

    SectionCard(padding = 16) {
        SectionTitle(
            title = tr("Connected server", "سرور متصل"),
            trailing = {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    LiveStatusPill(tr("Online", "آنلاین"))
                    IconButton(
                        onClick = { expanded = !expanded },
                        modifier = Modifier.size(30.dp)
                    ) {
                        Icon(
                            imageVector = if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                            contentDescription = if (expanded) tr("Hide server details", "بستن جزئیات سرور متصل") else tr("Show server details", "نمایش جزئیات سرور متصل"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    if (expanded) {
                        IconButton(
                            onClick = onRefresh,
                            enabled = !stats.refreshing,
                            modifier = Modifier.size(30.dp)
                        ) {
                            Icon(
                                Icons.Rounded.Refresh,
                                contentDescription = tr("Refresh stats", "به‌روزرسانی آمار"),
                                tint = Teal,
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }
        )
        Spacer(Modifier.height(10.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            TintedIconBox(
                icon = protocolIcon(server.protocol),
                tint = accent,
                background = accent.copy(alpha = 0.11f),
                size = 46,
                iconSize = 24
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.titleMedium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = "${server.host}:${server.port}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(5.dp))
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
        }
        val storageTotal = info.storageTotal
        val storageFree = info.storageFree
        if (storageTotal != null && storageFree != null && storageTotal > 0L) {
            StorageBar(total = storageTotal, free = storageFree, accent = accent)
        }
        AnimatedVisibility(
            visible = expanded,
            enter = expandVertically() + fadeIn(),
            exit = shrinkVertically() + fadeOut()
        ) {
        Column {
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(
                label = tr("Uptime", "مدت اتصال"),
                value = duration,
                icon = Icons.Rounded.Schedule,
                modifier = Modifier.weight(1f),
                accent = accent
            )
            MetricTile(
                label = tr("Ping", "پینگ"),
                value = ping,
                icon = Icons.Rounded.Speed,
                modifier = Modifier.weight(1f),
                accent = accent
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(
                label = tr("Current path", "مسیر جاری"),
                value = path,
                icon = Icons.Rounded.FolderOpen,
                modifier = Modifier.weight(1.25f),
                accent = accent
            )
            MetricTile(
                label = tr("Connection", "نوع اتصال"),
                value = security,
                icon = Icons.Rounded.Shield,
                modifier = Modifier.weight(1f),
                accent = accent
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            MetricTile(
                label = tr("Transfer speed", "سرعت انتقال"),
                value = if (speed > 0L) Format.speed(speed) else tr("Idle", "بدون انتقال"),
                icon = Icons.Rounded.Bolt,
                modifier = Modifier.weight(1f),
                accent = accent
            )
            MetricTile(
                label = tr("Active transfers", "انتقال فعال"),
                value = trNumber(activeCount),
                icon = Icons.Rounded.SwapVert,
                modifier = Modifier.weight(1f),
                accent = accent
            )
        }

        val software = info.software
        val operatingSystem = info.operatingSystem
        if (!software.isNullOrBlank() || !operatingSystem.isNullOrBlank() || info.features.isNotEmpty()) {
            Spacer(Modifier.height(10.dp))
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
            Spacer(Modifier.height(6.dp))
            if (!software.isNullOrBlank()) InfoRow(tr("Server software", "نرم‌افزار سرور"), software)
            if (!operatingSystem.isNullOrBlank()) InfoRow(tr("Server OS", "سیستم سرور"), operatingSystem)
            if (info.features.isNotEmpty()) FeatureChips(info.features)
        }

        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            GradientButton(
                text = tr("Manage files", "مدیریت فایل‌ها"),
                onClick = onOpen,
                modifier = Modifier.weight(1.3f),
                icon = Icons.Rounded.FolderOpen,
                height = 44
            )
            SoftButton(
                text = tr("Disconnect", "قطع اتصال"),
                onClick = onDisconnect,
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.LinkOff,
                height = 44
            )
        }
        }
        }
        if (!expanded) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    text = tr("Tap to see live stats and actions", "برای مشاهده آمار، جزئیات و دکمه‌های مدیریت، کارت را باز کنید"),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.weight(1f)
                )
            }
        }
    }
}

@Composable
private fun StorageBar(total: Long, free: Long, accent: Color) {
    val used = (total - free).coerceAtLeast(0L)
    val fraction = if (total > 0L) (used.toFloat() / total.toFloat()).coerceIn(0f, 1f) else 0f
    val barColor = if (fraction >= 0.9f) MaterialTheme.colorScheme.error else accent
    Column(modifier = Modifier.padding(top = 10.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Icon(
                Icons.Rounded.Storage,
                contentDescription = null,
                tint = accent,
                modifier = Modifier.size(15.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                tr("Server storage", "فضای ذخیره‌سازی سرور"),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.weight(1f)
            )
            Text(
                text = tr("${Format.size(used)} of ${Format.size(total)}", "${Format.size(used)} از ${Format.size(total)}"),
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        Spacer(Modifier.height(5.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(50))
                .background(MaterialTheme.colorScheme.surfaceVariant)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(8.dp)
                    .clip(RoundedCornerShape(50))
                    .background(barColor)
            )
        }
        Spacer(Modifier.height(4.dp))
        Text(
            text = tr(
                "${Format.size(free)} free • ${(fraction * 100).toInt()}% used",
                "${Format.size(free)} آزاد • ${trNumber((fraction * 100).toInt())}٪ استفاده شده"
            ),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun FavoritesRow(servers: List<ServerConfig>, onOpenServer: (Long) -> Unit) {
    Column(modifier = Modifier.fillMaxWidth()) {
        SectionTitle(title = tr("Favorites", "دسترسی سریع مورد علاقه‌ها"))
        Spacer(Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            servers.forEach { server ->
                val accent = protocolAccent(server.protocol)
                Surface(
                    onClick = { onOpenServer(server.id) },
                    shape = RoundedCornerShape(15.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.9f))
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 9.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            protocolIcon(server.protocol),
                            contentDescription = null,
                            tint = accent,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(Modifier.width(7.dp))
                        Column {
                            Text(
                                text = server.name.ifBlank { server.host },
                                style = MaterialTheme.typography.labelLarge,
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = "${server.host}:${server.port}",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun LiveStatusPill(text: String) {
    Surface(
        shape = RoundedCornerShape(50),
        color = Color(0xFFE3F7EE)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(
                modifier = Modifier
                    .size(6.dp)
                    .clip(CircleShape)
                    .background(Color(0xFF0E9F6E))
            )
            Spacer(Modifier.width(4.dp))
            Text(
                text = text,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                color = Color(0xFF0B7A55)
            )
        }
    }
}

@Composable
private fun FeatureChips(features: List<String>) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        features.forEach { feature ->
            Surface(
                shape = RoundedCornerShape(50),
                color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.9f)
            ) {
                Text(
                    text = feature,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Medium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
                )
            }
        }
    }
}

// ---------- Quick connect (collapsible) ----------

@Composable
private fun QuickConnectCard(
    externalBusy: Boolean = false,
    externalState: TestState? = null,
    onConnect: (ServerConfig, (Long) -> Unit) -> Unit,
    onConnected: (Long) -> Unit
) {
    var expanded by rememberSaveable { mutableStateOf(false) }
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

    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.9f))
    ) {
        Column {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { expanded = !expanded }
                    .padding(horizontal = 14.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TintedIconBox(
                    icon = Icons.Rounded.CloudUpload,
                    tint = Teal,
                    background = TealSoft.copy(alpha = 0.75f),
                    size = 40,
                    iconSize = 21
                )
                Spacer(Modifier.width(10.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        tr("Quick connect", "اتصال سریع"),
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold
                    )
                    Text(
                        "FTP • FTPS • SFTP • WebDAV",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Icon(
                    if (expanded) Icons.Rounded.ExpandLess else Icons.Rounded.ExpandMore,
                    contentDescription = if (expanded) tr("Collapse quick connect", "بستن اتصال سریع") else tr("Open quick connect", "باز کردن اتصال سریع"),
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(22.dp)
                )
            }

            AnimatedVisibility(
                visible = expanded,
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut()
            ) {
                Column(
                    modifier = Modifier.padding(start = 14.dp, end = 14.dp, bottom = 14.dp)
                ) {
                    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.7f))
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppTextField(
                            value = host,
                            onValueChange = { host = it },
                            label = tr("Server address (Host)", "آدرس سرور (Host)"),
                            modifier = Modifier.weight(1.6f)
                        )
                        AppTextField(
                            value = port,
                            onValueChange = { value -> port = value.filter { it.isDigit() }.take(5) },
                            label = tr("Port", "پورت"),
                            modifier = Modifier.weight(0.7f),
                            keyboardType = KeyboardType.Number
                        )
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        modifier = Modifier.horizontalScroll(rememberScrollState())
                    ) {
                        ProtocolType.values().forEach { item ->
                            ProtocolPill(
                                label = item.label,
                                selected = protocol == item,
                                onClick = {
                                    protocol = item
                                    port = item.defaultPort.toString()
                                    testState = null
                                }
                            )
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        AppTextField(
                            value = username,
                            onValueChange = { username = it },
                            label = tr("Username", "نام کاربری"),
                            modifier = Modifier.weight(1f)
                        )
                        AppTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = tr("Password", "رمز عبور"),
                            modifier = Modifier.weight(1f),
                            isPassword = true,
                            passwordVisible = passwordVisible,
                            trailingIcon = {
                                IconButton(onClick = { passwordVisible = !passwordVisible }) {
                                    Icon(
                                        if (passwordVisible) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                                        contentDescription = tr("Show password", "نمایش رمز"),
                                        modifier = Modifier.size(20.dp)
                                    )
                                }
                            }
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        GradientButton(
                            text = tr("Connect", "اتصال"),
                            onClick = {
                                testState = null
                                onConnect(buildConfig(), onConnected)
                            },
                            modifier = Modifier.weight(1.25f),
                            icon = Icons.Rounded.Bolt,
                            enabled = host.isNotBlank() && !busyNow,
                            height = 44
                        )
                        SoftButton(
                            text = tr("Test", "تست اتصال"),
                            onClick = {
                                if (host.isBlank()) return@SoftButton
                                testState = TestState(testing = true)
                                scope.launch {
                                    val result = ConnectionManager.test(buildConfig())
                                    testState = if (result.isSuccess) {
                                        TestState(result = result.getOrNull() ?: tr("Connection successful ✓", "اتصال موفق بود ✓"), ok = true)
                                    } else {
                                        TestState(
                                            result = result.exceptionOrNull()?.message ?: tr("Connection failed", "اتصال ناموفق بود"),
                                            ok = false
                                        )
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f),
                            height = 44,
                            enabled = host.isNotBlank() && !busyNow
                        )
                    }
                    if (busyNow) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                            Spacer(Modifier.width(8.dp))
                            Text(tr("Testing connection...", "در حال تست اتصال..."), style = MaterialTheme.typography.bodySmall)
                        }
                    } else if (activeTest != null) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            text = activeTest.result ?: "",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (activeTest.ok) Color(0xFF0E9F6E) else MaterialTheme.colorScheme.error,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun ProtocolPill(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(11.dp),
        color = if (selected) TealSoft.copy(alpha = 0.9f) else MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, if (selected) Teal.copy(alpha = 0.55f) else Color.Transparent),
        contentColor = if (selected) TealDark else MaterialTheme.colorScheme.onSurfaceVariant
    ) {
        Text(
            text = label,
            fontSize = 12.sp,
            fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
        )
    }
}

// ---------- Server list ----------

@Composable
private fun GroupHeader(name: String, count: Int, collapsed: Boolean, onToggle: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onToggle)
            .padding(horizontal = 4.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(
            modifier = Modifier
                .size(width = 3.5.dp, height = 16.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(Teal)
        )
        Spacer(Modifier.width(8.dp))
        Text(
            text = name,
            style = MaterialTheme.typography.titleSmall,
            fontWeight = FontWeight.Bold,
            modifier = Modifier.weight(1f),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Surface(
            shape = RoundedCornerShape(50),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.9f))
        ) {
            Text(
                text = if (count == 1) tr("1 server", "۱ سرور") else tr("$count servers", "${trNumber(count)} سرور"),
                fontSize = 10.5.sp,
                fontWeight = FontWeight.Medium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 8.dp, vertical = 3.dp)
            )
        }
        Spacer(Modifier.width(6.dp))
        Icon(
            imageVector = if (collapsed) Icons.Rounded.ExpandMore else Icons.Rounded.ExpandLess,
            contentDescription = if (collapsed) tr("Expand group", "باز کردن گروه") else tr("Collapse group", "بستن گروه"),
            tint = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.size(20.dp)
        )
    }
}

@Composable
private fun EmptyServersCard(onAddServer: () -> Unit) {
    SectionCard(padding = 18) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Image(
                painter = painterResource(R.drawable.ic_empty_servers),
                contentDescription = null,
                modifier = Modifier.height(150.dp)
            )
            Spacer(Modifier.height(8.dp))
            Text(tr("No servers yet", "هنوز سروری اضافه نشده"), style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text(
                tr(
                    "Tap the + button or use Quick connect below to add your first FTP / FTPS / SFTP / WebDAV server.",
                    "از دکمه + گوشه صفحه یا «اتصال سریع» پایین، اولین سرور FTP / FTPS / SFTP / WebDAV خود را اضافه کنید."
                ),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
            Spacer(Modifier.height(14.dp))
            GradientButton(
                text = tr("Add server", "افزودن سرور"),
                onClick = onAddServer,
                modifier = Modifier.width(170.dp),
                icon = Icons.Rounded.Add,
                height = 44
            )
        }
    }
}

@Composable
private fun ServerCard(
    server: ServerConfig,
    test: TestState?,
    connected: Boolean,
    onOpen: () -> Unit,
    onEdit: () -> Unit,
    onDelete: () -> Unit,
    onToggleFavorite: () -> Unit,
    onTest: () -> Unit,
    onDisconnect: () -> Unit
) {
    var menuOpen by remember { mutableStateOf(false) }
    val name = server.name.ifBlank { server.host }
    val accent = protocolAccent(server.protocol)

    SectionCard(padding = 14) {
        Row(verticalAlignment = Alignment.Top) {
            TintedIconBox(
                icon = protocolIcon(server.protocol),
                tint = accent,
                background = accent.copy(alpha = 0.11f),
                size = 44,
                iconSize = 22
            )
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text(
                        text = name,
                        style = MaterialTheme.typography.titleSmall,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                        modifier = Modifier.weight(1f, fill = false)
                    )
                    if (connected) LiveStatusPill(tr("Connected", "متصل"))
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
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                IconButton(onClick = onToggleFavorite, modifier = Modifier.size(30.dp)) {
                    Icon(
                        imageVector = if (server.favorite) Icons.Rounded.Star else Icons.Rounded.StarBorder,
                        contentDescription = tr("Favorite", "علاقه‌مندی"),
                        tint = if (server.favorite) Color(0xFFF59E0B) else MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Box {
                    IconButton(onClick = { menuOpen = true }, modifier = Modifier.size(30.dp)) {
                        Icon(
                            Icons.Rounded.MoreVert,
                            contentDescription = tr("Options", "گزینه‌ها"),
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                    DropdownMenu(expanded = menuOpen, onDismissRequest = { menuOpen = false }) {
                        DropdownMenuItem(
                            text = { Text(tr("Edit server", "ویرایش سرور")) },
                            leadingIcon = { Icon(Icons.Rounded.Edit, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onEdit()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(tr("Disconnect", "قطع اتصال")) },
                            leadingIcon = { Icon(Icons.Rounded.LinkOff, contentDescription = null) },
                            onClick = {
                                menuOpen = false
                                onDisconnect()
                            }
                        )
                        DropdownMenuItem(
                            text = { Text(tr("Delete", "حذف"), color = MaterialTheme.colorScheme.error) },
                            leadingIcon = {
                                Icon(
                                    Icons.Rounded.Delete,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.error
                                )
                            },
                            onClick = {
                                menuOpen = false
                                onDelete()
                            }
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(10.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            GradientButton(
                text = tr("Manage files", "مدیریت فایل‌ها"),
                onClick = onOpen,
                modifier = Modifier.weight(1f),
                icon = Icons.Rounded.FolderOpen,
                height = 42
            )
            SoftIconButton(
                icon = Icons.Rounded.Bolt,
                contentDescription = tr("Test connection", "تست اتصال"),
                onClick = onTest,
                loading = test?.testing == true,
                background = MaterialTheme.colorScheme.surfaceVariant,
                tint = Teal
            )
            SoftIconButton(
                icon = Icons.Rounded.Edit,
                contentDescription = tr("Edit server", "ویرایش سرور"),
                onClick = onEdit,
                background = MaterialTheme.colorScheme.surfaceVariant,
                tint = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (test != null) {
            Spacer(Modifier.height(8.dp))
            if (test.testing) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(modifier = Modifier.size(15.dp), strokeWidth = 2.dp)
                    Spacer(Modifier.width(8.dp))
                    Text(tr("Testing connection...", "در حال تست اتصال..."), style = MaterialTheme.typography.bodySmall)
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

// ---------- Helpers ----------

private fun protocolAccent(protocol: ProtocolType): Color = when (protocol) {
    ProtocolType.FTP -> Color(0xFF2563EB)
    ProtocolType.FTPS -> Color(0xFF7C3AED)
    ProtocolType.SFTP -> Color(0xFF0E9F6E)
    ProtocolType.WEBDAV -> Color(0xFF0891B2)
    ProtocolType.S3 -> Color(0xFFF59E0B)
}

private fun protocolIcon(protocol: ProtocolType): ImageVector = when (protocol) {
    ProtocolType.FTP -> Icons.Rounded.Cloud
    ProtocolType.FTPS -> Icons.Rounded.Lock
    ProtocolType.SFTP -> Icons.Rounded.Terminal
    ProtocolType.WEBDAV -> Icons.Rounded.Public
    ProtocolType.S3 -> Icons.Rounded.CloudQueue
}

private fun protocolSecurity(protocol: ProtocolType): String = when (protocol) {
    ProtocolType.FTP -> "FTP"
    ProtocolType.FTPS -> "FTPS (TLS)"
    ProtocolType.SFTP -> "SSH / SFTP"
    ProtocolType.WEBDAV -> "WebDAV"
    ProtocolType.S3 -> "S3 (SigV4)"
}

private fun formatDuration(millis: Long): String {
    val total = (millis / 1000L).coerceAtLeast(0L)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return when {
        hours > 0 -> tr("${hours}h ${minutes}m", "${trNumber(hours)}س ${trNumber(minutes)}د")
        minutes > 0 -> tr("${minutes}m ${seconds}s", "${trNumber(minutes)}د ${trNumber(seconds)}ث")
        else -> tr("${seconds}s", "${trNumber(seconds)}ث")
    }
}


// ---------- Today card ----------

/**
 * Builds the short "Today" list: subscriptions that need attention, servers that are
 * unreachable or over their alert thresholds, and failed transfers. Empty list hides the card.
 */
private fun buildTodayItems(
    context: android.content.Context,
    servers: List<ir.driveb.app.model.ServerConfig>,
    transfers: List<ir.driveb.app.transfer.TransferTask>
): List<String> {
    val items = ArrayList<String>()
    val now = System.currentTimeMillis()
    val day = 86_400_000L

    val customers = runCatching { ToolSettings.customers(context) }.getOrDefault(emptyList())
    val expiring = customers.filter { it.expireAt > now && it.expireAt - now <= 3 * day }
    val expired = customers.filter { it.expireAt in 1 until now && !it.paid }
    if (expiring.isNotEmpty()) {
        val names = expiring.take(3).joinToString("، ") { it.name.ifBlank { it.service } }
        items.add(
            tr(
                "${expiring.size} subscription(s) expire within 3 days: $names",
                "${trNumber(expiring.size)} اشتراک تا ۳ روز دیگر تمام می‌شود: $names"
            )
        )
    }
    if (expired.isNotEmpty()) {
        val names = expired.take(3).joinToString("، ") { it.name.ifBlank { it.service } }
        items.add(tr("${expired.size} unpaid subscription(s) expired: $names", "${trNumber(expired.size)} اشتراک منقضی و پرداخت‌نشده: $names"))
    }

    val stats = runCatching { ToolSettings.stats(context) }.getOrDefault(emptyList())
    val namesById = servers.associate { it.id to it.name.ifBlank { it.host } }
    val down = stats.filter { it.error.isNotBlank() && it.serverId in namesById }
    if (down.isNotEmpty()) {
        val names = down.take(3).joinToString("، ") { namesById[it.serverId] ?: it.serverName }
        items.add(tr("${down.size} server(s) unreachable: $names", "${trNumber(down.size)} سرور در دسترس نیست: $names"))
    }
    val hot = stats.filter {
        it.error.isBlank() && it.serverId in namesById && it.updatedAt > 0L &&
            (it.cpuPercent >= 90.0 || it.memPercent >= 0.9f || it.diskPercent >= 0.9f)
    }
    if (hot.isNotEmpty()) {
        val names = hot.take(3).joinToString("، ") { namesById[it.serverId] ?: it.serverName }
        items.add(tr("${hot.size} server(s) near full load: $names", "${trNumber(hot.size)} سرور نزدیک به سقف منابع: $names"))
    }

    val failed = transfers.count { it.status == ir.driveb.app.transfer.TransferStatus.FAILED }
    if (failed > 0) {
        items.add(tr("$failed failed transfer(s)", "${trNumber(failed)} انتقال ناموفق"))
    }
    return items
}

@Composable
private fun TodayCard(items: List<String>) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.85f)),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Schedule, contentDescription = null, tint = Teal, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(tr("Today", "امروز"), fontWeight = FontWeight.Bold, fontSize = 15.sp)
            }
            items.forEach { line ->
                Text(
                    "• $line",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

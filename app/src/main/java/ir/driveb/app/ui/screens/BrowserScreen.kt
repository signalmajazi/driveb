package ir.driveb.app.ui.screens

import ir.driveb.app.i18n.trNumber
import ir.driveb.app.i18n.tr
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ArrowUpward
import androidx.compose.material.icons.rounded.Bookmark
import androidx.compose.material.icons.rounded.BookmarkBorder
import androidx.compose.material.icons.rounded.ContentCopy
import androidx.compose.material.icons.rounded.DriveFileMove
import androidx.compose.material.icons.rounded.GridView
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Link
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Sell
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material.icons.rounded.Straighten
import androidx.compose.material.icons.rounded.ViewList
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ChevronLeft
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Code
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.FolderOpen
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.InsertDriveFile
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MusicNote
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Sort
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Upload
import ir.driveb.app.ui.components.AppAlertDialog as AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.runtime.setValue
import androidx.compose.runtime.toMutableStateList
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.FileProvider
import android.content.Context
import android.content.Intent
import android.net.Uri
import java.io.File
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.Image
import androidx.compose.ui.graphics.asImageBitmap
import ir.driveb.app.ui.components.AppDialog as Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import ir.driveb.app.App
import ir.driveb.app.data.AppSettings
import ir.driveb.app.model.RemoteFile
import ir.driveb.app.tools.QrGenerator
import ir.driveb.app.tools.ToolSettings
import ir.driveb.app.util.PublicLinks
import ir.driveb.app.ui.components.AppTextField
import ir.driveb.app.ui.components.EmptyState
import ir.driveb.app.ui.components.ScreenHeader
import ir.driveb.app.ui.components.SoftButton
import ir.driveb.app.ui.components.TintedIconBox
import ir.driveb.app.ui.theme.BrandGradient
import ir.driveb.app.util.Format
import ir.driveb.app.util.LocalStorage
import ir.driveb.app.util.isArchiveFile
import ir.driveb.app.util.isAudioFile
import ir.driveb.app.util.isImageFile
import ir.driveb.app.util.isTextFile
import ir.driveb.app.util.isVideoFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class BrowserDialog { NEW_FOLDER, NEW_FILE, RENAME, CHMOD, DELETE, MOVE_TO, URL_UPLOAD, GO_TO, TAGS, ENCRYPT, QR }

@Composable
fun BrowserScreen(
    serverId: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val viewModel: BrowserViewModel = viewModel(key = "browser_$serverId")
    val state by viewModel.state.collectAsStateWithLifecycle()
    val contextApp = remember { context.applicationContext as App }
    val appSettings by contextApp.settingsRepository.settings
        .collectAsStateWithLifecycle(initialValue = AppSettings())
    val scope = rememberCoroutineScope()

    LaunchedEffect(serverId) { viewModel.init(serverId) }

    var dialog by remember { mutableStateOf<BrowserDialog?>(null) }
    var fabMenu by remember { mutableStateOf(false) }
    var sortMenu by remember { mutableStateOf(false) }
    var moreMenu by remember { mutableStateOf(false) }
    var bookmarksMenu by remember { mutableStateOf(false) }

    val uploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                try {
                    val tempDir = LocalStorage.tempDir(context)
                    val files = withContext(Dispatchers.IO) {
                        uris.mapNotNull { LocalStorage.copyUriToFile(context, it, tempDir) }
                    }
                    viewModel.uploadExternalFiles(files)
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    // Reading the picked file failed; keep the app alive.
                }
            }
        }
    }

    LaunchedEffect(state.message) {
        if (state.message != null) {
            delay(3000)
            viewModel.clearMessage()
        }
    }

    val server = state.server
    val isRemote = state.pane == BrowserPane.REMOTE
    val searchResults = state.searchResults
    val displayPath = if (isRemote) {
        state.remotePath
    } else {
        val relative = state.localPath.removePrefix(state.localRoot)
        tr("App storage", "حافظه برنامه") + if (relative.isEmpty()) "/" else relative
    }
    val canGoUp = if (isRemote) state.remotePath.trimEnd('/').isNotEmpty() && state.remotePath != "/"
    else state.localPath != state.localRoot && state.localPath.length > state.localRoot.length
    // Leave room for the selection action grid so the last rows stay reachable.
    val listBottomPadding = if (state.selected.isNotEmpty()) 330.dp else 96.dp

    // Back button: step back inside the browser first (dialogs → selection → search →
    // folder up → remote pane) and only leave the server tab at the very root.
    BackHandler {
        when {
            state.linkInfo != null -> viewModel.dismissLinkInfo()
            state.properties != null -> viewModel.dismissProperties()
            state.preview != null -> viewModel.dismissPreview()
            state.editor != null -> viewModel.closeEditor()
            dialog != null -> dialog = null
            state.selected.isNotEmpty() -> viewModel.clearSelection()
            state.searchResults != null -> viewModel.clearSearchResults()
            state.search.isNotBlank() -> viewModel.setSearch("")
            canGoUp -> viewModel.goUp()
            !isRemote -> viewModel.setPane(BrowserPane.REMOTE)
            else -> onBack()
        }
    }

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            ScreenHeader(
                title = server?.name?.ifBlank { server.host } ?: tr("File manager", "مدیریت فایل"),
                subtitle = server?.let { "${it.host}:${it.port} • ${it.protocol.label}" },
                onBack = onBack,
                actions = {
                    IconButton(onClick = { viewModel.refresh() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = tr("Refresh", "بروزرسانی"))
                    }
                    Box {
                        IconButton(onClick = { sortMenu = true }) {
                            Icon(Icons.Rounded.Sort, contentDescription = tr("Sort", "مرتب‌سازی"))
                        }
                        DropdownMenu(expanded = sortMenu, onDismissRequest = { sortMenu = false }) {
                            SortField.entries.forEach { field ->
                                val active = state.sortBy == field
                                DropdownMenuItem(
                                    text = {
                                        Text(
                                            field.label + if (active) (if (state.sortAscending) " ↑" else " ↓") else ""
                                        )
                                    },
                                    onClick = {
                                        viewModel.setSort(field)
                                        sortMenu = false
                                    }
                                )
                            }
                        }
                    }
                    Box {
                        IconButton(onClick = { moreMenu = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = tr("More", "بیشتر"))
                        }
                        DropdownMenu(expanded = moreMenu, onDismissRequest = { moreMenu = false }) {
                            DropdownMenuItem(
                                text = { Text(if (state.showGrid) tr("List view", "نمای فهرستی") else tr("Grid view", "نمای شبکه‌ای")) },
                                leadingIcon = {
                                    Icon(
                                        if (state.showGrid) Icons.Rounded.ViewList else Icons.Rounded.GridView,
                                        contentDescription = null
                                    )
                                },
                                onClick = {
                                    moreMenu = false
                                    viewModel.toggleGrid()
                                }
                            )
                            if (isRemote) {
                                val current = state.remotePath.ifBlank { "/" }
                                val isBookmarked = current in state.bookmarks
                                DropdownMenuItem(
                                    text = { Text(if (isBookmarked) tr("Remove bookmark", "حذف از بوک‌مارک") else tr("Bookmark this folder", "بوک‌مارک این پوشه")) },
                                    leadingIcon = {
                                        Icon(
                                            if (isBookmarked) Icons.Rounded.Bookmark else Icons.Rounded.BookmarkBorder,
                                            contentDescription = null
                                        )
                                    },
                                    onClick = {
                                        moreMenu = false
                                        viewModel.toggleBookmarkCurrent()
                                    }
                                )
                                if (state.bookmarks.isNotEmpty()) {
                                    DropdownMenuItem(
                                        text = { Text(tr("Bookmarked folders", "پوشه‌های بوک‌مارک‌شده")) },
                                        leadingIcon = { Icon(Icons.Rounded.Bookmark, contentDescription = null) },
                                        onClick = {
                                            moreMenu = false
                                            bookmarksMenu = true
                                        }
                                    )
                                }
                                if (state.search.isNotBlank()) {
                                    DropdownMenuItem(
                                        text = { Text(tr("Deep search in all folders", "جستجوی عمیق در همه پوشه‌ها")) },
                                        leadingIcon = { Icon(Icons.Rounded.Search, contentDescription = null) },
                                        onClick = {
                                            moreMenu = false
                                            viewModel.searchRemoteRecursive()
                                        }
                                    )
                                }
                                DropdownMenuItem(
                                    text = { Text(tr("Copy current folder path", "کپی مسیر پوشه فعلی")) },
                                    leadingIcon = { Icon(Icons.Rounded.ContentCopy, contentDescription = null) },
                                    onClick = {
                                        moreMenu = false
                                        viewModel.copyText(current, tr("Folder path", "مسیر پوشه"), tr("Folder path copied", "مسیر پوشه کپی شد"))
                                    }
                                )
                            }
                            DropdownMenuItem(
                                text = { Text(tr("Go to path...", "پرش به مسیر...")) },
                                leadingIcon = { Icon(Icons.Rounded.FolderOpen, contentDescription = null) },
                                onClick = {
                                    moreMenu = false
                                    dialog = BrowserDialog.GO_TO
                                }
                            )
                        }
                    }
                }
            )
            Spacer(Modifier.height(6.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaneButton(
                    text = tr("Server", "سرور"),
                    icon = Icons.Rounded.Folder,
                    active = isRemote,
                    onClick = { viewModel.setPane(BrowserPane.REMOTE) },
                    modifier = Modifier.weight(1f)
                )
                PaneButton(
                    text = tr("Local storage", "حافظه محلی"),
                    icon = Icons.Rounded.Download,
                    active = !isRemote,
                    onClick = { viewModel.setPane(BrowserPane.LOCAL) },
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = { viewModel.goUp() },
                    enabled = canGoUp,
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier.size(44.dp)
                ) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.fillMaxSize()) {
                        Icon(
                            Icons.Rounded.ArrowUpward,
                            contentDescription = tr("Parent folder", "پوشه بالاتر"),
                            tint = if (canGoUp) MaterialTheme.colorScheme.onSurface
                            else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f)
                        )
                    }
                }
                Spacer(Modifier.width(8.dp))
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.surface,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                    modifier = Modifier
                        .weight(1f)
                        .height(44.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .horizontalScroll(rememberScrollState())
                            .padding(horizontal = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        BreadcrumbBar(
                            isRemote = isRemote,
                            remotePath = state.remotePath,
                            localPath = state.localPath,
                            localRoot = state.localRoot,
                            onRemoteJump = { viewModel.jumpToRemote(it) },
                            onLocalJump = { viewModel.jumpToLocal(it) }
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                AppTextField(
                    value = state.search,
                    onValueChange = { viewModel.setSearch(it) },
                    label = tr("Search this folder...", "جستجو در این پوشه..."),
                    leadingIcon = Icons.Rounded.Search,
                    modifier = Modifier.weight(1f)
                )
                if (isRemote && state.search.isNotBlank()) {
                    Surface(
                        onClick = { viewModel.searchRemoteRecursive() },
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.primaryContainer,
                        contentColor = MaterialTheme.colorScheme.onPrimaryContainer,
                        modifier = Modifier.height(44.dp)
                    ) {
                        Row(
                            modifier = Modifier.padding(horizontal = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            if (state.searching) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Icon(Icons.Rounded.Search, contentDescription = null, modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(4.dp))
                            Text(tr("Deep", "عمیق"), style = MaterialTheme.typography.labelMedium)
                        }
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            if (isRemote && searchResults != null) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer,
                    contentColor = MaterialTheme.colorScheme.onSecondaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            tr(
                                "Deep search results: ${searchResults.size} items",
                                "نتایج جستجوی عمیق: ${trNumber(searchResults.size)} مورد"
                            ),
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        TextButton(onClick = { viewModel.clearSearchResults() }) { Text(tr("Back to folder", "بازگشت به پوشه")) }
                    }
                }
            }

            if (state.loading) {
                LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                Spacer(Modifier.height(4.dp))
            }

            val bannerText = state.error ?: state.message
            if (bannerText != null) {
                val isError = state.error != null
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
                    contentColor = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 6.dp)
                ) {
                    Row(
                        modifier = Modifier.padding(start = 12.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = bannerText,
                            style = MaterialTheme.typography.bodySmall,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = { viewModel.clearMessage() }) {
                            Icon(Icons.Rounded.Close, contentDescription = tr("Close", "بستن"), modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                val hasItems = if (searchResults != null) true
                else if (isRemote) state.visibleRemoteFiles.isNotEmpty() else state.visibleLocalFiles.isNotEmpty()
                when {
                    state.loading && !hasItems -> {
                        Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                            CircularProgressIndicator()
                        }
                    }
                    !hasItems && state.error != null -> {
                        Column(
                            modifier = Modifier.fillMaxSize(),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            EmptyState(
                                title = tr("Something went wrong", "مشکلی پیش آمد"),
                                subtitle = state.error ?: "",
                                icon = Icons.Rounded.ErrorOutline
                            )
                            TextButton(onClick = { viewModel.refresh() }) { Text(tr("Retry", "تلاش مجدد")) }
                        }
                    }
                    !hasItems -> {
                        EmptyState(
                            title = if (state.search.isBlank()) tr("This folder is empty", "این پوشه خالی است") else tr("No results found", "نتیجه‌ای پیدا نشد"),
                            subtitle = if (state.search.isBlank()) tr("Use the + button to create a folder or file, or upload a file.", "با دکمه + پوشه یا فایل جدید بسازید یا فایل آپلود کنید.")
                            else tr("Try a different search term.", "عبارت جستجو را تغییر دهید."),
                            icon = Icons.Rounded.Folder
                        )
                    }
                    searchResults != null -> {
                        val results = searchResults
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = listBottomPadding)
                        ) {
                            items(results, key = { "s_${it.path}" }) { file ->
                                val (icon, tint) = fileVisual(file.name, file.isDirectory)
                                FileRow(
                                    name = file.name,
                                    subtitle = file.path,
                                    icon = icon,
                                    tint = tint,
                                    isDirectory = file.isDirectory,
                                    selected = file.path in state.selected,
                                    onClick = {
                                        if (state.selected.isNotEmpty()) {
                                            viewModel.toggleSelection(file.path)
                                        } else if (file.isDirectory) {
                                            viewModel.openSearchResultFolder(file)
                                        } else {
                                            viewModel.openSearchResult(file)
                                        }
                                    },
                                    onLongClick = { viewModel.toggleSelection(file.path) }
                                )
                            }
                        }
                    }
                    isRemote && state.showGrid -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = listBottomPadding)
                        ) {
                            gridItems(state.visibleRemoteFiles, key = { "gr_${it.path}" }) { file ->
                                val (icon, tint) = fileVisual(file.name, file.isDirectory)
                                FileTile(
                                    name = file.name,
                                    subtitle = if (file.isDirectory) tr("Folder", "پوشه") else Format.size(file.size),
                                    icon = icon,
                                    tint = tint,
                                    selected = file.path in state.selected,
                                    onClick = {
                                        if (state.selected.isNotEmpty()) viewModel.toggleSelection(file.path)
                                        else if (file.isDirectory) viewModel.openRemoteDir(file)
                                        else viewModel.previewRemote(file)
                                    },
                                    onLongClick = { viewModel.toggleSelection(file.path) }
                                )
                            }
                        }
                    }
                    !isRemote && state.showGrid -> {
                        LazyVerticalGrid(
                            columns = GridCells.Fixed(2),
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = listBottomPadding)
                        ) {
                            gridItems(state.visibleLocalFiles, key = { "gl_${it.path}" }) { file ->
                                val (icon, tint) = fileVisual(file.name, file.isDirectory)
                                FileTile(
                                    name = file.name,
                                    subtitle = if (file.isDirectory) tr("Folder", "پوشه") else Format.size(file.size),
                                    icon = icon,
                                    tint = tint,
                                    selected = file.path in state.selected,
                                    onClick = {
                                        if (file.isDirectory) viewModel.openLocalDir(file)
                                        else if (state.selected.isEmpty()) viewModel.previewLocal(file)
                                        else viewModel.toggleSelection(file.path)
                                    },
                                    onLongClick = { viewModel.toggleSelection(file.path) }
                                )
                            }
                        }
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = listBottomPadding)
                        ) {
                            if (isRemote) {
                                items(state.visibleRemoteFiles, key = { "r_${it.path}" }) { file ->
                                    val (icon, tint) = fileVisual(file.name, file.isDirectory)
                                    FileRow(
                                        name = file.name,
                                        subtitle = remoteSubtitle(file),
                                        icon = icon,
                                        tint = tint,
                                        isDirectory = file.isDirectory,
                                        selected = file.path in state.selected,
                                        onClick = {
                                            if (file.isDirectory) viewModel.openRemoteDir(file)
                                            else if (state.selected.isEmpty()) viewModel.previewRemote(file)
                                            else viewModel.toggleSelection(file.path)
                                        },
                                        onLongClick = { viewModel.toggleSelection(file.path) }
                                    )
                                }
                            } else {
                                items(state.visibleLocalFiles, key = { "l_${it.path}" }) { file ->
                                    val (icon, tint) = fileVisual(file.name, file.isDirectory)
                                    FileRow(
                                        name = file.name,
                                        subtitle = if (file.isDirectory) tr("Folder", "پوشه") else "${Format.size(file.size)} • ${Format.date(file.modifiedAt)}",
                                        icon = icon,
                                        tint = tint,
                                        isDirectory = file.isDirectory,
                                        selected = file.path in state.selected,
                                        onClick = {
                                            if (file.isDirectory) viewModel.openLocalDir(file)
                                            else if (state.selected.isEmpty()) viewModel.previewLocal(file)
                                            else viewModel.toggleSelection(file.path)
                                        },
                                        onLongClick = { viewModel.toggleSelection(file.path) }
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        // Selection action bar (all actions visible in a tidy 4-column grid)
        if (state.selected.isNotEmpty()) {
            val actions = buildList {
                if (isRemote) {
                    add(FileAction(Icons.Rounded.Download, tr("Download", "دانلود")) { viewModel.downloadSelected() })
                    add(FileAction(Icons.Rounded.Link, tr("Copy link", "کپی لینک")) { viewModel.copyLinkSelected() })
                    add(FileAction(Icons.Rounded.SwapHoriz, tr("Move", "انتقال")) { viewModel.moveRemoteToLocal() })
                    add(FileAction(Icons.Rounded.DriveFileMove, tr("Move to", "انتقال به")) { dialog = BrowserDialog.MOVE_TO })
                    add(FileAction(Icons.Rounded.Straighten, tr("Total size", "حجم کل")) { viewModel.calculateSelectedSize() })
                    if (state.server?.protocol == ir.driveb.app.model.ProtocolType.SFTP) {
                        ir.driveb.app.vps.ServerOpsCommands.ARCHIVE_FORMATS.forEach { (fmt, label) ->
                            add(FileAction(Icons.Rounded.Archive, "→ $label") { viewModel.archiveRemoteSelected(fmt) })
                        }
                        if (state.selected.size == 1) {
                            val selPath = state.selected.first().lowercase()
                            val archive = listOf(".zip", ".tar.gz", ".tgz", ".tar.bz2", ".tbz2", ".tar.xz", ".txz", ".tar")
                                .any { selPath.endsWith(it) }
                            if (archive) {
                                add(FileAction(Icons.Rounded.FolderOpen, tr("Extract on server", "استخراج روی سرور")) {
                                    viewModel.extractRemoteSelected()
                                })
                                add(FileAction(Icons.Rounded.Description, tr("List contents", "فهرست محتوا")) {
                                    viewModel.showArchiveList()
                                })
                            }
                        }
                    }
                    if (state.selected.size == 1) {
                        val starPath = state.selected.first()
                        val starred = state.server?.let { ToolSettings.metaFor(contextApp, it.id, starPath)?.starred } == true
                        add(FileAction(Icons.Rounded.Star, if (starred) tr("Unstar", "حذف ستاره") else tr("Star", "ستاره")) {
                            viewModel.toggleStarSelected()
                        })
                        add(FileAction(Icons.Rounded.Sell, tr("Tags", "تگ‌ها")) { dialog = BrowserDialog.TAGS })
                        add(FileAction(Icons.Rounded.QrCode2, tr("QR code", "کد QR")) { dialog = BrowserDialog.QR })
                    }
                } else {
                    add(FileAction(Icons.Rounded.Upload, tr("Upload", "آپلود")) { viewModel.uploadSelected() })
                    add(FileAction(Icons.Rounded.Lock, tr("Encrypt & upload", "رمزگذاری و آپلود")) { dialog = BrowserDialog.ENCRYPT })
                    add(FileAction(Icons.Rounded.SwapHoriz, tr("Move", "انتقال")) { viewModel.moveLocalToRemote() })
                    add(FileAction(Icons.Rounded.Archive, "ZIP") { viewModel.zipSelectedLocal() })
                    if (state.selected.size == 1 &&
                        state.selected.first().lowercase().endsWith(".zip")
                    ) {
                        add(FileAction(Icons.Rounded.FolderOpen, tr("Extract", "استخراج")) {
                            viewModel.extractSelectedLocal()
                        })
                    }
                    if (state.selected.size == 1) {
                        val localFile = File(state.selected.first())
                        if (localFile.isFile) {
                            add(FileAction(Icons.Rounded.OpenInNew, tr("Open", "بازکردن")) {
                                openLocalWithExternal(context, localFile)
                            })
                            add(FileAction(Icons.Rounded.Share, tr("Share", "اشتراک")) {
                                shareLocalFile(context, localFile)
                            })
                        }
                    }
                }
                add(FileAction(Icons.Rounded.ContentCopy, tr("Copy path", "کپی مسیر")) { viewModel.copySelectedPath() })
                if (state.selected.size == 1) {
                    add(FileAction(Icons.Rounded.Info, tr("Properties", "مشخصات")) { viewModel.showProperties() })
                    add(FileAction(Icons.Rounded.Edit, tr("Rename", "تغییر نام")) { dialog = BrowserDialog.RENAME })
                }
                if (isRemote) {
                    add(FileAction(Icons.Rounded.Lock, tr("Permissions", "دسترسی")) { dialog = BrowserDialog.CHMOD })
                }
                add(FileAction(Icons.Rounded.Delete, tr("Delete", "حذف"), isError = true) {
                    if (appSettings.confirmDelete) dialog = BrowserDialog.DELETE
                    else viewModel.deleteSelected()
                })
            }
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = MaterialTheme.colorScheme.surface,
                shadowElevation = 8.dp,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .fillMaxWidth()
                    .padding(12.dp)
            ) {
                Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 4.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = tr("${state.selected.size} selected", "${trNumber(state.selected.size)} مورد انتخاب شد"),
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 6.dp)
                        )
                        TextButton(onClick = { viewModel.selectAll() }) { Text(tr("Select all", "انتخاب همه")) }
                        IconButton(onClick = { viewModel.clearSelection() }) {
                            Icon(Icons.Rounded.Close, contentDescription = tr("Clear selection", "لغو انتخاب"))
                        }
                    }
                    actions.chunked(4).forEach { rowActions ->
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(2.dp)
                        ) {
                            rowActions.forEach { action ->
                                ActionButton(
                                    icon = action.icon,
                                    label = action.label,
                                    isError = action.isError,
                                    onClick = action.onClick,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                            repeat(4 - rowActions.size) {
                                Spacer(Modifier.weight(1f))
                            }
                        }
                    }
                }
            }
        }

        // FAB with menu (hidden while items are selected so the action grid stays clear)
        if (state.selected.isEmpty()) {
            Box(
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(end = 6.dp, bottom = 10.dp)
            ) {
            Surface(
                onClick = { fabMenu = true },
                shape = RoundedCornerShape(20.dp),
                color = Color.Transparent,
                contentColor = Color.White,
                shadowElevation = 6.dp,
                modifier = Modifier.size(58.dp)
            ) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(BrandGradient, RoundedCornerShape(20.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(Icons.Rounded.Add, contentDescription = tr("Add", "افزودن"), modifier = Modifier.size(28.dp))
                }
            }
            DropdownMenu(expanded = fabMenu, onDismissRequest = { fabMenu = false }) {
                DropdownMenuItem(
                    text = { Text(tr("New folder", "پوشه جدید")) },
                    leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                    onClick = {
                        fabMenu = false
                        dialog = BrowserDialog.NEW_FOLDER
                    }
                )
                DropdownMenuItem(
                    text = { Text(tr("New file", "فایل جدید")) },
                    leadingIcon = { Icon(Icons.Rounded.InsertDriveFile, contentDescription = null) },
                    onClick = {
                        fabMenu = false
                        dialog = BrowserDialog.NEW_FILE
                    }
                )
                if (isRemote) {
                    DropdownMenuItem(
                        text = { Text(tr("Upload from this phone", "بارگذاری از حافظه گوشی")) },
                        leadingIcon = { Icon(Icons.Rounded.Upload, contentDescription = null) },
                        onClick = {
                            fabMenu = false
                            uploadLauncher.launch(arrayOf("*/*"))
                        }
                    )
                    DropdownMenuItem(
                        text = { Text(tr("Upload from URL", "آپلود از لینک مستقیم")) },
                        leadingIcon = { Icon(Icons.Rounded.Link, contentDescription = null) },
                        onClick = {
                            fabMenu = false
                            dialog = BrowserDialog.URL_UPLOAD
                        }
                    )
                }
            }
            }
        }

        // Busy overlay
        val busyText = state.busyText
        if (busyText != null) {
            Box(
                modifier = Modifier
                    .fillMaxSize()
                    .background(Color.Black.copy(alpha = 0.35f)),
                contentAlignment = Alignment.Center
            ) {
                Surface(shape = RoundedCornerShape(20.dp), color = MaterialTheme.colorScheme.surface) {
                    Row(
                        modifier = Modifier.padding(horizontal = 22.dp, vertical = 18.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        CircularProgressIndicator(modifier = Modifier.size(22.dp), strokeWidth = 2.5.dp)
                        Spacer(Modifier.width(12.dp))
                        Text(busyText, style = MaterialTheme.typography.bodyMedium)
                    }
                }
            }
        }
    }

    // Dialogs
    when (dialog) {
        BrowserDialog.NEW_FOLDER -> TextInputDialog(
            title = tr("New folder", "پوشه جدید"),
            label = tr("Folder name", "نام پوشه"),
            initial = "",
            onDismiss = { dialog = null },
            onConfirm = {
                viewModel.createFolder(it)
                dialog = null
            }
        )
        BrowserDialog.NEW_FILE -> TextInputDialog(
            title = tr("New file", "فایل جدید"),
            label = tr("File name", "نام فایل"),
            initial = "",
            onDismiss = { dialog = null },
            onConfirm = {
                viewModel.createFile(it)
                dialog = null
            }
        )
        BrowserDialog.RENAME -> {
            val selectedPath = state.selected.firstOrNull()
            val originalName = if (isRemote) {
                state.remoteFiles.firstOrNull { it.path == selectedPath }?.name ?: ""
            } else {
                state.localFiles.firstOrNull { it.path == selectedPath }?.name ?: ""
            }
            TextInputDialog(
                title = tr("Rename", "تغییر نام"),
                label = tr("New name", "نام جدید"),
                initial = originalName,
                onDismiss = { dialog = null },
                onConfirm = {
                    viewModel.renameSelected(it)
                    dialog = null
                }
            )
        }
        BrowserDialog.CHMOD -> ChmodDialog(
            initialMode = state.selected.firstOrNull()?.let { path ->
                state.remoteFiles.firstOrNull { it.path == path }?.permissions
            }?.takeIf { it.matches(Regex("[0-7]{3,4}")) } ?: "755",
            onDismiss = { dialog = null },
            onConfirm = {
                viewModel.chmodSelected(it)
                dialog = null
            }
        )
        BrowserDialog.MOVE_TO -> TextInputDialog(
            title = tr("Move to another folder", "انتقال به پوشه دیگر"),
            label = tr("Destination folder path on the server (e.g. /backup)", "مسیر پوشه مقصد روی سرور (مثلاً /backup)"),
            initial = state.remotePath,
            onDismiss = { dialog = null },
            onConfirm = {
                viewModel.moveSelectedRemoteTo(it)
                dialog = null
            }
        )
        BrowserDialog.GO_TO -> TextInputDialog(
            title = tr("Go to path", "پرش به مسیر"),
            label = if (isRemote) tr("Path on the server (e.g. /public_html)", "مسیر روی سرور (مثال /public_html)") else tr("Folder path in storage", "مسیر پوشه در حافظه"),
            initial = if (isRemote) state.remotePath else state.localPath,
            onDismiss = { dialog = null },
            onConfirm = {
                if (isRemote) viewModel.jumpToRemote(it) else viewModel.jumpToLocal(it)
                dialog = null
            }
        )
        BrowserDialog.URL_UPLOAD -> UrlUploadDialog(
            initialDir = state.remotePath,
            onDismiss = { dialog = null },
            onConfirm = { url, name ->
                viewModel.uploadFromUrl(url, name)
                dialog = null
            }
        )
        BrowserDialog.TAGS -> {
            val selectedPath = state.selected.firstOrNull().orEmpty()
            val existing = state.server?.let { ToolSettings.metaFor(contextApp, it.id, selectedPath)?.tags }
                ?.joinToString(", ").orEmpty()
            TextInputDialog(
                title = tr("Tags", "تگ‌ها"),
                label = tr("Separate tags with commas", "تگ‌ها را با ویرگول جدا کنید"),
                initial = existing,
                onDismiss = { dialog = null },
                onConfirm = {
                    viewModel.setTagsSelected(it)
                    dialog = null
                }
            )
        }
        BrowserDialog.ENCRYPT -> {
            var password by remember { mutableStateOf("") }
            AlertDialog(
                onDismissRequest = { dialog = null },
                icon = { Icon(Icons.Rounded.Lock, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = { Text(tr("Encrypt & upload", "رمزگذاری و آپلود")) },
                text = {
                    Column {
                        Text(
                            tr("Files are encrypted on this phone with AES-256-GCM before uploading. Keep the password safe: without it the files cannot be opened.", "فایل‌ها قبل از آپلود روی همین گوشی با AES-256-GCM رمزگذاری می‌شوند. رمز را جای امن نگه دارید؛ بدون آن فایل‌ها باز نمی‌شوند."),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(10.dp))
                        AppTextField(value = password, onValueChange = { password = it }, label = tr("Password (min 6 characters)", "رمز (حداقل ۶ نویسه)"))
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.uploadSelectedEncrypted(password)
                        dialog = null
                    }, enabled = password.length >= 6) { Text(tr("Encrypt & upload", "رمزگذاری و آپلود")) }
                },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text(tr("Cancel", "انصراف")) } }
            )
        }
        BrowserDialog.QR -> {
            val selectedPath = state.selected.firstOrNull()
            val server = state.server
            val url = if (server != null && selectedPath != null) PublicLinks.urlFor(server, selectedPath) else ""
            val bitmap = remember(url) { if (url.isBlank()) null else QrGenerator.generate(url, 720) }
            AlertDialog(
                onDismissRequest = { dialog = null },
                icon = { Icon(Icons.Rounded.QrCode2, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
                title = { Text(tr("QR code", "کد QR")) },
                text = {
                    Column(horizontalAlignment = Alignment.CenterHorizontally) {
                        val bmp = bitmap
                        if (bmp != null) {
                            Image(
                                bitmap = bmp.asImageBitmap(),
                                contentDescription = tr("QR code", "کد QR"),
                                modifier = Modifier.size(240.dp)
                            )
                        } else {
                            Text(tr("Could not build the QR code", "ساخت کد QR ممکن نشد"))
                        }
                        Spacer(Modifier.height(8.dp))
                        Text(url, style = MaterialTheme.typography.bodySmall, maxLines = 3, overflow = TextOverflow.Ellipsis)
                    }
                },
                confirmButton = {
                    TextButton(onClick = {
                        viewModel.copyText(url, tr("File link", "لینک فایل"), tr("Link copied", "لینک کپی شد"))
                    }) { Text(tr("Copy link", "کپی لینک")) }
                },
                dismissButton = { TextButton(onClick = { dialog = null }) { Text(tr("Close", "بستن")) } }
            )
        }
        BrowserDialog.DELETE -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text(tr("Delete items", "حذف موارد")) },
            text = { Text(tr("${state.selected.size} selected items will be permanently deleted. Continue?", "${trNumber(state.selected.size)} مورد انتخاب‌شده برای همیشه حذف شود؟")) },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteSelected()
                    dialog = null
                }) {
                    Text(tr("Delete", "حذف"), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { dialog = null }) { Text(tr("Cancel", "انصراف")) }
            }
        )
        null -> Unit
    }

    // Copy link dialog
    val linkInfo = state.linkInfo
    if (linkInfo != null) {
        LinkDialog(
            info = linkInfo,
            onCopy = { viewModel.copyText(it, tr("File link", "لینک فایل"), tr("Link copied", "لینک کپی شد")) },
            onShare = { shareText(context, it) },
            onDismiss = { viewModel.dismissLinkInfo() }
        )
    }

    // Properties dialog
    val props = state.properties
    if (props != null) {
        PropertiesDialog(
            props = props,
            onCopy = { text, label -> viewModel.copyText(text, label, tr("Copied", "کپی شد")) },
            onHash = { viewModel.computePropertiesHash() },
            onSize = { viewModel.calculateSelectedSize() },
            onDismiss = { viewModel.dismissProperties() }
        )
    }

    // Bookmarks dialog
    if (bookmarksMenu) {
        AlertDialog(
            onDismissRequest = { bookmarksMenu = false },
            title = { Text(tr("Bookmarked folders", "پوشه‌های بوک‌مارک‌شده")) },
            text = {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                    if (state.bookmarks.isEmpty()) {
                        Text(tr("No bookmarked folders yet", "هنوز پوشه‌ای را بوک‌مارک نکرده‌اید"))
                    }
                    state.bookmarks.forEach { path ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            TextButton(
                                onClick = {
                                    bookmarksMenu = false
                                    viewModel.jumpToBookmark(path)
                                },
                                modifier = Modifier.weight(1f)
                            ) {
                                Text(path, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            IconButton(onClick = { viewModel.removeBookmark(path) }) {
                                Icon(Icons.Rounded.Delete, contentDescription = tr("Remove bookmark", "حذف بوک‌مارک"))
                            }
                        }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { bookmarksMenu = false }) { Text(tr("Close", "بستن")) }
            }
        )
    }

    // Preview
    val preview = state.preview
    if (preview != null) {
        when (preview) {
            is PreviewData.Image -> Dialog(onDismissRequest = { viewModel.dismissPreview() }) {
                Surface(shape = RoundedCornerShape(22.dp), color = MaterialTheme.colorScheme.surface) {
                    Column(modifier = Modifier.padding(12.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                text = preview.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier
                                    .weight(1f)
                                    .padding(start = 4.dp)
                            )
                            IconButton(onClick = { viewModel.dismissPreview() }) {
                                Icon(Icons.Rounded.Close, contentDescription = tr("Close", "بستن"))
                            }
                        }
                        Spacer(Modifier.height(6.dp))
                        AsyncImage(
                            model = preview.file,
                            contentDescription = preview.name,
                            contentScale = ContentScale.Fit,
                            modifier = Modifier
                                .fillMaxWidth()
                                .heightIn(max = 460.dp)
                        )
                    }
                }
            }
            is PreviewData.Text -> AlertDialog(
                onDismissRequest = { viewModel.dismissPreview() },
                title = {
                    Text(preview.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                },
                text = {
                    Box(
                        modifier = Modifier
                            .heightIn(max = 400.dp)
                            .verticalScroll(rememberScrollState())
                    ) {
                        Text(
                            text = preview.content.ifEmpty { tr("(file is empty)", "(فایل خالی است)") },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { viewModel.startEditing(preview) }) { Text(tr("Edit", "ویرایش")) }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissPreview() }) { Text(tr("Close", "بستن")) }
                }
            )
            is PreviewData.Media -> MediaPlayerDialog(
                preview = preview,
                onDismiss = { viewModel.dismissPreview() }
            )
            is PreviewData.Stream -> MediaPlayerDialog(
                preview = preview,
                onDismiss = { viewModel.dismissPreview() }
            )
            is PreviewData.Pdf -> PdfPreviewDialog(
                name = preview.name,
                file = preview.file,
                onDismiss = { viewModel.dismissPreview() }
            )
        }
    }

    // Full-screen text editor
    val editor = state.editor
    if (editor != null) {
        Dialog(
            onDismissRequest = { if (!editor.saving) viewModel.closeEditor() },
            properties = DialogProperties(usePlatformDefaultWidth = false)
        ) {
            Surface(
                shape = RoundedCornerShape(0.dp),
                color = MaterialTheme.colorScheme.background,
                modifier = Modifier.fillMaxSize()
            ) {
                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(14.dp)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = { if (!editor.saving) viewModel.closeEditor() }) {
                            Icon(Icons.Rounded.Close, contentDescription = tr("Close editor", "بستن ویرایشگر"))
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = editor.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (editor.isRemote) tr("Server file • ${editor.path}", "فایل روی سرور • ${editor.path}")
                                else tr("Local file • ${editor.path}", "فایل محلی • ${editor.path}"),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        TextButton(
                            onClick = { viewModel.saveEditor() },
                            enabled = !editor.saving
                        ) {
                            Text(if (editor.saving) tr("Saving...", "در حال ذخیره...") else tr("Save", "ذخیره"))
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    AppTextField(
                        value = editor.content,
                        onValueChange = { viewModel.updateEditorContent(it) },
                        label = tr("File content", "محتوای فایل"),
                        modifier = Modifier
                            .fillMaxWidth()
                            .weight(1f),
                        singleLine = false
                    )
                }
            }
        }
    }
}

@Composable
private fun PaneButton(
    text: String,
    icon: ImageVector,
    active: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val shape = RoundedCornerShape(16.dp)
    Surface(
        onClick = onClick,
        shape = shape,
        color = if (active) Color.Transparent else MaterialTheme.colorScheme.surface,
        contentColor = if (active) Color.White else MaterialTheme.colorScheme.onSurface,
        border = if (active) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = modifier.height(46.dp)
    ) {
        Box(
            modifier = Modifier
                .fillMaxSize()
                .then(if (active) Modifier.background(BrandGradient, shape) else Modifier),
            contentAlignment = Alignment.Center
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(icon, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text(text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileRow(
    name: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    isDirectory: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            if (selected) 1.5.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Row(
            modifier = Modifier.padding(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            TintedIconBox(icon = icon, tint = tint, size = 42)
            Spacer(Modifier.width(10.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Start,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            if (selected) {
                Icon(
                    Icons.Rounded.CheckCircle,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary
                )
            } else if (isDirectory) {
                Icon(
                    Icons.Rounded.ChevronLeft,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

private data class FileAction(
    val icon: ImageVector,
    val label: String,
    val isError: Boolean = false,
    val onClick: () -> Unit
)

@Composable
private fun ActionButton(
    icon: ImageVector,
    label: String,
    isError: Boolean = false,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val tint = if (isError) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer
    val bg = if (isError) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer
    Column(
        modifier = modifier
            .clip(RoundedCornerShape(14.dp))
            .clickable(onClick = onClick)
            .padding(vertical = 5.dp, horizontal = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Box(
            modifier = Modifier
                .size(36.dp)
                .clip(RoundedCornerShape(12.dp))
                .background(bg),
            contentAlignment = Alignment.Center
        ) {
            Icon(icon, contentDescription = label, tint = tint, modifier = Modifier.size(20.dp))
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
            fontWeight = FontWeight.Medium,
            textAlign = TextAlign.Center,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun UrlUploadDialog(
    initialDir: String,
    onDismiss: () -> Unit,
    onConfirm: (String, String) -> Unit
) {
    var url by remember { mutableStateOf("") }
    var name by remember { mutableStateOf("") }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Upload from URL", "آپلود از لینک مستقیم")) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(
                    tr(
                        "Enter a direct download link (http or https). The file is saved straight into $initialDir on the server without using phone storage.",
                        "لینک دانلود مستقیم (http یا https) را وارد کنید؛ فایل بدون ذخیره روی گوشی مستقیم داخل پوشه $initialDir روی سرور ذخیره می‌شود."
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                AppTextField(
                    value = url,
                    onValueChange = { url = it },
                    label = tr("Direct file link", "لینک مستقیم فایل"),
                    leadingIcon = Icons.Rounded.Link,
                    keyboardType = KeyboardType.Uri
                )
                AppTextField(
                    value = name,
                    onValueChange = { name = it },
                    label = tr("File name (optional)", "نام فایل (اختیاری)")
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(url.trim(), name.trim()) },
                enabled = url.trim().startsWith("http://", true) || url.trim().startsWith("https://", true)
            ) {
                Text(tr("Upload", "آپلود"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Cancel", "انصراف")) }
        }
    )
}

@Composable
private fun TextInputDialog(
    title: String,
    label: String,
    initial: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    var value by remember(initial) { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            AppTextField(
                value = value,
                onValueChange = { value = it },
                label = label
            )
        },
        confirmButton = {
            TextButton(
                onClick = { onConfirm(value) },
                enabled = value.isNotBlank()
            ) {
                Text(tr("Confirm", "تأیید"))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Cancel", "انصراف")) }
        }
    )
}

private fun remoteSubtitle(file: RemoteFile): String {
    val parts = ArrayList<String>()
    if (file.isDirectory) parts.add(tr("Folder", "پوشه")) else parts.add(Format.size(file.size))
    if (file.modifiedAt > 0L) parts.add(Format.date(file.modifiedAt))
    if (!file.permissions.isNullOrBlank()) parts.add(file.permissions)
    return parts.joinToString(" • ")
}

private fun fileVisual(name: String, isDirectory: Boolean): Pair<ImageVector, Color> {
    if (isDirectory) return Icons.Rounded.Folder to Color(0xFFF59E0B)
    return when {
        isImageFile(name) -> Icons.Rounded.Image to Color(0xFF0EA5A5)
        isVideoFile(name) -> Icons.Rounded.PlayArrow to Color(0xFF7C3AED)
        isAudioFile(name) -> Icons.Rounded.MusicNote to Color(0xFFDB2777)
        isArchiveFile(name) -> Icons.Rounded.Archive to Color(0xFFB45309)
        name.lowercase().endsWith(".pdf") -> Icons.Rounded.PictureAsPdf to Color(0xFFDC2626)
        name.endsWith(".kt", true) || name.endsWith(".java", true) || name.endsWith(".js", true) ||
            name.endsWith(".php", true) || name.endsWith(".py", true) ||
            name.endsWith(".html", true) || name.endsWith(".css", true) ->
            Icons.Rounded.Code to Color(0xFF2563EB)
        isTextFile(name) -> Icons.Rounded.Description to Color(0xFF0E9F6E)
        else -> Icons.Rounded.InsertDriveFile to Color(0xFF64748B)
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun BreadcrumbBar(
    isRemote: Boolean,
    remotePath: String,
    localPath: String,
    localRoot: String,
    onRemoteJump: (String) -> Unit,
    onLocalJump: (String) -> Unit
) {
    val rootLabel = if (isRemote) "/" else tr("App storage", "حافظه برنامه")
    val relative = if (isRemote) remotePath else localPath.removePrefix(localRoot)
    val segments = relative.split('/').filter { it.isNotBlank() }
    val rootTarget = if (isRemote) "/" else localRoot
    val onJump: (String) -> Unit = if (isRemote) onRemoteJump else onLocalJump

    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            text = rootLabel,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.primary,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier
                .clip(RoundedCornerShape(8.dp))
                .combinedClickable(onClick = { onJump(rootTarget) })
                .padding(horizontal = 6.dp, vertical = 6.dp)
        )
        var accumulated = if (isRemote) "" else localRoot
        segments.forEach { segment ->
            Text(
                "/",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            accumulated = if (isRemote) "$accumulated/$segment" else "$accumulated/$segment"
            val target = accumulated
            Text(
                text = segment,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.primary,
                maxLines = 1,
                modifier = Modifier
                    .clip(RoundedCornerShape(8.dp))
                    .combinedClickable(onClick = { onJump(target) })
                    .padding(horizontal = 6.dp, vertical = 6.dp)
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun FileTile(
    name: String,
    subtitle: String,
    icon: ImageVector,
    tint: Color,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            if (selected) 1.5.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary
            else MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.6f)
        ),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box {
                TintedIconBox(icon = icon, tint = tint, size = 48)
                if (selected) {
                    Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.TopEnd)
                            .size(18.dp)
                    )
                }
            }
            Spacer(Modifier.height(8.dp))
            Text(
                text = name,
                style = MaterialTheme.typography.bodyMedium,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.labelSmall.copy(textDirection = TextDirection.Ltr),
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ChmodDialog(
    initialMode: String,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit
) {
    val digits = initialMode.filter { it in '0'..'7' }.takeLast(3).padStart(3, '7')
    val bits = remember(initialMode) {
        BooleanArray(9) { index ->
            val group = digits[index / 3]
            val value = group.digitToIntOrNull() ?: 7
            val mask = when (index % 3) { 0 -> 4; 1 -> 2; else -> 1 }
            (value and mask) != 0
        }
    }
    val checks = remember(initialMode) { bits.toList().toMutableStateList() }
    val labels = listOf(tr("Read", "خواندن"), tr("Write", "نوشتن"), tr("Execute", "اجرا"))
    val groups = listOf(tr("Owner", "مالک"), tr("Group", "گروه"), tr("Others", "دیگران"))
    fun octal(): String = (0..2).joinToString("") { group ->
        var value = 0
        if (checks[group * 3]) value += 4
        if (checks[group * 3 + 1]) value += 2
        if (checks[group * 3 + 2]) value += 1
        value.toString()
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(tr("Change permissions", "تغییر دسترسی‌ها")) },
        text = {
            Column {
                groups.forEachIndexed { groupIndex, groupLabel ->
                    Text(groupLabel, style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.SemiBold)
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        labels.forEachIndexed { bitIndex, bitLabel ->
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                modifier = Modifier.weight(1f)
                            ) {
                                Checkbox(
                                    checked = checks[groupIndex * 3 + bitIndex],
                                    onCheckedChange = { checked ->
                                        checks[groupIndex * 3 + bitIndex] = checked
                                    }
                                )
                                Text(bitLabel, style = MaterialTheme.typography.labelSmall)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(6.dp))
                val mode = octal()
                Text(
                    tr("Permission code: $mode", "کد دسترسی: $mode"),
                    style = MaterialTheme.typography.bodyMedium,
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.SemiBold
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(octal()) }) { Text(tr("Apply", "اعمال")) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Cancel", "انصراف")) }
        }
    )
}

@Composable
private fun LinkDialog(
    info: LinkInfo,
    onCopy: (String) -> Unit,
    onShare: (String) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Link, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text(tr("Public link", "لینک عمومی"), style = MaterialTheme.typography.titleMedium)
                Text(
                    info.name,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                Text(
                    tr("These links are built from the server address. For more accurate links, set the \"Public site URL\" in the server settings.", "لینک‌های زیر از روی آدرس سرور ساخته شده‌اند. برای دقیق‌تر شدن لینک‌ها، «آدرس عمومی سایت» را در تنظیمات سرور وارد کنید."),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                info.urls.forEachIndexed { index, url ->
                    Surface(
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.75f),
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp)
                    ) {
                        Column(modifier = Modifier.padding(12.dp)) {
                            if (info.urls.size > 1) {
                                Text(
                                    tr("Link ${index + 1}", "لینک ${index + 1}"),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                                Spacer(Modifier.height(4.dp))
                            }
                            SelectionContainer {
                                Text(
                                    text = url,
                                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                                    fontFamily = FontFamily.Monospace,
                                    textAlign = TextAlign.Start,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            Spacer(Modifier.height(8.dp))
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                SoftButton(
                                    text = tr("Copy", "کپی"),
                                    onClick = { onCopy(url) },
                                    icon = Icons.Rounded.ContentCopy,
                                    height = 36,
                                    modifier = Modifier.weight(1f)
                                )
                                SoftButton(
                                    text = tr("Share", "اشتراک"),
                                    onClick = { onShare(url) },
                                    icon = Icons.Rounded.Share,
                                    height = 36,
                                    modifier = Modifier.weight(1f)
                                )
                            }
                        }
                    }
                }
            }
        },
        confirmButton = {
            if (info.urls.size > 1) {
                TextButton(onClick = { onCopy(info.urls.joinToString("\n")) }) { Text(tr("Copy all links", "کپی همه لینک‌ها")) }
            } else {
                TextButton(onClick = { onCopy(info.urls.first()) }) { Text(tr("Copy link", "کپی لینک")) }
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(tr("Close", "بستن")) }
        }
    )
}

@Composable
private fun PropertiesDialog(
    props: FileProperties,
    onCopy: (String, String) -> Unit,
    onHash: () -> Unit,
    onSize: () -> Unit,
    onDismiss: () -> Unit
) {
    val mime = mimeOfExtension(props.extension)
    val typeText = when {
        props.isDirectory -> tr("Folder", "پوشه")
        props.extension.isNullOrBlank() -> tr("File", "فایل")
        else -> tr("File ${props.extension.uppercase()}", "فایل ${props.extension.uppercase()}")
    }
    val bytesSuffix = tr("bytes", "بایت")
    val locationText = if (props.isRemote) tr("On the server", "روی سرور") else tr("Local storage", "حافظه محلی")
    val allText = buildString {
        appendLine(tr("Name: ${props.name}", "نام: ${props.name}"))
        appendLine(tr("Path: ${props.path}", "مسیر: ${props.path}"))
        appendLine(tr("Type: $typeText", "نوع: $typeText"))
        if (mime != null) appendLine(tr("Format: $mime", "فرمت: $mime"))
        appendLine(tr("Location: $locationText", "مکان: $locationText"))
        if (!props.serverLabel.isNullOrBlank()) appendLine(tr("Server: ${props.serverLabel}", "سرور: ${props.serverLabel}"))
        if (!props.isDirectory) {
            appendLine(tr("Size: ${Format.size(props.size)} (${props.size} $bytesSuffix)", "حجم: ${Format.size(props.size)} (${props.size} بایت)"))
        }
        props.totalSize?.let { appendLine(tr("Total size: ${Format.size(it)}", "حجم کل: ${Format.size(it)}")) }
        if (props.modifiedAt > 0L) appendLine(tr("Modified: ${Format.date(props.modifiedAt)}", "تاریخ تغییر: ${Format.date(props.modifiedAt)}"))
        if (!props.permissions.isNullOrBlank()) appendLine(tr("Permissions: ${props.permissions}", "دسترسی: ${props.permissions}"))
        if (props.isSymlink) appendLine(tr("Type: symbolic link (Symlink)", "نوع: پیوند نمادین (Symlink)"))
        props.publicUrl?.let { appendLine(tr("Public link: $it", "لینک عمومی: $it")) }
        props.hash?.let { appendLine("SHA-256: $it") }
    }.trim()
    AlertDialog(
        onDismissRequest = onDismiss,
        icon = { Icon(Icons.Rounded.Info, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        title = {
            Text(
                props.name,
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                textAlign = TextAlign.Center
            )
        },
        text = {
            Column(modifier = Modifier.verticalScroll(rememberScrollState())) {
                PropertyRow(tr("Name", "نام"), props.name)
                PropertyRow(tr("Path", "مسیر"), props.path, ltr = true, onCopy = { onCopy(props.path, tr("Path", "مسیر")) })
                PropertyRow(tr("Type", "نوع"), typeText)
                if (mime != null) PropertyRow(tr("File format", "فرمت فایل"), mime, ltr = true)
                PropertyRow(
                    tr("Location", "مکان"),
                    locationText
                )
                if (!props.serverLabel.isNullOrBlank()) {
                    PropertyRow(tr("Server", "سرور"), props.serverLabel)
                }
                if (!props.isDirectory) {
                    PropertyRow(
                        tr("Size", "حجم"),
                        tr("${Format.size(props.size)} (${props.size} $bytesSuffix)", "${Format.size(props.size)} (${props.size} بایت)"),
                        ltr = true,
                        onCopy = { onCopy(Format.size(props.size), tr("Size", "حجم")) }
                    )
                }
                props.totalSize?.let { total ->
                    PropertyRow(tr("Folder total size", "حجم کل پوشه"), Format.size(total), ltr = true)
                }
                if (props.modifiedAt > 0L) {
                    PropertyRow(tr("Modified", "تاریخ تغییر"), Format.date(props.modifiedAt), ltr = true)
                }
                if (!props.permissions.isNullOrBlank()) {
                    PropertyRow(
                        tr("Permissions", "سطح دسترسی"),
                        props.permissions,
                        ltr = true,
                        onCopy = { onCopy(props.permissions, tr("Permissions", "سطح دسترسی")) }
                    )
                }
                if (props.isSymlink) {
                    PropertyRow(tr("Attribute", "ویژگی"), tr("Symbolic link (Symlink)", "پیوند نمادین (Symlink)"))
                }
                if (props.isRemote) {
                    props.publicUrl?.let { url ->
                        PropertyRow(
                            tr("Public link", "لینک عمومی"),
                            url,
                            ltr = true,
                            onCopy = { onCopy(url, tr("File link", "لینک فایل")) }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (!props.isDirectory) {
                        TextButton(onClick = onHash, enabled = !props.hashing) {
                            Text(if (props.hashing) tr("Calculating hash...", "در حال محاسبه هش...") else tr("Calculate SHA-256", "محاسبه SHA-256"))
                        }
                    }
                    if (props.isDirectory) {
                        TextButton(onClick = onSize) { Text(tr("Calculate total size", "محاسبه حجم کل")) }
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { onCopy(allText, tr("File details", "مشخصات فایل")) }) { Text(tr("Copy details", "کپی مشخصات")) }
                }
                props.hash?.let { hash ->
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        color = MaterialTheme.colorScheme.surfaceVariant,
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Column(modifier = Modifier.padding(10.dp)) {
                            Text("SHA-256", style = MaterialTheme.typography.labelSmall)
                            SelectionContainer {
                                Text(
                                    hash,
                                    style = MaterialTheme.typography.bodySmall.copy(textDirection = TextDirection.Ltr),
                                    fontFamily = FontFamily.Monospace,
                                    textAlign = TextAlign.Start,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            }
                            TextButton(onClick = { onCopy(hash, tr("SHA-256 hash", "هش SHA-256")) }) { Text(tr("Copy hash", "کپی هش")) }
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text(tr("Close", "بستن")) }
        }
    )
}

private fun mimeOfExtension(ext: String?): String? {
    if (ext.isNullOrBlank()) return null
    return runCatching {
        android.webkit.MimeTypeMap.getSingleton().getMimeTypeFromExtension(ext.lowercase())
    }.getOrNull()
}

@Composable
private fun PropertyRow(
    label: String,
    value: String,
    ltr: Boolean = false,
    onCopy: (() -> Unit)? = null
) {
    Column(modifier = Modifier.padding(vertical = 4.dp)) {
        Text(label, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                value,
                style = MaterialTheme.typography.bodySmall.copy(
                    textDirection = if (ltr) TextDirection.Ltr else TextDirection.Unspecified
                ),
                textAlign = TextAlign.Start,
                modifier = Modifier.weight(1f)
            )
            if (onCopy != null) {
                IconButton(onClick = onCopy, modifier = Modifier.size(32.dp)) {
                    Icon(Icons.Rounded.ContentCopy, contentDescription = tr("Copy", "کپی"), modifier = Modifier.size(16.dp))
                }
            }
        }
    }
}

private fun mimeTypeOf(file: File): String {
    val ext = file.name.substringAfterLast('.', "").lowercase()
    return when (ext) {
        "jpg", "jpeg" -> "image/jpeg"
        "png" -> "image/png"
        "gif" -> "image/gif"
        "webp" -> "image/webp"
        "pdf" -> "application/pdf"
        "txt", "md", "log" -> "text/plain"
        "mp4" -> "video/mp4"
        "mp3" -> "audio/mpeg"
        "zip" -> "application/zip"
        else -> "*/*"
    }
}

private fun openLocalWithExternal(context: Context, file: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, mimeTypeOf(file))
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(intent)
    }.onFailure {
        android.widget.Toast.makeText(context, tr("No app can open this file", "برنامه‌ای برای بازکردن این فایل پیدا نشد"), android.widget.Toast.LENGTH_SHORT).show()
    }
}

private fun shareLocalFile(context: Context, file: File) {
    runCatching {
        val uri = FileProvider.getUriForFile(context, "${context.packageName}.fileprovider", file)
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = mimeTypeOf(file)
            putExtra(Intent.EXTRA_STREAM, uri)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, tr("Share file", "اشتراک فایل")))
    }.onFailure {
        android.widget.Toast.makeText(context, tr("Sharing failed", "اشتراک‌گذاری ناموفق بود"), android.widget.Toast.LENGTH_SHORT).show()
    }
}

private fun shareText(context: Context, text: String) {
    runCatching {
        val intent = Intent(Intent.ACTION_SEND).apply {
            type = "text/plain"
            putExtra(Intent.EXTRA_TEXT, text)
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        }
        context.startActivity(Intent.createChooser(intent, tr("Share link", "اشتراک لینک")))
    }
}

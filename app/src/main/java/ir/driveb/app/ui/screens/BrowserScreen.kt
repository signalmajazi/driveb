package ir.driveb.app.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ArrowUpward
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
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import coil.compose.AsyncImage
import ir.driveb.app.App
import ir.driveb.app.model.RemoteFile
import ir.driveb.app.ui.components.AppTextField
import ir.driveb.app.ui.components.EmptyState
import ir.driveb.app.ui.components.ScreenHeader
import ir.driveb.app.ui.components.TintedIconBox
import ir.driveb.app.ui.theme.BrandGradient
import ir.driveb.app.util.Format
import ir.driveb.app.util.LocalStorage
import ir.driveb.app.util.isArchiveFile
import ir.driveb.app.util.isAudioFile
import ir.driveb.app.util.isImageFile
import ir.driveb.app.util.isTextFile
import ir.driveb.app.util.isVideoFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private enum class BrowserDialog { NEW_FOLDER, NEW_FILE, RENAME, CHMOD, DELETE }

@Composable
fun BrowserScreen(
    serverId: Long,
    onBack: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val viewModel: BrowserViewModel = viewModel(key = "browser_$serverId")
    val state by viewModel.state.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    LaunchedEffect(serverId) { viewModel.init(serverId) }

    var dialog by remember { mutableStateOf<BrowserDialog?>(null) }
    var fabMenu by remember { mutableStateOf(false) }

    val uploadLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isNotEmpty()) {
            scope.launch {
                val tempDir = LocalStorage.tempDir(context)
                val files = withContext(Dispatchers.IO) {
                    uris.mapNotNull { LocalStorage.copyUriToFile(context, it, tempDir) }
                }
                viewModel.uploadExternalFiles(files)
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
    val displayPath = if (isRemote) {
        state.remotePath
    } else {
        val relative = state.localPath.removePrefix(state.localRoot)
        "حافظه برنامه" + if (relative.isEmpty()) "/" else relative
    }
    val canGoUp = if (isRemote) state.remotePath.trimEnd('/').isNotEmpty() && state.remotePath != "/"
    else state.localPath != state.localRoot && state.localPath.length > state.localRoot.length

    Box(modifier = modifier.fillMaxSize()) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp)
        ) {
            ScreenHeader(
                title = server?.name?.ifBlank { server.host } ?: "مدیریت فایل",
                subtitle = server?.let { "${it.host}:${it.port} • ${it.protocol.label}" },
                onBack = onBack,
                actions = {
                    IconButton(onClick = { viewModel.refresh() }) {
                        Icon(Icons.Rounded.Refresh, contentDescription = "بروزرسانی")
                    }
                    IconButton(onClick = { viewModel.toggleSort() }) {
                        Icon(
                            Icons.Rounded.Sort,
                            contentDescription = if (state.sortAscending) "نزولی" else "صعودی"
                        )
                    }
                }
            )
            Spacer(Modifier.height(6.dp))

            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                PaneButton(
                    text = "سرور",
                    icon = Icons.Rounded.Folder,
                    active = isRemote,
                    onClick = { viewModel.setPane(BrowserPane.REMOTE) },
                    modifier = Modifier.weight(1f)
                )
                PaneButton(
                    text = "حافظه محلی",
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
                            contentDescription = "پوشه بالاتر",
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
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(horizontal = 12.dp),
                        contentAlignment = Alignment.CenterStart
                    ) {
                        Text(
                            text = displayPath,
                            style = MaterialTheme.typography.bodySmall,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            AppTextField(
                value = state.search,
                onValueChange = { viewModel.setSearch(it) },
                label = "جستجو در این پوشه...",
                leadingIcon = Icons.Rounded.Search
            )
            Spacer(Modifier.height(8.dp))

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
                            Icon(Icons.Rounded.Close, contentDescription = "بستن", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }

            Box(modifier = Modifier.weight(1f)) {
                val hasItems = if (isRemote) state.visibleRemoteFiles.isNotEmpty() else state.visibleLocalFiles.isNotEmpty()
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
                                title = "مشکلی پیش آمد",
                                subtitle = state.error ?: "",
                                icon = Icons.Rounded.ErrorOutline
                            )
                            TextButton(onClick = { viewModel.refresh() }) { Text("تلاش مجدد") }
                        }
                    }
                    !hasItems -> {
                        EmptyState(
                            title = if (state.search.isBlank()) "این پوشه خالی است" else "نتیجه‌ای پیدا نشد",
                            subtitle = if (state.search.isBlank()) "با دکمه + پوشه یا فایل جدید بسازید یا فایل آپلود کنید."
                            else "عبارت جستجو را تغییر دهید.",
                            icon = Icons.Rounded.Folder
                        )
                    }
                    else -> {
                        LazyColumn(
                            modifier = Modifier.fillMaxSize(),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                            contentPadding = PaddingValues(bottom = 96.dp)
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
                                        subtitle = if (file.isDirectory) "پوشه" else "${Format.size(file.size)} • ${Format.date(file.modifiedAt)}",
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

        // Selection action bar
        if (state.selected.isNotEmpty()) {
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
                Column(modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            text = "${state.selected.size} مورد انتخاب شد",
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier
                                .weight(1f)
                                .padding(start = 6.dp)
                        )
                        TextButton(onClick = { viewModel.selectAll() }) { Text("انتخاب همه") }
                        IconButton(onClick = { viewModel.clearSelection() }) {
                            Icon(Icons.Rounded.Close, contentDescription = "لغو انتخاب")
                        }
                    }
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(2.dp)
                    ) {
                        if (isRemote) {
                            ActionButton(Icons.Rounded.Download, "دانلود") { viewModel.downloadSelected() }
                            ActionButton(Icons.Rounded.SwapHoriz, "انتقال") { viewModel.moveRemoteToLocal() }
                        } else {
                            ActionButton(Icons.Rounded.Upload, "آپلود") { viewModel.uploadSelected() }
                            ActionButton(Icons.Rounded.SwapHoriz, "انتقال") { viewModel.moveLocalToRemote() }
                            ActionButton(Icons.Rounded.Archive, "ZIP") { viewModel.zipSelectedLocal() }
                            if (state.selected.size == 1 &&
                                state.selected.first().lowercase().endsWith(".zip")
                            ) {
                                ActionButton(Icons.Rounded.FolderOpen, "استخراج") {
                                    viewModel.extractSelectedLocal()
                                }
                            }
                        }
                        if (state.selected.size == 1) {
                            ActionButton(Icons.Rounded.Edit, "تغییر نام") { dialog = BrowserDialog.RENAME }
                        }
                        if (isRemote) {
                            ActionButton(Icons.Rounded.Lock, "دسترسی") { dialog = BrowserDialog.CHMOD }
                        }
                        ActionButton(Icons.Rounded.Delete, "حذف", isError = true) {
                            dialog = BrowserDialog.DELETE
                        }
                    }
                }
            }
        }

        // FAB with menu
        Box(
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(end = 16.dp, bottom = if (state.selected.isNotEmpty()) 156.dp else 20.dp)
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
                    Icon(Icons.Rounded.Add, contentDescription = "افزودن", modifier = Modifier.size(28.dp))
                }
            }
            DropdownMenu(expanded = fabMenu, onDismissRequest = { fabMenu = false }) {
                DropdownMenuItem(
                    text = { Text("پوشه جدید") },
                    leadingIcon = { Icon(Icons.Rounded.Folder, contentDescription = null) },
                    onClick = {
                        fabMenu = false
                        dialog = BrowserDialog.NEW_FOLDER
                    }
                )
                DropdownMenuItem(
                    text = { Text("فایل جدید") },
                    leadingIcon = { Icon(Icons.Rounded.InsertDriveFile, contentDescription = null) },
                    onClick = {
                        fabMenu = false
                        dialog = BrowserDialog.NEW_FILE
                    }
                )
                if (isRemote) {
                    DropdownMenuItem(
                        text = { Text("بارگذاری از حافظه گوشی") },
                        leadingIcon = { Icon(Icons.Rounded.Upload, contentDescription = null) },
                        onClick = {
                            fabMenu = false
                            uploadLauncher.launch(arrayOf("*/*"))
                        }
                    )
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
            title = "پوشه جدید",
            label = "نام پوشه",
            initial = "",
            onDismiss = { dialog = null },
            onConfirm = {
                viewModel.createFolder(it)
                dialog = null
            }
        )
        BrowserDialog.NEW_FILE -> TextInputDialog(
            title = "فایل جدید",
            label = "نام فایل",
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
                title = "تغییر نام",
                label = "نام جدید",
                initial = originalName,
                onDismiss = { dialog = null },
                onConfirm = {
                    viewModel.renameSelected(it)
                    dialog = null
                }
            )
        }
        BrowserDialog.CHMOD -> TextInputDialog(
            title = "تغییر دسترسی‌ها",
            label = "کد دسترسی (مثلاً 755 یا 644)",
            initial = "755",
            onDismiss = { dialog = null },
            onConfirm = {
                viewModel.chmodSelected(it)
                dialog = null
            }
        )
        BrowserDialog.DELETE -> AlertDialog(
            onDismissRequest = { dialog = null },
            title = { Text("حذف موارد") },
            text = { Text("${state.selected.size} مورد انتخاب‌شده برای همیشه حذف شود؟") },
            confirmButton = {
                TextButton(onClick = {
                    viewModel.deleteSelected()
                    dialog = null
                }) {
                    Text("حذف", color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { dialog = null }) { Text("انصراف") }
            }
        )
        null -> Unit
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
                                Icon(Icons.Rounded.Close, contentDescription = "بستن")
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
                            text = preview.content.ifEmpty { "(فایل خالی است)" },
                            fontFamily = FontFamily.Monospace,
                            fontSize = 12.sp
                        )
                    }
                },
                confirmButton = {
                    TextButton(onClick = { viewModel.startEditing(preview) }) { Text("ویرایش") }
                },
                dismissButton = {
                    TextButton(onClick = { viewModel.dismissPreview() }) { Text("بستن") }
                }
            )
            is PreviewData.Media -> MediaPlayerDialog(
                preview = preview,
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
                            Icon(Icons.Rounded.Close, contentDescription = "بستن ویرایشگر")
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = editor.name,
                                style = MaterialTheme.typography.titleSmall,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                            Text(
                                text = if (editor.isRemote) "فایل روی سرور • ${editor.path}"
                                else "فایل محلی • ${editor.path}",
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
                            Text(if (editor.saving) "در حال ذخیره..." else "ذخیره")
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    AppTextField(
                        value = editor.content,
                        onValueChange = { viewModel.updateEditorContent(it) },
                        label = "محتوای فایل",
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
            1.dp,
            if (selected) MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)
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
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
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

@Composable
private fun ActionButton(
    icon: ImageVector,
    label: String,
    isError: Boolean = false,
    onClick: () -> Unit
) {
    val tint = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.primary
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        IconButton(onClick = onClick) {
            Icon(icon, contentDescription = label, tint = tint)
        }
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall,
            color = if (isError) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1
        )
    }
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
                Text("تأیید")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("انصراف") }
        }
    )
}

private fun remoteSubtitle(file: RemoteFile): String {
    val parts = ArrayList<String>()
    if (file.isDirectory) parts.add("پوشه") else parts.add(Format.size(file.size))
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

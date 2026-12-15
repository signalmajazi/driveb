package ir.driveb.app.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ir.driveb.app.App
import ir.driveb.app.data.remote.ConnectionManager
import ir.driveb.app.data.remote.RemoteClient
import ir.driveb.app.data.remote.RemotePaths
import ir.driveb.app.model.LocalFileItem
import ir.driveb.app.model.RemoteFile
import ir.driveb.app.model.ServerConfig
import ir.driveb.app.util.ArchiveManager
import ir.driveb.app.util.LocalStorage
import ir.driveb.app.util.isAudioFile
import ir.driveb.app.util.isImageFile
import ir.driveb.app.util.isTextFile
import ir.driveb.app.util.isVideoFile
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File

enum class BrowserPane { REMOTE, LOCAL }

sealed interface PreviewData {
    data class Text(
        val name: String,
        val content: String,
        val path: String = "",
        val isRemote: Boolean = false
    ) : PreviewData
    data class Image(val name: String, val file: File, val isLocal: Boolean) : PreviewData
    data class Media(val name: String, val file: File, val isVideo: Boolean) : PreviewData
}

data class EditorState(
    val name: String,
    val path: String,
    val content: String,
    val isRemote: Boolean,
    val saving: Boolean = false
)

data class BrowserUiState(
    val server: ServerConfig? = null,
    val pane: BrowserPane = BrowserPane.REMOTE,
    val remotePath: String = "/",
    val localPath: String = "",
    val localRoot: String = "",
    val remoteFiles: List<RemoteFile> = emptyList(),
    val localFiles: List<LocalFileItem> = emptyList(),
    val loading: Boolean = false,
    val busyText: String? = null,
    val error: String? = null,
    val selected: Set<String> = emptySet(),
    val search: String = "",
    val showHidden: Boolean = false,
    val sortAscending: Boolean = true,
    val message: String? = null,
    val preview: PreviewData? = null,
    val editor: EditorState? = null
) {
    val visibleRemoteFiles: List<RemoteFile>
        get() = remoteFiles.filter {
            (showHidden || !it.name.startsWith(".")) &&
                (search.isBlank() || it.name.contains(search, ignoreCase = true))
        }

    val visibleLocalFiles: List<LocalFileItem>
        get() = localFiles.filter {
            (showHidden || !it.name.startsWith(".")) &&
                (search.isBlank() || it.name.contains(search, ignoreCase = true))
        }
}

class BrowserViewModel(application: Application) : AndroidViewModel(application) {

    private val app = application as App
    private val repo = app.serverRepository
    private val settingsRepo = app.settingsRepository
    private val transferManager = app.transferManager

    private val _state = MutableStateFlow(BrowserUiState())
    val state: StateFlow<BrowserUiState> = _state.asStateFlow()

    private var serverId: Long = 0L
    private var initialized = false

    fun init(id: Long) {
        if (initialized && serverId == id) return
        serverId = id
        initialized = true
        viewModelScope.launch {
            val settings = settingsRepo.current()
            val localDir = LocalStorage.downloadDir(app)
            val server = repo.get(id)
            if (server == null) {
                _state.update { it.copy(error = "سرور پیدا نشد") }
                return@launch
            }
            _state.value = BrowserUiState(
                server = server,
                pane = BrowserPane.REMOTE,
                remotePath = server.initialPath.ifBlank { "/" },
                localPath = localDir.absolutePath,
                localRoot = localDir.absolutePath,
                showHidden = settings.showHidden,
                sortAscending = settings.sortAscending
            )
            loadLocalInternal()
            loadRemoteInternal(showBusy = true)
        }
    }

    private fun sortRemote(list: List<RemoteFile>, asc: Boolean): List<RemoteFile> {
        val nameCmp = if (asc) compareBy<RemoteFile> { it.name.lowercase() }
        else compareByDescending { it.name.lowercase() }
        return list.sortedWith(compareBy<RemoteFile> { if (it.isDirectory) 0 else 1 }.then(nameCmp))
    }

    private fun sortLocal(list: List<LocalFileItem>, asc: Boolean): List<LocalFileItem> {
        val nameCmp = if (asc) compareBy<LocalFileItem> { it.name.lowercase() }
        else compareByDescending { it.name.lowercase() }
        return list.sortedWith(compareBy<LocalFileItem> { if (it.isDirectory) 0 else 1 }.then(nameCmp))
    }

    fun refresh() {
        if (_state.value.pane == BrowserPane.REMOTE) loadRemote() else loadLocal()
    }

    fun loadRemote() {
        viewModelScope.launch { loadRemoteInternal(showBusy = true) }
    }

    private suspend fun loadRemoteInternal(showBusy: Boolean) {
        val server = _state.value.server ?: return
        if (showBusy) _state.update { it.copy(loading = true, error = null) }
        try {
            val files = withContext(Dispatchers.IO) {
                val client = ConnectionManager.getClient(server)
                val path = _state.value.remotePath.ifBlank { "/" }
                try {
                    client.list(path)
                } catch (first: Exception) {
                    val home = runCatching { client.currentDir() }.getOrDefault("/")
                    if (home != path) {
                        val fallback = client.list(home)
                        _state.update { s -> s.copy(remotePath = home) }
                        fallback
                    } else {
                        throw first
                    }
                }
            }
            val asc = _state.value.sortAscending
            _state.update {
                it.copy(
                    remoteFiles = sortRemote(files, asc),
                    loading = false,
                    error = null,
                    selected = emptySet()
                )
            }
            repo.touch(server.id)
        } catch (e: Exception) {
            _state.update {
                it.copy(
                    loading = false,
                    error = e.message ?: "خطا در دریافت لیست فایل‌ها",
                    selected = emptySet()
                )
            }
        }
    }

    fun loadLocal() {
        loadLocalInternal()
    }

    private fun loadLocalInternal() {
        val s = _state.value
        val dir = File(s.localPath)
        if (!dir.exists()) dir.mkdirs()
        val items = LocalStorage.list(dir, s.showHidden)
        _state.update {
            it.copy(
                localFiles = sortLocal(items, it.sortAscending),
                selected = emptySet()
            )
        }
    }

    fun setPane(pane: BrowserPane) {
        _state.update { it.copy(pane = pane, selected = emptySet(), search = "") }
    }

    fun setSearch(value: String) {
        _state.update { it.copy(search = value) }
    }

    fun toggleSort() {
        val next = !_state.value.sortAscending
        _state.update {
            it.copy(
                sortAscending = next,
                remoteFiles = sortRemote(it.remoteFiles, next),
                localFiles = sortLocal(it.localFiles, next)
            )
        }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null, error = null) }
    }

    fun dismissPreview() {
        _state.update { it.copy(preview = null) }
    }

    fun startEditing(preview: PreviewData.Text) {
        _state.update {
            it.copy(
                preview = null,
                editor = EditorState(
                    name = preview.name,
                    path = preview.path,
                    content = preview.content,
                    isRemote = preview.isRemote
                )
            )
        }
    }

    fun updateEditorContent(value: String) {
        _state.update { s ->
            val editor = s.editor ?: return@update s
            s.copy(editor = editor.copy(content = value))
        }
    }

    fun closeEditor() {
        _state.update { it.copy(editor = null) }
    }

    fun saveEditor() {
        val editor = _state.value.editor ?: return
        val server = _state.value.server ?: return
        if (editor.saving) return
        _state.update { s ->
            val current = s.editor ?: return@update s
            s.copy(editor = current.copy(saving = true))
        }
        viewModelScope.launch {
            try {
                withContext(Dispatchers.IO) {
                    if (editor.isRemote) {
                        ConnectionManager.getClient(server).writeText(editor.path, editor.content)
                    } else {
                        File(editor.path).writeText(editor.content)
                    }
                }
                _state.update { it.copy(editor = null, message = "فایل ذخیره شد") }
                if (editor.isRemote) loadRemoteInternal(showBusy = false) else loadLocalInternal()
            } catch (e: Exception) {
                _state.update { s ->
                    val current = s.editor ?: return@update s
                    s.copy(editor = current.copy(saving = false), message = e.message ?: "ذخیره فایل ناموفق بود")
                }
            }
        }
    }

    fun zipSelectedLocal() {
        val s = _state.value
        if (s.pane != BrowserPane.LOCAL) return
        val items = selectedLocal()
        if (items.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(busyText = "در حال ساخت فایل ZIP...") }
            try {
                val first = File(items.first().path)
                val targetDir = first.parentFile ?: File(s.localPath)
                val outFile = LocalStorage.uniqueFile(targetDir, "archive.zip")
                val count = withContext(Dispatchers.IO) {
                    ArchiveManager.zip(items.map { File(it.path) }, outFile)
                }
                _state.update {
                    it.copy(
                        busyText = null,
                        selected = emptySet(),
                        message = "$count فایل در ${outFile.name} فشرده شد"
                    )
                }
                loadLocalInternal()
            } catch (e: Exception) {
                _state.update { it.copy(busyText = null, message = e.message ?: "ساخت ZIP ناموفق بود") }
            }
        }
    }

    fun extractSelectedLocal() {
        val s = _state.value
        if (s.pane != BrowserPane.LOCAL) return
        val path = s.selected.firstOrNull() ?: return
        val item = s.localFiles.firstOrNull { it.path == path } ?: return
        if (item.isDirectory || !item.name.lowercase().endsWith(".zip")) {
            _state.update { it.copy(message = "فقط فایل‌های ZIP قابل استخراج هستند") }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busyText = "در حال استخراج ZIP...") }
            try {
                val source = File(item.path)
                val baseName = item.name.substring(0, item.name.length - 4).ifBlank { "archive" }
                val parent = source.parentFile ?: File(s.localPath)
                val targetDir = LocalStorage.uniqueFile(parent, baseName)
                val count = withContext(Dispatchers.IO) {
                    ArchiveManager.extract(source, targetDir)
                }
                _state.update {
                    it.copy(
                        busyText = null,
                        selected = emptySet(),
                        message = "$count فایل استخراج شد"
                    )
                }
                loadLocalInternal()
            } catch (e: Exception) {
                _state.update { it.copy(busyText = null, message = e.message ?: "استخراج ZIP ناموفق بود") }
            }
        }
    }

    fun openRemoteDir(dir: RemoteFile) {
        if (!dir.isDirectory) return
        _state.update { it.copy(remotePath = dir.path, search = "", selected = emptySet()) }
        loadRemote()
    }

    fun openLocalDir(dir: LocalFileItem) {
        if (!dir.isDirectory) return
        _state.update { it.copy(localPath = dir.path, search = "", selected = emptySet()) }
        loadLocalInternal()
    }

    fun goUp() {
        val s = _state.value
        if (s.pane == BrowserPane.REMOTE) {
            val parent = RemotePaths.parent(s.remotePath)
            if (parent != s.remotePath) {
                _state.update { it.copy(remotePath = parent, search = "", selected = emptySet()) }
                loadRemote()
            }
        } else {
            val current = File(s.localPath)
            val parent = current.parentFile
            if (parent != null && parent.absolutePath.length >= s.localRoot.length) {
                _state.update { it.copy(localPath = parent.absolutePath, search = "", selected = emptySet()) }
                loadLocalInternal()
            }
        }
    }

    fun jumpToRemote(path: String) {
        _state.update { it.copy(remotePath = path.ifBlank { "/" }, selected = emptySet()) }
        loadRemote()
    }

    fun jumpToLocal(path: String) {
        _state.update { it.copy(localPath = path, selected = emptySet()) }
        loadLocalInternal()
    }

    fun toggleSelection(path: String) {
        _state.update {
            val next = if (path in it.selected) it.selected - path else it.selected + path
            it.copy(selected = next)
        }
    }

    fun selectAll() {
        val s = _state.value
        val paths = if (s.pane == BrowserPane.REMOTE) {
            s.visibleRemoteFiles.map { it.path }
        } else {
            s.visibleLocalFiles.map { it.path }
        }
        _state.update { it.copy(selected = paths.toSet()) }
    }

    fun clearSelection() {
        _state.update { it.copy(selected = emptySet()) }
    }

    private fun selectedRemote(): List<RemoteFile> {
        val s = _state.value
        return s.remoteFiles.filter { it.path in s.selected }
    }

    private fun selectedLocal(): List<LocalFileItem> {
        val s = _state.value
        return s.localFiles.filter { it.path in s.selected }
    }

    fun previewRemote(file: RemoteFile) {
        if (file.isDirectory) return
        val server = _state.value.server ?: return
        viewModelScope.launch {
            _state.update { it.copy(busyText = "در حال آماده‌سازی پیش‌نمایش...") }
            try {
                val preview = withContext(Dispatchers.IO) {
                    val client = ConnectionManager.getClient(server)
                    when {
                        isImageFile(file.name) -> {
                            val dir = File(app.cacheDir, "preview").apply { mkdirs() }
                            val out = LocalStorage.uniqueFile(dir, file.name)
                            out.outputStream().use { stream -> client.download(file.path, stream) {} }
                            PreviewData.Image(file.name, out, false)
                        }
                        isVideoFile(file.name) || isAudioFile(file.name) -> {
                            val dir = File(app.cacheDir, "preview").apply { mkdirs() }
                            val out = LocalStorage.uniqueFile(dir, file.name)
                            out.outputStream().use { stream -> client.download(file.path, stream) {} }
                            PreviewData.Media(file.name, out, isVideoFile(file.name))
                        }
                        isTextFile(file.name) -> PreviewData.Text(
                            name = file.name,
                            content = client.readText(file.path),
                            path = file.path,
                            isRemote = true
                        )
                        else -> null
                    }
                }
                _state.update { it.copy(busyText = null, preview = preview) }
                if (preview == null) {
                    _state.update { it.copy(message = "پیش‌نمایش این نوع فایل پشتیبانی نمی‌شود") }
                }
            } catch (e: Exception) {
                _state.update { it.copy(busyText = null, message = e.message ?: "خطا در پیش‌نمایش") }
            }
        }
    }

    fun previewLocal(file: LocalFileItem) {
        if (file.isDirectory) return
        val f = File(file.path)
        when {
            isImageFile(file.name) -> _state.update { it.copy(preview = PreviewData.Image(file.name, f, true)) }
            isVideoFile(file.name) || isAudioFile(file.name) -> _state.update {
                it.copy(preview = PreviewData.Media(file.name, f, isVideoFile(file.name)))
            }
            isTextFile(file.name) -> viewModelScope.launch {
                val content = withContext(Dispatchers.IO) {
                    runCatching { f.readText().take(200_000) }.getOrDefault("")
                }
                _state.update {
                    it.copy(
                        preview = PreviewData.Text(
                            name = file.name,
                            content = content,
                            path = file.path,
                            isRemote = false
                        )
                    )
                }
            }
            else -> _state.update { it.copy(message = "پیش‌نمایش این نوع فایل پشتیبانی نمی‌شود") }
        }
    }

    fun downloadSelected() {
        val server = _state.value.server ?: return
        val files = selectedRemote()
        if (files.isEmpty()) return
        viewModelScope.launch {
            try {
                val targetDir = File(_state.value.localPath)
                if (!targetDir.exists()) targetDir.mkdirs()
                var count = 0
                for (file in files) {
                    if (file.isDirectory) {
                        count += enqueueDirectoryDownload(server, file, targetDir)
                    } else {
                        val target = LocalStorage.uniqueFile(targetDir, file.name)
                        transferManager.download(server, file.path, target)
                        count++
                    }
                }
                _state.update { it.copy(selected = emptySet(), message = "$count فایل به صف دانلود اضافه شد") }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: "خطا در دانلود") }
            }
        }
    }

    private suspend fun enqueueDirectoryDownload(
        server: ServerConfig,
        dir: RemoteFile,
        localParent: File
    ): Int {
        val client = withContext(Dispatchers.IO) { ConnectionManager.getClient(server) }
        val targetDir = File(localParent, dir.name).apply { mkdirs() }
        val children = withContext(Dispatchers.IO) { client.list(dir.path) }
        var count = 0
        for (child in children) {
            if (child.isDirectory) {
                count += enqueueDirectoryDownload(server, child, targetDir)
            } else {
                val target = LocalStorage.uniqueFile(targetDir, child.name)
                transferManager.download(server, child.path, target)
                count++
            }
        }
        return count
    }

    fun uploadSelected() {
        val server = _state.value.server ?: return
        val items = selectedLocal()
        if (items.isEmpty()) return
        val remoteTarget = _state.value.remotePath
        var count = 0
        for (item in items) {
            val f = File(item.path)
            if (f.isDirectory) {
                count += enqueueLocalDirectoryUpload(server, f, RemotePaths.join(remoteTarget, f.name))
            } else if (f.isFile) {
                transferManager.upload(server, f, remoteTarget)
                count++
            }
        }
        _state.update { it.copy(selected = emptySet(), message = "$count فایل به صف آپلود اضافه شد") }
    }

    private fun enqueueLocalDirectoryUpload(server: ServerConfig, dir: File, remoteDir: String): Int {
        var count = 0
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                count += enqueueLocalDirectoryUpload(
                    server,
                    child,
                    RemotePaths.join(remoteDir, child.name)
                )
            } else {
                transferManager.upload(server, child, remoteDir)
                count++
            }
        }
        return count
    }

    fun uploadExternalFiles(files: List<File>) {
        val server = _state.value.server ?: return
        if (files.isEmpty()) return
        val remoteTarget = _state.value.remotePath
        files.forEach { transferManager.upload(server, it, remoteTarget) }
        _state.update { it.copy(message = "${files.size} فایل به صف آپلود اضافه شد") }
    }

    fun deleteSelected() {
        val s = _state.value
        val server = s.server ?: return
        if (s.selected.isEmpty()) return
        if (s.pane == BrowserPane.REMOTE) {
            val paths = selectedRemote().map { it.path }
            viewModelScope.launch {
                _state.update { it.copy(loading = true) }
                try {
                    withContext(Dispatchers.IO) {
                        val client = ConnectionManager.getClient(server)
                        paths.forEach { client.delete(it) }
                    }
                    _state.update {
                        it.copy(loading = false, selected = emptySet(), message = "${paths.size} مورد حذف شد")
                    }
                    loadRemoteInternal(showBusy = false)
                } catch (e: Exception) {
                    _state.update { it.copy(loading = false, error = e.message ?: "خطا در حذف") }
                    loadRemoteInternal(showBusy = false)
                }
            }
        } else {
            val items = selectedLocal()
            viewModelScope.launch {
                withContext(Dispatchers.IO) {
                    items.forEach { LocalStorage.deleteRecursive(File(it.path)) }
                }
                _state.update {
                    it.copy(selected = emptySet(), message = "${items.size} مورد حذف شد")
                }
                loadLocalInternal()
            }
        }
    }

    fun renameSelected(newName: String) {
        val name = newName.trim()
        if (name.isEmpty() || name.contains('/')) return
        val s = _state.value
        val server = s.server ?: return
        val selectedPath = s.selected.firstOrNull() ?: return
        if (s.pane == BrowserPane.REMOTE) {
            val item = s.remoteFiles.firstOrNull { it.path == selectedPath } ?: return
            val newPath = RemotePaths.join(RemotePaths.parent(item.path), name)
            viewModelScope.launch {
                _state.update { it.copy(loading = true) }
                try {
                    withContext(Dispatchers.IO) {
                        ConnectionManager.getClient(server).rename(item.path, newPath)
                    }
                    _state.update {
                        it.copy(loading = false, selected = emptySet(), message = "تغییر نام انجام شد")
                    }
                    loadRemoteInternal(showBusy = false)
                } catch (e: Exception) {
                    _state.update { it.copy(loading = false, error = e.message ?: "خطا در تغییر نام") }
                }
            }
        } else {
            val item = s.localFiles.firstOrNull { it.path == selectedPath } ?: return
            val source = File(item.path)
            val target = File(source.parentFile, name)
            if (target.exists()) {
                _state.update { it.copy(message = "فایلی با این نام وجود دارد") }
                return
            }
            val ok = source.renameTo(target)
            _state.update {
                it.copy(
                    selected = emptySet(),
                    message = if (ok) "تغییر نام انجام شد" else "تغییر نام ناموفق بود"
                )
            }
            loadLocalInternal()
        }
    }

    fun createFolder(name: String) {
        val clean = name.trim()
        if (clean.isEmpty() || clean.contains('/')) return
        val s = _state.value
        val server = s.server ?: return
        if (s.pane == BrowserPane.REMOTE) {
            val path = RemotePaths.join(s.remotePath, clean)
            viewModelScope.launch {
                _state.update { it.copy(loading = true) }
                try {
                    withContext(Dispatchers.IO) { ConnectionManager.getClient(server).mkdir(path) }
                    _state.update { it.copy(loading = false, message = "پوشه ساخته شد") }
                    loadRemoteInternal(showBusy = false)
                } catch (e: Exception) {
                    _state.update { it.copy(loading = false, error = e.message ?: "خطا در ساخت پوشه") }
                }
            }
        } else {
            val ok = File(s.localPath, clean).mkdirs()
            _state.update { it.copy(message = if (ok) "پوشه ساخته شد" else "ساخت پوشه ناموفق بود") }
            loadLocalInternal()
        }
    }

    fun createFile(name: String) {
        val clean = name.trim()
        if (clean.isEmpty() || clean.contains('/')) return
        val s = _state.value
        val server = s.server ?: return
        if (s.pane == BrowserPane.REMOTE) {
            val path = RemotePaths.join(s.remotePath, clean)
            viewModelScope.launch {
                _state.update { it.copy(loading = true) }
                try {
                    withContext(Dispatchers.IO) {
                        ConnectionManager.getClient(server).writeText(path, "")
                    }
                    _state.update { it.copy(loading = false, message = "فایل ساخته شد") }
                    loadRemoteInternal(showBusy = false)
                } catch (e: Exception) {
                    _state.update { it.copy(loading = false, error = e.message ?: "خطا در ساخت فایل") }
                }
            }
        } else {
            val ok = runCatching { File(s.localPath, clean).createNewFile() }.getOrDefault(false)
            _state.update { it.copy(message = if (ok) "فایل ساخته شد" else "ساخت فایل ناموفق بود") }
            loadLocalInternal()
        }
    }

    fun chmodSelected(mode: String) {
        val s = _state.value
        val server = s.server ?: return
        if (s.pane != BrowserPane.REMOTE) return
        val items = selectedRemote()
        if (items.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(loading = true) }
            try {
                withContext(Dispatchers.IO) {
                    val client = ConnectionManager.getClient(server)
                    items.forEach { client.chmod(it.path, mode) }
                }
                _state.update {
                    it.copy(loading = false, selected = emptySet(), message = "دسترسی‌ها تغییر کرد")
                }
                loadRemoteInternal(showBusy = false)
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: "خطا در تغییر دسترسی") }
            }
        }
    }

    fun moveRemoteToLocal() {
        val s = _state.value
        val server = s.server ?: return
        val items = selectedRemote()
        if (items.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(busyText = "در حال انتقال به حافظه محلی...") }
            try {
                val targetDir = File(s.localPath).apply { mkdirs() }
                var count = 0
                withContext(Dispatchers.IO) {
                    val client = ConnectionManager.getClient(server)
                    for (item in items) {
                        if (item.isDirectory) {
                            val dest = File(targetDir, item.name).apply { mkdirs() }
                            count += moveRemoteDirToLocal(client, item, dest)
                        } else {
                            val dest = LocalStorage.uniqueFile(targetDir, item.name)
                            dest.outputStream().use { out -> client.download(item.path, out) {} }
                            client.delete(item.path)
                            count++
                        }
                    }
                }
                _state.update {
                    it.copy(busyText = null, selected = emptySet(), message = "$count مورد منتقل شد")
                }
                loadLocalInternal()
                loadRemoteInternal(showBusy = false)
            } catch (e: Exception) {
                _state.update { it.copy(busyText = null, error = e.message ?: "خطا در انتقال") }
                loadLocalInternal()
                loadRemoteInternal(showBusy = false)
            }
        }
    }

    private suspend fun moveRemoteDirToLocal(client: RemoteClient, dir: RemoteFile, dest: File): Int {
        var count = 0
        val children = client.list(dir.path)
        for (child in children) {
            if (child.isDirectory) {
                val sub = File(dest, child.name).apply { mkdirs() }
                count += moveRemoteDirToLocal(client, child, sub)
            } else {
                val out = LocalStorage.uniqueFile(dest, child.name)
                out.outputStream().use { stream -> client.download(child.path, stream) {} }
                client.delete(child.path)
                count++
            }
        }
        runCatching { client.delete(dir.path) }
        return count
    }

    fun moveLocalToRemote() {
        val s = _state.value
        val server = s.server ?: return
        val items = selectedLocal()
        if (items.isEmpty()) return
        val remoteTarget = s.remotePath
        viewModelScope.launch {
            _state.update { it.copy(busyText = "در حال انتقال به سرور...") }
            try {
                var count = 0
                withContext(Dispatchers.IO) {
                    val client = ConnectionManager.getClient(server)
                    for (item in items) {
                        val f = File(item.path)
                        if (f.isDirectory) {
                            count += moveLocalDirToRemote(
                                client,
                                f,
                                RemotePaths.join(remoteTarget, f.name)
                            )
                        } else if (f.isFile) {
                            val remotePath = RemotePaths.join(remoteTarget, f.name)
                            f.inputStream().use { input ->
                                client.upload(remotePath, input, f.length()) {}
                            }
                            f.delete()
                            count++
                        }
                    }
                }
                _state.update {
                    it.copy(busyText = null, selected = emptySet(), message = "$count مورد منتقل شد")
                }
                loadLocalInternal()
                loadRemoteInternal(showBusy = false)
            } catch (e: Exception) {
                _state.update { it.copy(busyText = null, error = e.message ?: "خطا در انتقال") }
                loadLocalInternal()
                loadRemoteInternal(showBusy = false)
            }
        }
    }

    private suspend fun moveLocalDirToRemote(client: RemoteClient, dir: File, remoteDir: String): Int {
        runCatching { client.mkdir(remoteDir) }
        var count = 0
        dir.listFiles()?.forEach { child ->
            if (child.isDirectory) {
                count += moveLocalDirToRemote(
                    client,
                    child,
                    RemotePaths.join(remoteDir, child.name)
                )
            } else if (child.isFile) {
                val remotePath = RemotePaths.join(remoteDir, child.name)
                child.inputStream().use { input ->
                    client.upload(remotePath, input, child.length()) {}
                }
                child.delete()
                count++
            }
        }
        dir.delete()
        return count
    }
}

package ir.driveb.app.ui.screens

import ir.driveb.app.i18n.trNumber
import ir.driveb.app.i18n.tr
import android.app.Application
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ir.driveb.app.App
import ir.driveb.app.data.remote.ConnectionManager
import ir.driveb.app.data.remote.RemoteClient
import ir.driveb.app.data.remote.RemotePaths
import ir.driveb.app.model.LocalFileItem
import ir.driveb.app.model.RemoteFile
import ir.driveb.app.model.ServerConfig
import ir.driveb.app.tools.DocumentText
import ir.driveb.app.tools.FileCrypto
import ir.driveb.app.tools.RecentFile
import ir.driveb.app.tools.StreamProxy
import ir.driveb.app.tools.ToolSettings
import ir.driveb.app.util.ArchiveManager
import ir.driveb.app.util.DirectoryCache
import ir.driveb.app.util.Format
import ir.driveb.app.util.HashUtil
import ir.driveb.app.util.LocalStorage
import ir.driveb.app.util.PublicLinks
import ir.driveb.app.util.isArchiveFile
import ir.driveb.app.util.isAudioFile
import ir.driveb.app.util.isDocumentFile
import ir.driveb.app.util.isImageFile
import ir.driveb.app.util.isPdfFile
import ir.driveb.app.util.isTextFile
import ir.driveb.app.util.isVideoFile
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.OutputStream
import java.security.DigestOutputStream
import java.security.MessageDigest

enum class BrowserPane { REMOTE, LOCAL }

enum class SortField(private val labelEn: String, private val labelFa: String) {
    NAME("Name", "نام"),
    SIZE("Size", "حجم"),
    DATE("Date", "تاریخ"),
    TYPE("Type", "نوع");

    val label: String get() = tr(labelEn, labelFa)
}

sealed interface PreviewData {
    data class Text(
        val name: String,
        val content: String,
        val path: String = "",
        val isRemote: Boolean = false
    ) : PreviewData
    data class Image(val name: String, val file: File, val isLocal: Boolean) : PreviewData
    data class Media(val name: String, val file: File, val isVideo: Boolean) : PreviewData
    data class Stream(val name: String, val url: String, val isVideo: Boolean) : PreviewData
    data class Pdf(val name: String, val file: File) : PreviewData
}

data class EditorState(
    val name: String,
    val path: String,
    val content: String,
    val isRemote: Boolean,
    val saving: Boolean = false
)

data class LinkInfo(val name: String, val urls: List<String>)

data class FileProperties(
    val name: String,
    val path: String,
    val isRemote: Boolean,
    val isDirectory: Boolean,
    val size: Long,
    val modifiedAt: Long,
    val permissions: String? = null,
    val publicUrl: String? = null,
    val totalSize: Long? = null,
    val hash: String? = null,
    val hashing: Boolean = false,
    val extension: String? = null,
    val serverLabel: String? = null,
    val isSymlink: Boolean = false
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
    val sortBy: SortField = SortField.NAME,
    val showGrid: Boolean = false,
    val message: String? = null,
    val preview: PreviewData? = null,
    val editor: EditorState? = null,
    val linkInfo: LinkInfo? = null,
    val properties: FileProperties? = null,
    val bookmarks: List<String> = emptyList(),
    val searchResults: List<RemoteFile>? = null,
    val searching: Boolean = false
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
    private var rememberLastPath = false

    /**
     * In-memory directory cache. Navigating back to a folder shows the cached
     * listing instantly while a fresh listing is fetched in the background.
     */
    private val remoteCache = DirectoryCache()

    fun init(id: Long) {
        if (initialized && serverId == id) return
        serverId = id
        initialized = true
        viewModelScope.launch {
            try {
                val settings = settingsRepo.current()
                val localDir = withContext(Dispatchers.IO) { LocalStorage.downloadDir(app) }
                val server = repo.get(id)
                if (server == null) {
                    _state.update { it.copy(error = tr("Server not found", "سرور پیدا نشد")) }
                    return@launch
                }
                val bookmarks = runCatching { settingsRepo.bookmarks()[id] ?: emptyList() }.getOrDefault(emptyList())
                rememberLastPath = settings.rememberLastPath
                val restoredPath = if (settings.rememberLastPath) {
                    runCatching { settingsRepo.lastPaths()[id] }.getOrNull()
                } else null
                _state.value = BrowserUiState(
                    server = server,
                    pane = BrowserPane.REMOTE,
                    remotePath = restoredPath?.takeIf { it.isNotBlank() } ?: server.initialPath.ifBlank { "/" },
                    localPath = localDir.absolutePath,
                    localRoot = localDir.absolutePath,
                    showHidden = settings.showHidden,
                    sortAscending = settings.sortAscending,
                    showGrid = settings.gridView,
                    bookmarks = bookmarks
                )
                loadLocalInternal()
                loadRemoteInternal(showBusy = true)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(error = e.message ?: tr("Could not open the server", "خطا در باز کردن سرور")) }
            }
        }
    }

    // ---------- Sorting ----------

    private fun remoteComparator(field: SortField, asc: Boolean): Comparator<RemoteFile> {
        val primary = when (field) {
            SortField.NAME -> compareBy<RemoteFile> { it.name.lowercase() }
            SortField.SIZE -> compareBy<RemoteFile> { it.size }
            SortField.DATE -> compareBy<RemoteFile> { it.modifiedAt }
            SortField.TYPE -> compareBy<RemoteFile> {
                if (it.isDirectory) "" else it.name.substringAfterLast('.', "").lowercase()
            }
        }.let { if (asc) it else it.reversed() }
        return compareBy<RemoteFile> { if (it.isDirectory) 0 else 1 }
            .then(primary)
            .thenBy { it.name.lowercase() }
    }

    private fun localComparator(field: SortField, asc: Boolean): Comparator<LocalFileItem> {
        val primary = when (field) {
            SortField.NAME -> compareBy<LocalFileItem> { it.name.lowercase() }
            SortField.SIZE -> compareBy<LocalFileItem> { it.size }
            SortField.DATE -> compareBy<LocalFileItem> { it.modifiedAt }
            SortField.TYPE -> compareBy<LocalFileItem> {
                if (it.isDirectory) "" else it.name.substringAfterLast('.', "").lowercase()
            }
        }.let { if (asc) it else it.reversed() }
        return compareBy<LocalFileItem> { if (it.isDirectory) 0 else 1 }
            .then(primary)
            .thenBy { it.name.lowercase() }
    }

    private fun sortRemote(list: List<RemoteFile>, field: SortField, asc: Boolean): List<RemoteFile> =
        list.sortedWith(remoteComparator(field, asc))

    private fun sortLocal(list: List<LocalFileItem>, field: SortField, asc: Boolean): List<LocalFileItem> =
        list.sortedWith(localComparator(field, asc))

    fun setSort(field: SortField) {
        val s = _state.value
        val asc = if (s.sortBy == field) !s.sortAscending else true
        _state.update {
            it.copy(
                sortBy = field,
                sortAscending = asc,
                remoteFiles = sortRemote(it.remoteFiles, field, asc),
                localFiles = sortLocal(it.localFiles, field, asc)
            )
        }
        viewModelScope.launch {
            try {
                settingsRepo.update { it.copy(sortAscending = asc) }
            } catch (e: Exception) {
                // Preferences failure must not crash the browser.
            }
        }
    }

    fun toggleGrid() {
        val next = !_state.value.showGrid
        _state.update { it.copy(showGrid = next) }
        viewModelScope.launch {
            try {
                settingsRepo.update { it.copy(gridView = next) }
            } catch (e: Exception) {
                // Preferences failure must not crash the browser.
            }
        }
    }

    // ---------- Loading ----------

    fun refresh() {
        if (_state.value.pane == BrowserPane.REMOTE) loadRemote() else loadLocal()
    }

    fun loadRemote() {
        viewModelScope.launch { loadRemoteInternal(showBusy = true) }
    }

    private suspend fun fetchRemoteList(server: ServerConfig, path: String): Pair<String, List<RemoteFile>> {
        return try {
            listRemoteWithFallback(server, path)
        } catch (e: CancellationException) {
            throw e
        } catch (e: java.io.IOException) {
            // Stale connection (timeout / reset): reconnect once and retry.
            runCatching { ConnectionManager.disconnect(server.id) }
            listRemoteWithFallback(server, path)
        }
    }

    private suspend fun listRemoteWithFallback(
        server: ServerConfig,
        path: String
    ): Pair<String, List<RemoteFile>> = withContext(Dispatchers.IO) {
        val client = ConnectionManager.getClient(server)
        try {
            path to client.list(path)
        } catch (first: Exception) {
            if (first is CancellationException) throw first
            val home = runCatching { client.currentDir() }.getOrDefault("/")
            if (home != path && home.isNotBlank()) {
                home to client.list(home)
            } else {
                throw first
            }
        }
    }

    private suspend fun loadRemoteInternal(showBusy: Boolean) {
        val server = _state.value.server ?: return
        val path = _state.value.remotePath.ifBlank { "/" }
        val cached = remoteCache[path]
        if (cached != null) {
            // Show cached listing immediately, then refresh in the background.
            _state.update { s ->
                s.copy(
                    loading = true,
                    error = null,
                    remoteFiles = sortRemote(cached, s.sortBy, s.sortAscending)
                )
            }
        } else if (showBusy) {
            _state.update { it.copy(loading = true, error = null) }
        }
        try {
            val (actualPath, files) = fetchRemoteList(server, path)
            remoteCache[actualPath] = files
            _state.update { s ->
                s.copy(
                    remotePath = actualPath,
                    remoteFiles = sortRemote(files, s.sortBy, s.sortAscending),
                    loading = false,
                    error = null,
                    selected = emptySet()
                )
            }
            repo.touch(server.id)
            if (rememberLastPath) {
                runCatching { settingsRepo.saveLastPath(server.id, actualPath) }
            }
        } catch (e: CancellationException) {
            _state.update { it.copy(loading = false) }
            throw e
        } catch (e: Exception) {
            val fallback = remoteCache[path]
            _state.update {
                it.copy(
                    loading = false,
                    error = e.message ?: tr("Could not load the file list", "خطا در دریافت لیست فایل‌ها"),
                    remoteFiles = fallback?.let { c -> sortRemote(c, it.sortBy, it.sortAscending) } ?: it.remoteFiles,
                    selected = emptySet()
                )
            }
        }
    }

    fun loadLocal() {
        loadLocalInternal()
    }

    private fun loadLocalInternal() {
        val snapshot = _state.value
        // Folder listing touches the disk, so keep it off the main thread.
        viewModelScope.launch {
            val items = withContext(Dispatchers.IO) {
                runCatching {
                    val dir = File(snapshot.localPath)
                    if (!dir.exists()) dir.mkdirs()
                    LocalStorage.list(dir, snapshot.showHidden)
                }.getOrDefault(emptyList())
            }
            _state.update {
                it.copy(
                    localFiles = sortLocal(items, it.sortBy, it.sortAscending),
                    selected = emptySet()
                )
            }
        }
    }

    fun setPane(pane: BrowserPane) {
        _state.update { it.copy(pane = pane, selected = emptySet(), search = "", searchResults = null) }
    }

    fun setSearch(value: String) {
        _state.update {
            it.copy(
                search = value,
                searchResults = if (value.isBlank()) null else it.searchResults
            )
        }
    }

    fun clearMessage() {
        _state.update { it.copy(message = null, error = null) }
    }

    fun dismissPreview() {
        val current = _state.value.preview
        if (current is PreviewData.Stream) runCatching { StreamProxy.release(app, current.url) }
        _state.update { it.copy(preview = null) }
    }

    fun dismissLinkInfo() {
        _state.update { it.copy(linkInfo = null) }
    }

    fun dismissProperties() {
        _state.update { it.copy(properties = null) }
    }

    // ---------- Clipboard / links / properties ----------

    fun copyText(text: String, label: String, doneMessage: String) {
        runCatching {
            val cm = app.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            cm.setPrimaryClip(ClipData.newPlainText(label, text))
        }
        _state.update { it.copy(message = doneMessage) }
    }

    fun copyLinkSelected() {
        val s = _state.value
        val server = s.server ?: return
        if (s.pane != BrowserPane.REMOTE) {
            _state.update { it.copy(message = tr("Link copying is only available for files on the server", "کپی لینک فقط برای فایل‌های روی سرور است")) }
            return
        }
        val items = selectedRemote()
        if (items.isEmpty()) return
        val urls = items.map { PublicLinks.urlFor(server, it.path) }
        _state.update {
            it.copy(linkInfo = LinkInfo(name = if (items.size == 1) items.first().name else tr("${items.size} files", "${trNumber(items.size)} فایل"), urls = urls))
        }
    }

    fun copyLink(file: RemoteFile) {
        val server = _state.value.server ?: return
        val url = PublicLinks.urlFor(server, file.path)
        _state.update {
            it.copy(linkInfo = LinkInfo(name = file.name, urls = listOf(url)))
        }
    }

    fun copySelectedPath() {
        val s = _state.value
        val items = if (s.pane == BrowserPane.REMOTE) selectedRemote() else selectedLocal()
        if (items.isEmpty()) return
        val text = items.joinToString("\n") { item ->
            if (s.pane == BrowserPane.REMOTE) {
                (item as RemoteFile).path
            } else {
                (item as LocalFileItem).path
            }
        }
        copyText(text, tr("File path", "مسیر فایل"), tr("File path copied", "مسیر فایل کپی شد"))
    }

    fun showProperties() {
        val s = _state.value
        val path = s.selected.singleOrNull() ?: return
        if (s.pane == BrowserPane.REMOTE) {
            val f = s.remoteFiles.firstOrNull { it.path == path } ?: return
            val server = s.server ?: return
            _state.update {
                it.copy(
                    properties = FileProperties(
                        name = f.name,
                        path = f.path,
                        isRemote = true,
                        isDirectory = f.isDirectory,
                        size = f.size,
                        modifiedAt = f.modifiedAt,
                        permissions = f.permissions,
                        publicUrl = PublicLinks.urlFor(server, f.path),
                        extension = f.name.substringAfterLast('.', "").lowercase().takeIf { it.isNotBlank() },
                        serverLabel = "${server.name.ifBlank { server.host }} (${server.host}:${server.port} • ${server.protocol.label})",
                        isSymlink = f.isSymlink
                    )
                )
            }
        } else {
            val f = s.localFiles.firstOrNull { it.path == path } ?: return
            _state.update {
                it.copy(
                    properties = FileProperties(
                        name = f.name,
                        path = f.path,
                        isRemote = false,
                        isDirectory = f.isDirectory,
                        size = f.size,
                        modifiedAt = f.modifiedAt,
                        extension = f.name.substringAfterLast('.', "").lowercase().takeIf { it.isNotBlank() }
                    )
                )
            }
        }
    }

    fun computePropertiesHash() {
        val props = _state.value.properties ?: return
        val server = _state.value.server
        if (props.isDirectory || props.hashing) return
        _state.update { it.copy(properties = props.copy(hashing = true, hash = null)) }
        viewModelScope.launch {
            try {
                val hash = withContext(Dispatchers.IO) {
                    if (props.isRemote && server != null) {
                        val digest = MessageDigest.getInstance("SHA-256")
                        val sink = object : OutputStream() {
                            override fun write(b: Int) = Unit
                            override fun write(b: ByteArray, off: Int, len: Int) = Unit
                        }
                        val digestOut = DigestOutputStream(sink, digest)
                        ConnectionManager.getClient(server).download(props.path, digestOut, {})
                        digestOut.flush()
                        HashUtil.hex(digest.digest())
                    } else {
                        HashUtil.sha256(File(props.path))
                    }
                }
                _state.update { st ->
                    val current = st.properties
                    if (current != null && current.path == props.path) {
                        st.copy(properties = current.copy(hashing = false, hash = hash))
                    } else {
                        st
                    }
                }
            } catch (e: Exception) {
                _state.update { st ->
                    val current = st.properties
                    if (current != null && current.path == props.path) {
                        st.copy(properties = current.copy(hashing = false))
                    } else {
                        st
                    }
                }
                _state.update { it.copy(message = e.message ?: tr("Hash calculation failed", "محاسبه هش ناموفق بود")) }
            }
        }
    }

    fun calculateSelectedSize() {
        val s = _state.value
        val server = s.server ?: return
        val remoteItems = selectedRemote()
        val localItems = selectedLocal()
        if (s.pane == BrowserPane.REMOTE && remoteItems.isEmpty()) return
        if (s.pane == BrowserPane.LOCAL && localItems.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(busyText = tr("Calculating size...", "در حال محاسبه حجم...")) }
            try {
                val total = withContext(Dispatchers.IO) {
                    if (s.pane == BrowserPane.REMOTE) {
                        val client = ConnectionManager.getClient(server)
                        var sum = 0L
                        val queue = ArrayDeque<String>()
                        var visited = 0
                        for (item in remoteItems) {
                            if (item.isDirectory) queue.add(item.path) else sum += item.size
                        }
                        while (queue.isNotEmpty() && visited < 2000) {
                            val dir = queue.removeFirst()
                            visited++
                            val children = runCatching { client.list(dir) }.getOrNull() ?: continue
                            for (child in children) {
                                if (child.isDirectory) {
                                    if (!child.isSymlink) queue.add(child.path)
                                } else {
                                    sum += child.size
                                }
                            }
                        }
                        sum
                    } else {
                        localItems.sumOf { item ->
                            val f = File(item.path)
                            if (f.isDirectory) f.walkTopDown().filter { it.isFile }.sumOf { it.length() } else f.length()
                        }
                    }
                }
                _state.update {
                    it.copy(busyText = null, message = tr("Total size: ${Format.size(total)}", "حجم کل: ${Format.size(total)}"))
                }
            } catch (e: Exception) {
                _state.update { it.copy(busyText = null, message = e.message ?: tr("Size calculation failed", "محاسبه حجم ناموفق بود")) }
            }
        }
    }

    // ---------- Bookmarks ----------

    fun toggleBookmarkCurrent() {
        val s = _state.value
        if (s.pane != BrowserPane.REMOTE) {
            _state.update { it.copy(message = tr("Bookmarks are only for server folders", "بوک‌مارک فقط برای پوشه‌های سرور است")) }
            return
        }
        val path = s.remotePath.ifBlank { "/" }
        viewModelScope.launch {
            val added = try {
                settingsRepo.toggleBookmark(serverId, path)
            } catch (e: Exception) {
                false
            }
            val list = try {
                settingsRepo.bookmarks()[serverId] ?: emptyList()
            } catch (e: Exception) {
                _state.value.bookmarks
            }
            _state.update {
                it.copy(
                    bookmarks = list,
                    message = if (added) tr("Folder added to bookmarks", "پوشه به بوک‌مارک‌ها اضافه شد") else tr("Removed from bookmarks", "از بوک‌مارک‌ها حذف شد")
                )
            }
        }
    }

    fun removeBookmark(path: String) {
        viewModelScope.launch {
            try {
                settingsRepo.removeBookmark(serverId, path)
            } catch (e: Exception) {
                // Ignore storage failure.
            }
            val list = try {
                settingsRepo.bookmarks()[serverId] ?: emptyList()
            } catch (e: Exception) {
                _state.value.bookmarks
            }
            _state.update { it.copy(bookmarks = list, message = tr("Bookmark removed", "بوک‌مارک حذف شد")) }
        }
    }

    fun jumpToBookmark(path: String) {
        setPane(BrowserPane.REMOTE)
        jumpToRemote(path)
    }

    // ---------- Deep remote search ----------

    fun searchRemoteRecursive() {
        val s = _state.value
        val server = s.server ?: return
        val query = s.search.trim()
        if (s.pane != BrowserPane.REMOTE || query.isEmpty() || s.searching) return
        viewModelScope.launch {
            _state.update { it.copy(searching = true, searchResults = null) }
            try {
                val results = withContext(Dispatchers.IO) {
                    val client = ConnectionManager.getClient(server)
                    val found = ArrayList<RemoteFile>()
                    val queue = ArrayDeque<String>()
                    queue.add(s.remotePath.ifBlank { "/" })
                    var visited = 0
                    val maxDirs = 500
                    while (queue.isNotEmpty() && visited < maxDirs && found.size < 300) {
                        val dir = queue.removeFirst()
                        visited++
                        val children = runCatching { client.list(dir) }.getOrNull() ?: continue
                        for (child in children) {
                            if (child.name.contains(query, ignoreCase = true)) found.add(child)
                            if (child.isDirectory && !child.isSymlink) queue.add(child.path)
                        }
                    }
                    found.sortedWith(
                        compareBy<RemoteFile> { if (it.isDirectory) 0 else 1 }.thenBy { it.name.lowercase() }
                    )
                }
                _state.update {
                    it.copy(
                        searching = false,
                        searchResults = results,
                        message = if (results.isEmpty()) tr("No results found in subfolders", "نتیجه‌ای در پوشه‌های زیرین پیدا نشد")
                        else tr("${results.size} results found in subfolders", "${trNumber(results.size)} نتیجه در پوشه‌های زیرین پیدا شد")
                    )
                }
            } catch (e: CancellationException) {
                _state.update { it.copy(searching = false) }
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(searching = false, message = e.message ?: tr("Search failed", "جستجو ناموفق بود")) }
            }
        }
    }

    fun clearSearchResults() {
        _state.update { it.copy(searchResults = null) }
    }

    fun openSearchResult(file: RemoteFile) {
        if (file.isDirectory) {
            _state.update { it.copy(searchResults = null, search = "", remotePath = file.path) }
            loadRemote()
        } else {
            val parent = RemotePaths.parent(file.path)
            _state.update {
                it.copy(searchResults = null, search = file.name, remotePath = parent)
            }
            loadRemote()
        }
    }

    fun openSearchResultFolder(file: RemoteFile) {
        _state.update { it.copy(searchResults = null, search = "", remotePath = RemotePaths.parent(file.path)) }
        loadRemote()
    }

    // ---------- Editor ----------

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
                remoteCache.clear()
                _state.update { it.copy(editor = null, message = tr("File saved", "فایل ذخیره شد")) }
                if (editor.isRemote) loadRemoteInternal(showBusy = false) else loadLocalInternal()
            } catch (e: Exception) {
                _state.update { s ->
                    val current = s.editor ?: return@update s
                    s.copy(editor = current.copy(saving = false), message = e.message ?: tr("Saving the file failed", "ذخیره فایل ناموفق بود"))
                }
            }
        }
    }

    // ---------- Archive ----------

    fun zipSelectedLocal() {
        val s = _state.value
        if (s.pane != BrowserPane.LOCAL) return
        val items = selectedLocal()
        if (items.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(busyText = tr("Creating ZIP...", "در حال ساخت فایل ZIP...")) }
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
                        message = tr("$count files compressed into ${outFile.name}", "${trNumber(count)} فایل در ${outFile.name} فشرده شد")
                    )
                }
                loadLocalInternal()
            } catch (e: Exception) {
                _state.update { it.copy(busyText = null, message = e.message ?: tr("Creating the ZIP failed", "ساخت ZIP ناموفق بود")) }
            }
        }
    }

    fun extractSelectedLocal() {
        val s = _state.value
        if (s.pane != BrowserPane.LOCAL) return
        val path = s.selected.firstOrNull() ?: return
        val item = s.localFiles.firstOrNull { it.path == path } ?: return
        if (item.isDirectory || !item.name.lowercase().endsWith(".zip")) {
            _state.update { it.copy(message = tr("Only ZIP files can be extracted", "فقط فایل‌های ZIP قابل استخراج هستند")) }
            return
        }
        viewModelScope.launch {
            _state.update { it.copy(busyText = tr("Extracting ZIP...", "در حال استخراج ZIP...")) }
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
                        message = tr("$count files extracted", "${trNumber(count)} فایل استخراج شد")
                    )
                }
                loadLocalInternal()
            } catch (e: Exception) {
                _state.update { it.copy(busyText = null, message = e.message ?: tr("Extracting the ZIP failed", "استخراج ZIP ناموفق بود")) }
            }
        }
    }

    // ---------- Server-side archive (SSH / SFTP) ----------

    private fun extensionFor(format: String): String = when (format) {
        "zip" -> "zip"
        "tar" -> "tar"
        else -> "tar.gz"
    }

    fun archiveRemoteSelected(format: String) {
        val s = _state.value
        val server = s.server ?: return
        if (s.pane != BrowserPane.REMOTE) return
        if (server.protocol != ir.driveb.app.model.ProtocolType.SFTP) {
            _state.update {
                it.copy(message = tr(
                    "Server-side archives need an SFTP (SSH) server",
                    "ساخت آرشیو روی سرور به اتصال SFTP (SSH) نیاز دارد"
                ))
            }
            return
        }
        val items = selectedRemote()
        if (items.isEmpty()) return
        val stamp = java.text.SimpleDateFormat("yyyyMMdd-HHmm", java.util.Locale.US).format(java.util.Date())
        val outName = "archive-$stamp"
        val cmd = ir.driveb.app.vps.ServerOpsCommands.archiveCreate(
            dir = s.remotePath.ifBlank { "/" },
            names = items.map { it.name },
            outName = outName,
            format = format,
            useSudo = false
        )
        viewModelScope.launch {
            _state.update { it.copy(busyText = tr("Compressing on server...", "در حال فشرده‌سازی روی سرور...")) }
            try {
                val res = withContext(Dispatchers.IO) {
                    ir.driveb.app.vps.SshManager.exec(server, cmd, 90_000)
                }
                remoteCache.clear()
                val fileName = "$outName.${extensionFor(format)}"
                val msg = if (res.ok) {
                    tr("Archive created on server: $fileName", "آرشیو روی سرور ساخته شد: $fileName")
                } else {
                    res.text.take(300).ifBlank { tr("Creating the archive failed", "ساخت آرشیو ناموفق بود") }
                }
                _state.update { it.copy(busyText = null, selected = emptySet(), message = msg) }
                loadRemoteInternal(showBusy = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(busyText = null, message = e.message ?: tr("Creating the archive failed", "ساخت آرشیو ناموفق بود"))
                }
            }
        }
    }

    fun extractRemoteSelected() {
        val s = _state.value
        val server = s.server ?: return
        if (s.pane != BrowserPane.REMOTE) return
        if (server.protocol != ir.driveb.app.model.ProtocolType.SFTP) {
            _state.update {
                it.copy(message = tr(
                    "Extracting on server needs an SFTP (SSH) server",
                    "استخراج روی سرور به اتصال SFTP (SSH) نیاز دارد"
                ))
            }
            return
        }
        val path = s.selected.firstOrNull() ?: return
        val item = s.remoteFiles.firstOrNull { it.path == path } ?: return
        if (item.isDirectory) return
        val lower = item.name.lowercase()
        val archive = listOf(".zip", ".tar.gz", ".tgz", ".tar.bz2", ".tbz2", ".tar.xz", ".txz", ".tar")
            .any { lower.endsWith(it) }
        if (!archive) {
            _state.update { it.copy(message = tr("This file is not an archive", "این فایل آرشیو نیست")) }
            return
        }
        val cmd = ir.driveb.app.vps.ServerOpsCommands.archiveExtract(item.path, useSudo = false)
        viewModelScope.launch {
            _state.update { it.copy(busyText = tr("Extracting on server...", "در حال استخراج روی سرور...")) }
            try {
                val res = withContext(Dispatchers.IO) {
                    ir.driveb.app.vps.SshManager.exec(server, cmd, 90_000)
                }
                remoteCache.clear()
                val msg = if (res.ok) {
                    tr("Extracted on server", "روی سرور استخراج شد")
                } else {
                    res.text.take(300).ifBlank { tr("Extracting the archive failed", "استخراج آرشیو ناموفق بود") }
                }
                _state.update { it.copy(busyText = null, selected = emptySet(), message = msg) }
                loadRemoteInternal(showBusy = false)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update {
                    it.copy(busyText = null, message = e.message ?: tr("Extracting the archive failed", "استخراج آرشیو ناموفق بود"))
                }
            }
        }
    }

    fun showArchiveList() {
        val s = _state.value
        val server = s.server ?: return
        if (s.pane != BrowserPane.REMOTE) return
        if (server.protocol != ir.driveb.app.model.ProtocolType.SFTP) {
            _state.update {
                it.copy(message = tr(
                    "Listing archive contents needs an SFTP (SSH) server",
                    "دیدن محتوای آرشیو به اتصال SFTP (SSH) نیاز دارد"
                ))
            }
            return
        }
        val path = s.selected.firstOrNull() ?: return
        val item = s.remoteFiles.firstOrNull { it.path == path } ?: return
        if (item.isDirectory) return
        val cmd = ir.driveb.app.vps.ServerOpsCommands.archiveList(item.path)
        viewModelScope.launch {
            _state.update { it.copy(busyText = tr("Reading archive...", "در حال خواندن آرشیو...")) }
            try {
                val res = withContext(Dispatchers.IO) {
                    ir.driveb.app.vps.SshManager.exec(server, cmd, 45_000)
                }
                _state.update { it.copy(busyText = null, message = res.text.take(500).ifBlank { tr("The archive is empty", "آرشیو خالی است") }) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                _state.update { it.copy(busyText = null, message = e.message ?: tr("Reading the archive failed", "خواندن آرشیو ناموفق بود")) }
            }
        }
    }

    // ---------- Navigation ----------

    fun openRemoteDir(dir: RemoteFile) {
        if (!dir.isDirectory) return
        _state.update { it.copy(remotePath = dir.path, search = "", selected = emptySet(), searchResults = null) }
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
                _state.update { it.copy(remotePath = parent, search = "", selected = emptySet(), searchResults = null) }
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
        _state.update { it.copy(remotePath = path.ifBlank { "/" }, selected = emptySet(), searchResults = null) }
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
            (s.searchResults ?: s.visibleRemoteFiles).map { it.path }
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
        return (s.searchResults ?: s.remoteFiles).filter { it.path in s.selected }
    }

    private fun selectedLocal(): List<LocalFileItem> {
        val s = _state.value
        return s.localFiles.filter { it.path in s.selected }
    }

    // ---------- Preview ----------

    fun previewRemote(file: RemoteFile) {
        if (file.isDirectory) return
        val server = _state.value.server ?: return
        viewModelScope.launch {
            _state.update { it.copy(busyText = tr("Preparing preview...", "در حال آماده‌سازی پیش‌نمایش...")) }
            runCatching {
                ToolSettings.touchRecent(
                    app,
                    RecentFile(
                        serverId = server.id,
                        serverName = server.name.ifBlank { server.host },
                        path = file.path,
                        name = file.name,
                        time = System.currentTimeMillis()
                    )
                )
            }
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
                            // Stream directly through the loopback proxy instead of downloading first.
                            val url = runCatching {
                                StreamProxy.register(app, server.id, file.path, file.name, file.size)
                            }.getOrNull()
                            if (url != null) {
                                PreviewData.Stream(file.name, url, isVideoFile(file.name))
                            } else {
                                val dir = File(app.cacheDir, "preview").apply { mkdirs() }
                                val out = LocalStorage.uniqueFile(dir, file.name)
                                out.outputStream().use { stream -> client.download(file.path, stream) {} }
                                PreviewData.Media(file.name, out, isVideoFile(file.name))
                            }
                        }
                        isPdfFile(file.name) -> {
                            val dir = File(app.cacheDir, "preview").apply { mkdirs() }
                            val out = LocalStorage.uniqueFile(dir, file.name)
                            out.outputStream().use { stream -> client.download(file.path, stream) {} }
                            PreviewData.Pdf(file.name, out)
                        }
                        isTextFile(file.name) -> PreviewData.Text(
                            name = file.name,
                            content = client.readText(file.path),
                            path = file.path,
                            isRemote = true
                        )
                        isDocumentFile(file.name) || isArchiveFile(file.name) -> {
                            val dir = File(app.cacheDir, "preview").apply { mkdirs() }
                            val out = LocalStorage.uniqueFile(dir, file.name)
                            out.outputStream().use { stream -> client.download(file.path, stream) {} }
                            PreviewData.Text(
                                name = file.name,
                                content = DocumentText.describe(out, file.name),
                                path = file.path,
                                isRemote = true
                            )
                        }
                        else -> null
                    }
                }
                _state.update { it.copy(busyText = null, preview = preview) }
                if (preview == null) {
                    _state.update { it.copy(message = tr("Preview is not supported for this file type", "پیش‌نمایش این نوع فایل پشتیبانی نمی‌شود")) }
                }
            } catch (e: Exception) {
                _state.update { it.copy(busyText = null, message = e.message ?: tr("Preview failed", "خطا در پیش‌نمایش")) }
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
            isPdfFile(file.name) -> _state.update { it.copy(preview = PreviewData.Pdf(file.name, f)) }
            isDocumentFile(file.name) || isArchiveFile(file.name) -> viewModelScope.launch {
                val content = withContext(Dispatchers.IO) { DocumentText.describe(f, file.name) }
                _state.update {
                    it.copy(preview = PreviewData.Text(name = file.name, content = content, path = file.path, isRemote = false))
                }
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
            else -> _state.update { it.copy(message = tr("Preview is not supported for this file type", "پیش‌نمایش این نوع فایل پشتیبانی نمی‌شود")) }
        }
    }

    // ---------- Stars & tags ----------

    fun toggleStarSelected() {
        val s = _state.value
        val server = s.server ?: return
        val path = s.selected.singleOrNull() ?: return
        val item = (s.searchResults ?: s.remoteFiles).firstOrNull { it.path == path } ?: return
        val serverName = server.name.ifBlank { server.host }
        val current = ToolSettings.metaFor(app, server.id, path)?.starred == true
        ToolSettings.setStar(app, server.id, serverName, path, item.name, !current)
        _state.update {
            it.copy(message = if (!current) tr("Added to starred", "به ستاره‌دارها اضافه شد") else tr("Removed from starred", "از ستاره‌دارها حذف شد"))
        }
    }

    fun setTagsSelected(raw: String) {
        val s = _state.value
        val server = s.server ?: return
        val path = s.selected.singleOrNull() ?: return
        val item = (s.searchResults ?: s.remoteFiles).firstOrNull { it.path == path } ?: return
        val tags = raw.split(',', '،')
        ToolSettings.setTags(app, server.id, server.name.ifBlank { server.host }, path, item.name, tags)
        _state.update { it.copy(message = tr("Tags saved", "تگ‌ها ذخیره شد")) }
    }

    // ---------- Transfers ----------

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
                _state.update { it.copy(selected = emptySet(), message = tr("$count files added to the download queue", "${trNumber(count)} فایل به صف دانلود اضافه شد")) }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: tr("Download failed", "خطا در دانلود")) }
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
        viewModelScope.launch {
            try {
                var count = 0
                withContext(Dispatchers.IO) {
                    for (item in items) {
                        val f = File(item.path)
                        if (f.isDirectory) {
                            count += enqueueLocalDirectoryUpload(server, f, RemotePaths.join(remoteTarget, f.name))
                        } else if (f.isFile) {
                            transferManager.upload(server, f, remoteTarget)
                            count++
                        }
                    }
                }
                remoteCache.clear()
                _state.update { it.copy(selected = emptySet(), message = tr("$count files added to the upload queue", "${trNumber(count)} فایل به صف آپلود اضافه شد")) }
            } catch (e: Exception) {
                _state.update { it.copy(message = e.message ?: tr("Upload failed", "خطا در آپلود")) }
            }
        }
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

    /** Streams a direct http(s) link straight into the current server folder. */
    fun uploadFromUrl(url: String, fileName: String) {
        val server = _state.value.server ?: return
        val clean = url.trim()
        if (!clean.startsWith("http://", true) && !clean.startsWith("https://", true)) {
            _state.update { it.copy(error = tr("The link must start with http:// or https://", "لینک باید با http:// یا https:// شروع شود")) }
            return
        }
        transferManager.uploadFromUrl(server, clean, _state.value.remotePath, fileName)
        remoteCache.clear()
        _state.update { it.copy(message = tr("URL upload added to the queue", "آپلود از لینک به صف اضافه شد")) }
    }

    fun uploadExternalFiles(files: List<File>) {
        val server = _state.value.server ?: return
        if (files.isEmpty()) return
        val remoteTarget = _state.value.remotePath
        files.forEach { transferManager.upload(server, it, remoteTarget) }
        remoteCache.clear()
        _state.update { it.copy(message = tr("${files.size} files added to the upload queue", "${trNumber(files.size)} فایل به صف آپلود اضافه شد")) }
    }

    /** Encrypts the selected local files on device (AES-256-GCM) and uploads the .enc copies. */
    fun uploadSelectedEncrypted(password: String) {
        val server = _state.value.server ?: return
        val items = selectedLocal().filter { File(it.path).isFile }
        if (items.isEmpty()) return
        if (password.length < 6) {
            _state.update { it.copy(error = tr("Password must be at least 6 characters", "رمز باید حداقل ۶ نویسه باشد")) }
            return
        }
        val remoteTarget = _state.value.remotePath
        viewModelScope.launch {
            _state.update { it.copy(busyText = tr("Encrypting files...", "در حال رمزگذاری فایل‌ها...")) }
            try {
                val count = withContext(Dispatchers.IO) {
                    val dir = File(app.cacheDir, "encupload").apply { mkdirs() }
                    dir.listFiles()?.forEach { runCatching { it.delete() } }
                    var uploaded = 0
                    for (item in items) {
                        val source = File(item.path)
                        val out = LocalStorage.uniqueFile(dir, source.name + ".enc")
                        FileCrypto.encryptFile(source, out, password)
                        transferManager.upload(server, out, remoteTarget)
                        uploaded++
                    }
                    uploaded
                }
                remoteCache.clear()
                _state.update {
                    it.copy(busyText = null, selected = emptySet(), message = tr("$count encrypted files added to the upload queue", "${trNumber(count)} فایل رمزگذاری‌شده به صف آپلود اضافه شد"))
                }
            } catch (e: Exception) {
                _state.update { it.copy(busyText = null, message = e.message ?: tr("Encryption failed", "خطا در رمزگذاری")) }
            }
        }
    }

    // ---------- File operations ----------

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
                    remoteCache.clear()
                    _state.update {
                        it.copy(loading = false, selected = emptySet(), message = tr("${paths.size} items deleted", "${trNumber(paths.size)} مورد حذف شد"), searchResults = null)
                    }
                    loadRemoteInternal(showBusy = false)
                } catch (e: Exception) {
                    _state.update { it.copy(loading = false, error = e.message ?: tr("Delete failed", "خطا در حذف")) }
                    loadRemoteInternal(showBusy = false)
                }
            }
        } else {
            val items = selectedLocal()
            viewModelScope.launch {
                withContext(Dispatchers.IO) {
                    items.forEach {
                        runCatching { LocalStorage.deleteRecursive(File(it.path)) }
                    }
                }
                _state.update {
                    it.copy(selected = emptySet(), message = tr("${items.size} items deleted", "${trNumber(items.size)} مورد حذف شد"))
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
            val item = (s.searchResults ?: s.remoteFiles).firstOrNull { it.path == selectedPath } ?: return
            val newPath = RemotePaths.join(RemotePaths.parent(item.path), name)
            viewModelScope.launch {
                _state.update { it.copy(loading = true) }
                try {
                    withContext(Dispatchers.IO) {
                        ConnectionManager.getClient(server).rename(item.path, newPath)
                    }
                    remoteCache.clear()
                    _state.update {
                        it.copy(loading = false, selected = emptySet(), message = tr("Renamed", "تغییر نام انجام شد"), searchResults = null)
                    }
                    loadRemoteInternal(showBusy = false)
                } catch (e: Exception) {
                    _state.update { it.copy(loading = false, error = e.message ?: tr("Rename failed", "خطا در تغییر نام")) }
                }
            }
        } else {
            val item = s.localFiles.firstOrNull { it.path == selectedPath } ?: return
            val source = File(item.path)
            val target = File(source.parentFile, name)
            if (target.exists()) {
                _state.update { it.copy(message = tr("A file with this name already exists", "فایلی با این نام وجود دارد")) }
                return
            }
            val ok = source.renameTo(target)
            _state.update {
                it.copy(
                    selected = emptySet(),
                    message = if (ok) tr("Renamed", "تغییر نام انجام شد") else tr("Renaming failed", "تغییر نام ناموفق بود")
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
                    remoteCache.clear()
                    _state.update { it.copy(loading = false, message = tr("Folder created", "پوشه ساخته شد")) }
                    loadRemoteInternal(showBusy = false)
                } catch (e: Exception) {
                    _state.update { it.copy(loading = false, error = e.message ?: tr("Creating the folder failed", "خطا در ساخت پوشه")) }
                }
            }
        } else {
            val ok = File(s.localPath, clean).mkdirs()
            _state.update { it.copy(message = if (ok) tr("Folder created", "پوشه ساخته شد") else tr("Creating the folder failed", "ساخت پوشه ناموفق بود")) }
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
                    remoteCache.clear()
                    _state.update { it.copy(loading = false, message = tr("File created", "فایل ساخته شد")) }
                    loadRemoteInternal(showBusy = false)
                } catch (e: Exception) {
                    _state.update { it.copy(loading = false, error = e.message ?: tr("Creating the file failed", "خطا در ساخت فایل")) }
                }
            }
        } else {
            val ok = runCatching { File(s.localPath, clean).createNewFile() }.getOrDefault(false)
            _state.update { it.copy(message = if (ok) tr("File created", "فایل ساخته شد") else tr("Creating the file failed", "ساخت فایل ناموفق بود")) }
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
                remoteCache.clear()
                _state.update {
                    it.copy(loading = false, selected = emptySet(), message = tr("Permissions updated", "دسترسی‌ها تغییر کرد"))
                }
                loadRemoteInternal(showBusy = false)
            } catch (e: Exception) {
                _state.update { it.copy(loading = false, error = e.message ?: tr("Changing permissions failed", "خطا در تغییر دسترسی")) }
            }
        }
    }

    fun moveSelectedRemoteTo(targetPath: String) {
        val s = _state.value
        val server = s.server ?: return
        if (s.pane != BrowserPane.REMOTE) return
        val items = selectedRemote()
        if (items.isEmpty()) return
        val targetDir = RemotePaths.normalize(targetPath.ifBlank { "/" })
        viewModelScope.launch {
            _state.update { it.copy(busyText = tr("Moving...", "در حال انتقال...")) }
            try {
                withContext(Dispatchers.IO) {
                    val client = ConnectionManager.getClient(server)
                    for (item in items) {
                        val dest = RemotePaths.join(targetDir, item.name)
                        if (dest != item.path) client.rename(item.path, dest)
                    }
                }
                remoteCache.clear()
                _state.update {
                    it.copy(busyText = null, selected = emptySet(), message = tr("${items.size} items moved", "${trNumber(items.size)} مورد منتقل شد"), searchResults = null)
                }
                loadRemoteInternal(showBusy = false)
            } catch (e: Exception) {
                _state.update { it.copy(busyText = null, error = e.message ?: tr("Move failed", "خطا در انتقال")) }
                loadRemoteInternal(showBusy = false)
            }
        }
    }

    fun moveRemoteToLocal() {
        val s = _state.value
        val server = s.server ?: return
        val items = selectedRemote()
        if (items.isEmpty()) return
        viewModelScope.launch {
            _state.update { it.copy(busyText = tr("Moving to local storage...", "در حال انتقال به حافظه محلی...")) }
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
                remoteCache.clear()
                _state.update {
                    it.copy(busyText = null, selected = emptySet(), message = tr("$count items moved", "${trNumber(count)} مورد منتقل شد"), searchResults = null)
                }
                loadLocalInternal()
                loadRemoteInternal(showBusy = false)
            } catch (e: Exception) {
                _state.update { it.copy(busyText = null, error = e.message ?: tr("Move failed", "خطا در انتقال")) }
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
            _state.update { it.copy(busyText = tr("Moving to the server...", "در حال انتقال به سرور...")) }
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
                remoteCache.clear()
                _state.update {
                    it.copy(busyText = null, selected = emptySet(), message = tr("$count items moved", "${trNumber(count)} مورد منتقل شد"))
                }
                loadLocalInternal()
                loadRemoteInternal(showBusy = false)
            } catch (e: Exception) {
                _state.update { it.copy(busyText = null, error = e.message ?: tr("Move failed", "خطا در انتقال")) }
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

package ir.driveb.app.util

import ir.driveb.app.model.RemoteFile

/**
 * Small, bounded LRU cache for remote directory listings.
 *
 * The cache holds at most [maxEntries] folders and each entry expires after [ttlMs],
 * so memory use stays predictable no matter how long the app runs or how many folders
 * the user visits. Supports the same operators as the old HashMap it replaces.
 */
class DirectoryCache(
    private val maxEntries: Int = 24,
    private val ttlMs: Long = 60_000L
) {
    private data class Entry(val files: List<RemoteFile>, val storedAt: Long)

    private val map = object : LinkedHashMap<String, Entry>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?): Boolean =
            size > maxEntries
    }

    @Synchronized
    operator fun get(key: String): List<RemoteFile>? {
        val entry = map[key] ?: return null
        if (System.currentTimeMillis() - entry.storedAt > ttlMs) {
            map.remove(key)
            return null
        }
        return entry.files
    }

    @Synchronized
    operator fun set(key: String, files: List<RemoteFile>) {
        map[key] = Entry(files, System.currentTimeMillis())
    }

    @Synchronized
    fun clear() {
        map.clear()
    }

    @Synchronized
    fun size(): Int = map.size
}

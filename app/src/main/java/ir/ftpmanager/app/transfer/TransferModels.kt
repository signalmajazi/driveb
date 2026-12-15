package ir.ftpmanager.app.transfer

enum class TransferDirection { DOWNLOAD, UPLOAD }

enum class TransferStatus { QUEUED, RUNNING, DONE, FAILED, CANCELED }

data class TransferTask(
    val id: Long,
    val serverId: Long,
    val serverName: String,
    val direction: TransferDirection,
    val remotePath: String,
    val localPath: String,
    val displayName: String,
    val totalBytes: Long = 0L,
    val bytesDone: Long = 0L,
    val status: TransferStatus = TransferStatus.QUEUED,
    val error: String? = null,
    val speedBps: Long = 0L,
    val createdAt: Long = System.currentTimeMillis()
)

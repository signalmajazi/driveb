package ir.driveb.app.model

import kotlinx.serialization.Serializable

enum class ProtocolType(val label: String, val defaultPort: Int) {
    FTP("FTP", 21),
    FTPS("FTPS", 21),
    SFTP("SFTP", 22),
    WEBDAV("WebDAV", 80),
    S3("S3", 443)
}

@Serializable
data class ServerConfig(
    val id: Long = 0L,
    val name: String = "",
    val host: String = "",
    val port: Int = 21,
    val protocol: ProtocolType = ProtocolType.FTP,
    val username: String = "",
    val password: String = "",
    val privateKey: String = "",
    val keyPassphrase: String = "",
    val initialPath: String = "/",
    val passive: Boolean = true,
    val implicitTls: Boolean = false,
    val favorite: Boolean = false,
    val groupName: String = "",
    val lastConnectedAt: Long = 0L,
    /** Base URL used to build public download links, e.g. https://example.com or https://example.com/files */
    val publicBaseUrl: String = "",
    /** Region for S3-compatible storage (e.g. us-east-1, ir-thr-at1). */
    val region: String = ""
)

@Serializable
data class ExportBundle(
    val version: Int = 1,
    val servers: List<ServerConfig> = emptyList()
)

data class RemoteFile(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long,
    val modifiedAt: Long,
    val permissions: String? = null,
    val isSymlink: Boolean = false
)

data class LocalFileItem(
    val name: String,
    val path: String,
    val isDirectory: Boolean,
    val size: Long,
    val modifiedAt: Long
)

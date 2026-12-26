package ir.driveb.app.data

import ir.driveb.app.data.local.ServerDao
import ir.driveb.app.data.local.ServerEntity
import ir.driveb.app.model.ProtocolType
import ir.driveb.app.model.ServerConfig
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

class ServerRepository(private val dao: ServerDao) {

    val servers: Flow<List<ServerConfig>> = dao.observeAll().map { list -> list.map { it.toConfig() } }

    suspend fun get(id: Long): ServerConfig? = dao.findById(id)?.toConfig()

    suspend fun save(config: ServerConfig): Long {
        val entity = config.toEntity()
        return if (config.id == 0L) {
            dao.upsert(entity)
        } else {
            dao.upsert(entity)
            config.id
        }
    }

    suspend fun delete(id: Long) = dao.deleteById(id)

    suspend fun setFavorite(id: Long, favorite: Boolean) = dao.setFavorite(id, favorite)

    suspend fun touch(id: Long) = dao.touch(id, System.currentTimeMillis())

    suspend fun exportAll(): List<ServerConfig> = servers.first()

    suspend fun importAll(list: List<ServerConfig>) {
        list.forEach { config ->
            dao.upsert(config.copy(id = 0L, favorite = config.favorite).toEntity())
        }
    }

    private fun ServerEntity.toConfig() = ServerConfig(
        id = id,
        name = name,
        host = host,
        port = port,
        protocol = runCatching { ProtocolType.valueOf(protocol) }.getOrDefault(ProtocolType.FTP),
        username = username,
        password = CryptoManager.decrypt(passwordEnc),
        privateKey = CryptoManager.decrypt(privateKeyEnc),
        keyPassphrase = CryptoManager.decrypt(keyPassphraseEnc),
        initialPath = initialPath,
        passive = passive,
        implicitTls = implicitTls,
        favorite = favorite,
        groupName = groupName,
        lastConnectedAt = lastConnectedAt,
        publicBaseUrl = publicBaseUrl,
        region = region
    )

    private fun ServerConfig.toEntity() = ServerEntity(
        id = id,
        name = name,
        host = host,
        port = port,
        protocol = protocol.name,
        username = username,
        passwordEnc = CryptoManager.encrypt(password),
        privateKeyEnc = CryptoManager.encrypt(privateKey),
        keyPassphraseEnc = CryptoManager.encrypt(keyPassphrase),
        initialPath = initialPath,
        passive = passive,
        implicitTls = implicitTls,
        favorite = favorite,
        groupName = groupName,
        lastConnectedAt = lastConnectedAt,
        publicBaseUrl = publicBaseUrl,
        region = region
    )
}

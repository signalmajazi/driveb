package ir.ftpmanager.app.ui.screens

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ir.ftpmanager.app.App
import ir.ftpmanager.app.data.remote.ConnectionManager
import ir.ftpmanager.app.model.ServerConfig
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class TestState(
    val testing: Boolean = false,
    val result: String? = null,
    val ok: Boolean = false
)

class ServersViewModel(app: Application) : AndroidViewModel(app) {
    private val appRef = app as App
    private val repo = appRef.serverRepository

    val servers: StateFlow<List<ServerConfig>> = repo.servers
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    private val _tests = MutableStateFlow<Map<Long, TestState>>(emptyMap())
    val tests: StateFlow<Map<Long, TestState>> = _tests.asStateFlow()

    private val _quickConnect = MutableStateFlow(TestState())
    val quickConnect: StateFlow<TestState> = _quickConnect.asStateFlow()

    fun testConnection(server: ServerConfig) {
        _tests.update { it + (server.id to TestState(testing = true)) }
        viewModelScope.launch {
            val result = ConnectionManager.test(server)
            val state = if (result.isSuccess) {
                TestState(result = result.getOrNull(), ok = true)
            } else {
                TestState(result = result.exceptionOrNull()?.message ?: "خطای ناشناخته", ok = false)
            }
            _tests.update { it + (server.id to state) }
            if (state.ok) repo.touch(server.id)
        }
    }

    fun clearTest(serverId: Long) {
        _tests.update { it - serverId }
    }

    fun quickConnect(config: ServerConfig, onSuccess: (Long) -> Unit) {
        if (_quickConnect.value.testing) return
        _quickConnect.value = TestState(testing = true)
        viewModelScope.launch {
            val result = ConnectionManager.test(config)
            if (result.isSuccess) {
                val saved = config.copy(
                    name = config.name.ifBlank { config.host },
                    lastConnectedAt = System.currentTimeMillis()
                )
                val id = repo.save(saved)
                _quickConnect.value = TestState(result = "اتصال موفق بود ✓", ok = true)
                onSuccess(id)
            } else {
                _quickConnect.value = TestState(
                    result = result.exceptionOrNull()?.message ?: "اتصال ناموفق بود",
                    ok = false
                )
            }
        }
    }

    fun toggleFavorite(server: ServerConfig) {
        viewModelScope.launch { repo.setFavorite(server.id, !server.favorite) }
    }

    fun delete(server: ServerConfig) {
        viewModelScope.launch {
            ConnectionManager.disconnect(server.id)
            repo.delete(server.id)
        }
    }

    fun disconnect(server: ServerConfig) {
        viewModelScope.launch { ConnectionManager.disconnect(server.id) }
    }
}

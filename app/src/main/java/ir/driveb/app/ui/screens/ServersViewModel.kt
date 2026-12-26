package ir.driveb.app.ui.screens

import ir.driveb.app.i18n.tr
import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import ir.driveb.app.App
import ir.driveb.app.data.remote.ConnectionManager
import ir.driveb.app.data.remote.ConnectionStats
import ir.driveb.app.model.ServerConfig
import ir.driveb.app.transfer.TransferTask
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

    /** Live stats for every server that currently has an open connection. */
    val connections: StateFlow<Map<Long, ConnectionStats>> = ConnectionManager.stats

    /** Transfer queue, used to show live upload/download speed on the connected server card. */
    val transfers: StateFlow<List<TransferTask>> = appRef.transferManager.tasks
        .stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), emptyList())

    fun refreshStats(serverId: Long) {
        ConnectionManager.refreshStats(serverId)
    }

    fun testConnection(server: ServerConfig) {
        _tests.update { it + (server.id to TestState(testing = true)) }
        viewModelScope.launch {
            val result = ConnectionManager.test(server)
            val state = if (result.isSuccess) {
                TestState(result = result.getOrNull(), ok = true)
            } else {
                TestState(result = result.exceptionOrNull()?.message ?: tr("Unknown error", "خطای ناشناخته"), ok = false)
            }
            _tests.update { it + (server.id to state) }
            if (state.ok) {
                try {
                    repo.touch(server.id)
                } catch (e: Exception) {
                    // Saving the last connection time is optional.
                }
            }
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
                val id = try {
                    repo.save(saved)
                } catch (e: Exception) {
                    _quickConnect.value = TestState(
                        result = tr("Saving the server failed", "ذخیره سرور ناموفق بود"),
                        ok = false
                    )
                    return@launch
                }
                _quickConnect.value = TestState(result = tr("Connection successful ✓", "اتصال موفق بود ✓"), ok = true)
                onSuccess(id)
            } else {
                _quickConnect.value = TestState(
                    result = result.exceptionOrNull()?.message ?: tr("Connection failed", "اتصال ناموفق بود"),
                    ok = false
                )
            }
        }
    }

    fun toggleFavorite(server: ServerConfig) {
        viewModelScope.launch {
            try {
                repo.setFavorite(server.id, !server.favorite)
            } catch (e: Exception) {
                // Database failure must not crash the app.
            }
        }
    }

    fun delete(server: ServerConfig) {
        viewModelScope.launch {
            try {
                ConnectionManager.disconnect(server.id)
            } catch (e: Exception) {
                // Ignore disconnect failures.
            }
            try {
                repo.delete(server.id)
            } catch (e: Exception) {
                // Database failure must not crash the app.
            }
        }
    }

    fun disconnect(server: ServerConfig) {
        viewModelScope.launch {
            try {
                ConnectionManager.disconnect(server.id)
            } catch (e: Exception) {
                // Ignore disconnect failures.
            }
        }
    }
}

package ir.driveb.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import ir.driveb.app.data.ServerRepository
import ir.driveb.app.data.SettingsRepository
import ir.driveb.app.data.local.AppDatabase
import ir.driveb.app.data.remote.ConnectionManager
import ir.driveb.app.tools.StreamProxy
import ir.driveb.app.tools.ToolSettings
import ir.driveb.app.tools.ToolsWorkers
import ir.driveb.app.transfer.TransferManager

class App : Application() {

    lateinit var serverRepository: ServerRepository
        private set
    lateinit var settingsRepository: SettingsRepository
        private set
    lateinit var transferManager: TransferManager
        private set

    override fun onCreate() {
        super.onCreate()
        ConnectionManager.init(cacheDir)
        ToolSettings.init(this)
        runCatching { ToolSettings.applyCachedLanguage(this) }
        runCatching { StreamProxy.init(this) }
        runCatching { ToolsWorkers.ensureScheduled(this) }
        val database = AppDatabase.get(this)
        serverRepository = ServerRepository(database.serverDao())
        settingsRepository = SettingsRepository(this)
        transferManager = TransferManager(this, serverRepository)
        createNotificationChannel()
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_TRANSFERS,
                getString(R.string.channel_transfers),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.channel_transfers_desc)
                setShowBadge(false)
            }
            val completed = NotificationChannel(
                CHANNEL_COMPLETED,
                getString(R.string.channel_completed),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = getString(R.string.channel_completed_desc)
                setShowBadge(false)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
            manager.createNotificationChannel(completed)
        }
    }

    companion object {
        const val CHANNEL_TRANSFERS = "transfers"
        const val CHANNEL_COMPLETED = "transfers_completed"
    }
}

package ir.ftpmanager.app

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import ir.ftpmanager.app.data.ServerRepository
import ir.ftpmanager.app.data.SettingsRepository
import ir.ftpmanager.app.data.local.AppDatabase
import ir.ftpmanager.app.data.remote.ConnectionManager
import ir.ftpmanager.app.transfer.TransferManager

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
            val manager = getSystemService(NotificationManager::class.java)
            manager.createNotificationChannel(channel)
        }
    }

    companion object {
        const val CHANNEL_TRANSFERS = "transfers"
    }
}

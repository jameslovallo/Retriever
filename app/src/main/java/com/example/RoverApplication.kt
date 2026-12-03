package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import androidx.work.Configuration
import androidx.work.WorkManager
import com.example.data.RemoteRepository
import com.example.files.FileBrowserRepository
import com.example.files.ThumbnailManager
import com.example.transfer.ActiveTransferTracker
import kotlinx.coroutines.flow.MutableSharedFlow

open class RoverApplication : Application(), Configuration.Provider {

    val oauthCompletedEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

    val activeTransferTracker = ActiveTransferTracker()

    val repository: RemoteRepository by lazy {
        RemoteRepository(applicationContext)
    }

    val fileBrowserRepository: FileBrowserRepository by lazy {
        FileBrowserRepository(applicationContext, repository)
    }

    val thumbnailManager: ThumbnailManager by lazy {
        ThumbnailManager(applicationContext, repository)
    }

    val fileViewerRepository: com.example.viewer.FileViewerRepository by lazy {
        com.example.viewer.FileViewerRepository(applicationContext, repository)
    }

    override val workManagerConfiguration: Configuration
        get() = Configuration.Builder().build()

    override fun onCreate() {
        super.onCreate()
        initializeWorkManagerForApp()
        createNotificationChannel()
    }

    protected open fun initializeWorkManagerForApp() {
        if (!WorkManager.isInitialized()) {
            WorkManager.initialize(this, workManagerConfiguration)
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                TRANSFER_CHANNEL_ID,
                getString(R.string.sync_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.sync_channel_desc)
            }
            val manager = getSystemService(NotificationManager::class.java)
            manager?.createNotificationChannel(channel)
        }
    }

    companion object {
        const val TRANSFER_CHANNEL_ID = "rover_transfers"
    }
}

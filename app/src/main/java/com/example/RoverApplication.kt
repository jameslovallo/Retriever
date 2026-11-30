package com.example

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.example.data.RemoteRepository
import com.example.files.FileBrowserRepository
import com.example.files.ThumbnailManager
import kotlinx.coroutines.flow.MutableSharedFlow

class RoverApplication : Application() {

    val oauthCompletedEvents = MutableSharedFlow<Unit>(extraBufferCapacity = 4)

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

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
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

package com.example.transfer

import android.app.Notification
import android.content.Context
import android.graphics.Color
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.work.CoroutineWorker
import androidx.work.ForegroundInfo
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.example.R
import com.example.RoverApplication
import com.example.files.FileBrowserRepository
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class TransferWorker(
    context: Context,
    parameters: WorkerParameters
) : CoroutineWorker(context, parameters) {

    private val notificationId = NOTIFICATION_ID_BASE + (id.hashCode() and 0x7FFF)

    override suspend fun doWork(): Result {
        val requestId = inputData.getString(KEY_REQUEST_ID)
            ?: return Result.failure(workDataOf(KEY_ERROR to "Missing transfer request"))
        val requestPath = inputData.getString(KEY_REQUEST_PATH)
        return try {
            val request = TransferRequestStore.read(applicationContext, requestId, requestPath)
            if (request.entries.isEmpty()) {
                return Result.failure(workDataOf(KEY_ERROR to "No items to transfer"))
            }
            val total = request.entries.size
            val app = applicationContext as RoverApplication
            app.activeTransferTracker.updateProgress(
                workId = id,
                completed = 0,
                total = total,
                currentEntryIndex = 0
            )
            val archiveName = request.archiveName?.takeIf { it.isNotBlank() }
            val result = if (archiveName != null) {
                setForeground(createForegroundInfo(0, total, isMove = false, archiveName = archiveName))
                setProgress(workDataOf(KEY_COMPLETED_COUNT to 0, KEY_TOTAL_COUNT to total))
                app.fileBrowserRepository.compressEntries(
                    entries = request.entries,
                    archiveName = archiveName,
                    targetDirectory = request.destination,
                    onProgress = { completed, itemCount ->
                        app.activeTransferTracker.updateProgress(
                            workId = id,
                            completed = completed,
                            total = itemCount,
                            currentEntryIndex = 0
                        )
                        setProgress(workDataOf(KEY_COMPLETED_COUNT to completed, KEY_TOTAL_COUNT to itemCount))
                        setForeground(
                            createForegroundInfo(
                                completed = completed,
                                total = itemCount,
                                isMove = false,
                                archiveName = archiveName
                            )
                        )
                    }
                )
            } else {
                setForeground(createForegroundInfo(0, total, request.isMove))
                setProgress(workDataOf(KEY_COMPLETED_COUNT to 0, KEY_TOTAL_COUNT to total))
                app.fileBrowserRepository.transferEntries(
                    entries = request.entries,
                    destination = request.destination,
                    isMove = request.isMove,
                    onProgress = { completed, itemCount ->
                        app.activeTransferTracker.updateProgress(
                            workId = id,
                            completed = completed,
                            total = itemCount,
                            currentEntryIndex = completed.coerceAtMost((itemCount - 1).coerceAtLeast(0))
                        )
                        setProgress(workDataOf(KEY_COMPLETED_COUNT to completed, KEY_TOTAL_COUNT to itemCount))
                        setForeground(createForegroundInfo(completed, itemCount, request.isMove))
                    }
                )
            }
            result.fold(
                onSuccess = { count -> Result.success(workDataOf(KEY_COMPLETED_COUNT to count)) },
                onFailure = { error ->
                    Result.failure(
                        workDataOf(KEY_ERROR to (error.message ?: "Transfer failed"))
                    )
                }
            )
        } catch (cancelled: CancellationException) {
            (applicationContext as? RoverApplication)?.activeTransferTracker?.remove(id)
            throw cancelled
        } catch (error: Exception) {
            Result.failure(workDataOf(KEY_ERROR to (error.message ?: "Transfer failed")))
        } finally {
            (applicationContext as? RoverApplication)?.activeTransferTracker?.remove(id)
            withContext(Dispatchers.IO) {
                TransferRequestStore.delete(applicationContext, requestId, requestPath)
            }
        }
    }

    private fun createForegroundInfo(
        completed: Int,
        total: Int,
        isMove: Boolean,
        archiveName: String? = null
    ): ForegroundInfo {
        val safeTotal = total.coerceAtLeast(1)
        val title = when {
            !archiveName.isNullOrBlank() -> "Archiving $archiveName"
            else -> {
                val action = if (isMove) "Moving" else "Copying"
                "$action ${if (total == 1) "1 item" else "$total items"}"
            }
        }
        val text = "$completed of $safeTotal complete"
        val notification = if (Build.VERSION.SDK_INT >= 36) {
            val progressStyle = Notification.ProgressStyle()
                .setStyledByProgress(false)
                .setProgress((completed * 100 / safeTotal).coerceIn(0, 100))
                .addProgressSegment(Notification.ProgressStyle.Segment(100).setColor(Color.BLUE))
            Notification.Builder(applicationContext, RoverApplication.TRANSFER_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(title)
                .setContentText(text)
                .setCategory(Notification.CATEGORY_PROGRESS)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(total, completed, false)
                .setStyle(progressStyle)
                .setRequestPromotedOngoing(true)
                .build()
        } else {
            NotificationCompat.Builder(applicationContext, RoverApplication.TRANSFER_CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_launcher_monochrome)
                .setContentTitle(title)
                .setContentText(text)
                .setCategory(NotificationCompat.CATEGORY_PROGRESS)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(total, completed, false)
                .build()
        }
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            ForegroundInfo(
                notificationId,
                notification,
                android.content.pm.ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC
            )
        } else {
            ForegroundInfo(notificationId, notification)
        }
    }

    companion object {
        const val KEY_REQUEST_ID = "transfer_request_id"
        const val KEY_REQUEST_PATH = "transfer_request_path"
        const val KEY_COMPLETED_COUNT = "transfer_completed_count"
        const val KEY_TOTAL_COUNT = "transfer_total_count"
        const val KEY_ERROR = "transfer_error"
        private const val NOTIFICATION_ID_BASE = 4103
    }
}

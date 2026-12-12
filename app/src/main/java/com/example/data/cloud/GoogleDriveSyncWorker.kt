package com.example.data.cloud

import android.content.Context
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.example.data.local.AppDatabase
import kotlinx.coroutines.flow.first
import java.io.File
import java.util.concurrent.TimeUnit

class GoogleDriveSyncWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val auth = GoogleDriveAuthManager(applicationContext)
        val state = auth.accountState.value
        val token = state.accessToken ?: auth.requestDriveAuthorizationSilent("drive.file")
            ?: return Result.retry()

        val db = AppDatabase.getInstance(applicationContext)
        val syncManager = GoogleDriveSyncManager()
        val allRecs = db.audioRecordingDao().getAllRecordings().first()
        val pending = allRecs.filter { !it.isSynced && File(it.localPath).exists() }

        for (rec in pending) {
            runCatching {
                val res = syncManager.uploadFile(
                    accessToken = token,
                    localFile = File(rec.localPath),
                    targetFolderPath = "gdrive:/Z-CORE/Captures/"
                )
                db.audioRecordingDao().updateRecording(
                    rec.copy(
                        isSynced = true,
                        syncStatus = "CLOUD_SYNCED",
                        cloudPath = res.cloudPath,
                        driveFileId = res.fileId,
                        driveWebLink = res.webViewLink
                    )
                )
            }
        }
        return Result.success()
    }

    companion object {
        private const val WORK_NAME = "gdrive_periodic_audio_sync"

        fun schedulePeriodicSync(context: Context, wifiOnly: Boolean) {
            val constraints = Constraints.Builder()
                .setRequiredNetworkType(if (wifiOnly) NetworkType.UNMETERED else NetworkType.CONNECTED)
                .build()

            val req = PeriodicWorkRequestBuilder<GoogleDriveSyncWorker>(15, TimeUnit.MINUTES)
                .setConstraints(constraints)
                .build()

            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                req
            )
        }
    }
}

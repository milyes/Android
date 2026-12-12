package com.example.data.model

data class RcloneParams(
    val remotePath: String = "gdrive:/Z-CORE/Captures/",
    val rootFolderId: String? = null,
    val driveScope: String = "drive.file",
    val transfers: Int = 4,
    val checkers: Int = 8,
    val driveChunkSize: String = "64M",
    val useFastList: Boolean = true,
    val verbose: Boolean = true,
    val bandwidthLimit: String = "Unlimited",
    val wifiOnlyConstraint: Boolean = false,
    val dryRun: Boolean = false,
    val autoSyncOnRecord: Boolean = true
)

data class BackgroundTaskState(
    val isRunning: Boolean = false,
    val status: String = "IDLE",
    val progress: Int = 0,
    val currentFile: String = "",
    val transferredBytes: String = "0 B",
    val transferSpeed: String = "0 KB/s",
    val eta: String = "--",
    val filesSyncedCount: Int = 0,
    val logs: List<String> = emptyList(),
    val lastCompletedTimestamp: Long = 0L
)

data class LanceBinFileState(
    val fileName: String = "LANCE_BIN.HTML",
    val localPath: String = "",
    val cloudPath: String = "gdrive:/Z-CORE/LANCE_BIN.HTML",
    val existsLocally: Boolean = false,
    val isUploaded: Boolean = false,
    val isSynced: Boolean = false,
    val fileSizeKb: Float = 0f,
    val lastUpdated: Long = 0L,
    val content: String = ""
)

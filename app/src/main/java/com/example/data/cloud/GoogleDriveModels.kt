package com.example.data.cloud

import java.util.Locale

data class DriveAccountState(
    val isSignedIn: Boolean = false,
    val isDriveAuthorized: Boolean = false,
    val email: String? = null,
    val displayName: String? = null,
    val photoUrl: String? = null,
    val accessToken: String? = null,
    val isManualToken: Boolean = false,
    val storageUsedBytes: Long = 0L,
    val storageLimitBytes: Long = 0L,
    val targetFolderId: String? = null,
    val targetFolderPath: String = "gdrive:/Z-CORE/Captures/",
    val isAuthLoading: Boolean = false,
    val isAutoLoginInProgress: Boolean = false,
    val autoLoginStatus: String? = null,
    val lastVerifiedAt: Long? = null,
    val authErrorMessage: String? = null
) {
    val hasValidToken: Boolean
        get() = !accessToken.isNullOrBlank() && isDriveAuthorized
}

data class DriveRemoteFile(
    val id: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long,
    val webViewLink: String? = null
)

data class DriveUploadProgress(
    val fileName: String,
    val bytesUploaded: Long,
    val totalBytes: Long,
    val percent: Int,
    val bytesPerSecond: Long = 0L
) {
    val formattedSpeed: String
        get() = if (bytesPerSecond <= 0L) "0 KB/s" else "${formatBytes(bytesPerSecond)}/s"

    val formattedEta: String
        get() {
            if (bytesPerSecond <= 0L || totalBytes <= bytesUploaded) return "--"
            val remSec = (totalBytes - bytesUploaded) / bytesPerSecond
            return "${remSec}s"
        }
}

data class DriveConnectionCheck(
    val userEmail: String?,
    val userDisplayName: String?,
    val storageUsedBytes: Long,
    val storageLimitBytes: Long,
    val targetFolderId: String
)

data class DriveUploadResult(
    val fileId: String,
    val name: String,
    val sizeBytes: Long,
    val cloudPath: String,
    val webViewLink: String? = null
)

class DriveApiException(
    val statusCode: Int,
    override val message: String,
    val isAuthError: Boolean = statusCode == 401 || statusCode == 403
) : Exception(message)

object DrivePathUtils {
    fun parseRemoteFolderSegments(remotePath: String): List<String> {
        return remotePath
            .substringAfter(":", remotePath)
            .split("/")
            .map { it.trim() }
            .filter { it.isNotBlank() }
    }

    fun normalizeCloudFilePath(folderPath: String, fileName: String): String {
        val clean = folderPath.trimEnd('/')
        return "$clean/$fileName"
    }

    fun detectMimeType(fileName: String): String {
        val lower = fileName.lowercase(Locale.ROOT)
        return when {
            lower.endsWith(".m4a") || lower.endsWith(".mp4") -> "audio/mp4"
            lower.endsWith(".wav") -> "audio/wav"
            lower.endsWith(".mp3") -> "audio/mpeg"
            lower.endsWith(".html") || lower.endsWith(".htm") -> "text/html"
            lower.endsWith(".json") -> "application/json"
            lower.endsWith(".md") -> "text/markdown"
            lower.endsWith(".bin") || lower.endsWith(".iso") -> "application/octet-stream"
            else -> "application/octet-stream"
        }
    }

    fun mapScopeToOAuthUri(scopeShortName: String): String {
        return when (scopeShortName.trim()) {
            "drive.file" -> "https://www.googleapis.com/auth/drive.file"
            "drive" -> "https://www.googleapis.com/auth/drive"
            else -> if (scopeShortName.startsWith("https://")) scopeShortName
            else "https://www.googleapis.com/auth/drive.file"
        }
    }
}

fun formatBytes(bytes: Long): String {
    if (bytes < 1024L) return "$bytes B"
    val kb = bytes / 1024.0
    if (kb < 1024.0) return String.format(Locale.US, "%.1f KB", kb)
    val mb = kb / 1024.0
    if (mb < 1024.0) return String.format(Locale.US, "%.2f MB", mb)
    val gb = mb / 1024.0
    return String.format(Locale.US, "%.2f GB", gb)
}

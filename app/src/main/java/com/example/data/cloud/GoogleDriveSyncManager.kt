package com.example.data.cloud

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import okio.BufferedSink
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.TimeUnit

class GoogleDriveSyncManager(
    baseUrl: String = "https://www.googleapis.com/",
    private val client: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(20, TimeUnit.SECONDS)
        .readTimeout(60, TimeUnit.SECONDS)
        .writeTimeout(60, TimeUnit.SECONDS)
        .build()
) {
    private val normalizedBase = baseUrl.trimEnd('/') + "/"

    suspend fun verifyConnectionAndQuota(
        accessToken: String,
        targetFolderPath: String,
        rootFolderId: String? = null
    ): DriveConnectionCheck = withContext(Dispatchers.IO) {
        val aboutUrl = "${normalizedBase}drive/v3/about".toHttpUrl().newBuilder()
            .addQueryParameter("fields", "user(displayName,emailAddress),storageQuota(limit,usage)")
            .build()

        val req = Request.Builder()
            .url(aboutUrl)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        val aboutBody = executeJson(req)
        val user = aboutBody.optJSONObject("user")
        val quota = aboutBody.optJSONObject("storageQuota")
        val folderId = ensureFolderHierarchy(accessToken, targetFolderPath, rootFolderId)

        DriveConnectionCheck(
            userEmail = user?.optString("emailAddress")?.takeIf { it.isNotBlank() },
            userDisplayName = user?.optString("displayName")?.takeIf { it.isNotBlank() },
            storageUsedBytes = quota?.optString("usage")?.toLongOrNull() ?: 0L,
            storageLimitBytes = quota?.optString("limit")?.toLongOrNull() ?: 0L,
            targetFolderId = folderId
        )
    }

    suspend fun ensureFolderHierarchy(
        accessToken: String,
        targetFolderPath: String,
        rootFolderId: String? = null
    ): String = withContext(Dispatchers.IO) {
        val segments = DrivePathUtils.parseRemoteFolderSegments(targetFolderPath)
        var parentId = rootFolderId ?: "root"
        for (segment in segments) {
            parentId = findFolderId(accessToken, segment, parentId)
                ?: createFolder(accessToken, segment, parentId)
        }
        parentId
    }

    private fun findFolderId(accessToken: String, folderName: String, parentId: String): String? {
        val escaped = folderName.replace("'", "\\'")
        val q = "name = '$escaped' and mimeType = 'application/vnd.google-apps.folder' and '$parentId' in parents and trashed = false"
        val url = "${normalizedBase}drive/v3/files".toHttpUrl().newBuilder()
            .addQueryParameter("q", q)
            .addQueryParameter("fields", "files(id,name)")
            .build()

        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        val json = executeJson(req)
        val files = json.optJSONArray("files") ?: return null
        return if (files.length() > 0) files.getJSONObject(0).optString("id") else null
    }

    private fun createFolder(accessToken: String, folderName: String, parentId: String): String {
        val payload = JSONObject().apply {
            put("name", folderName)
            put("mimeType", "application/vnd.google-apps.folder")
            if (parentId != "root") {
                put("parents", JSONArray().put(parentId))
            }
        }
        val req = Request.Builder()
            .url("${normalizedBase}drive/v3/files")
            .header("Authorization", "Bearer $accessToken")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        val created = executeJson(req)
        return created.getString("id")
    }

    suspend fun listRemoteFilesInFolder(
        accessToken: String,
        folderId: String
    ): List<DriveRemoteFile> = withContext(Dispatchers.IO) {
        val q = "'$folderId' in parents and mimeType != 'application/vnd.google-apps.folder' and trashed = false"
        val url = "${normalizedBase}drive/v3/files".toHttpUrl().newBuilder()
            .addQueryParameter("q", q)
            .addQueryParameter("fields", "files(id,name,mimeType,size,webViewLink)")
            .addQueryParameter("orderBy", "modifiedTime desc")
            .build()

        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        val json = executeJson(req)
        val arr = json.optJSONArray("files") ?: return@withContext emptyList()
        val list = mutableListOf<DriveRemoteFile>()
        for (i in 0 until arr.length()) {
            val o = arr.getJSONObject(i)
            list.add(
                DriveRemoteFile(
                    id = o.optString("id"),
                    name = o.optString("name"),
                    mimeType = o.optString("mimeType"),
                    sizeBytes = o.optString("size").toLongOrNull() ?: 0L,
                    webViewLink = o.optString("webViewLink").takeIf { it.isNotBlank() }
                )
            )
        }
        list
    }

    suspend fun uploadFile(
        accessToken: String,
        localFile: File,
        targetFolderPath: String,
        rootFolderId: String? = null,
        onProgress: ((DriveUploadProgress) -> Unit)? = null
    ): DriveUploadResult = withContext(Dispatchers.IO) {
        val folderId = ensureFolderHierarchy(accessToken, targetFolderPath, rootFolderId)
        val mimeType = DrivePathUtils.detectMimeType(localFile.name)
        val totalBytes = localFile.length().coerceAtLeast(1L)

        val metaJson = JSONObject().apply {
            put("name", localFile.name)
            if (folderId != "root") {
                put("parents", JSONArray().put(folderId))
            }
        }

        val initUrl = "${normalizedBase}upload/drive/v3/files".toHttpUrl().newBuilder()
            .addQueryParameter("uploadType", "resumable")
            .addQueryParameter("fields", "id,name,size,webViewLink")
            .build()

        val initReq = Request.Builder()
            .url(initUrl)
            .header("Authorization", "Bearer $accessToken")
            .header("X-Upload-Content-Type", mimeType)
            .header("X-Upload-Content-Length", totalBytes.toString())
            .post(metaJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        val sessionUrl = client.newCall(initReq).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw DriveApiException(resp.code, resp.body?.string() ?: "HTTP ${resp.code}")
            }
            resp.header("Location")
                ?: throw DriveApiException(500, "En-tête Location manquant pour session resumable")
        }

        val startTime = System.currentTimeMillis()
        val streamingBody = object : RequestBody() {
            override fun contentType() = mimeType.toMediaType()
            override fun contentLength(): Long = localFile.length()

            override fun writeTo(sink: BufferedSink) {
                val buf = ByteArray(16 * 1024)
                var uploaded = 0L
                FileInputStream(localFile).use { fis ->
                    while (true) {
                        val read = fis.read(buf)
                        if (read <= 0) break
                        sink.write(buf, 0, read)
                        uploaded += read
                        val elapsedMs = (System.currentTimeMillis() - startTime).coerceAtLeast(1L)
                        val speed = (uploaded * 1000L) / elapsedMs
                        val pct = ((uploaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                        onProgress?.invoke(
                            DriveUploadProgress(
                                fileName = localFile.name,
                                bytesUploaded = uploaded,
                                totalBytes = localFile.length(),
                                percent = pct,
                                bytesPerSecond = speed
                            )
                        )
                    }
                }
            }
        }

        val uploadReq = Request.Builder()
            .url(sessionUrl)
            .put(streamingBody)
            .build()

        val uploadedJson = executeJson(uploadReq)
        val fileId = uploadedJson.optString("id")
        DriveUploadResult(
            fileId = fileId,
            name = uploadedJson.optString("name", localFile.name),
            sizeBytes = uploadedJson.optString("size").toLongOrNull() ?: localFile.length(),
            cloudPath = DrivePathUtils.normalizeCloudFilePath(targetFolderPath, localFile.name),
            webViewLink = uploadedJson.optString("webViewLink").takeIf { it.isNotBlank() }
        )
    }

    suspend fun downloadFile(
        accessToken: String,
        fileId: String,
        destinationFile: File,
        expectedSizeBytes: Long = 0L,
        onProgress: ((DriveUploadProgress) -> Unit)? = null
    ): File = withContext(Dispatchers.IO) {
        destinationFile.parentFile?.mkdirs()
        val url = "${normalizedBase}drive/v3/files/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("alt", "media")
            .build()

        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()

        val startTime = System.currentTimeMillis()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw DriveApiException(resp.code, resp.body?.string() ?: "HTTP ${resp.code}")
            }
            val body = resp.body ?: throw DriveApiException(500, "Corps de réponse vide lors du téléchargement Drive")
            val totalBytes = body.contentLength().takeIf { it > 0L } ?: expectedSizeBytes.coerceAtLeast(1L)
            val buf = ByteArray(16 * 1024)
            var downloaded = 0L

            body.byteStream().use { input ->
                destinationFile.outputStream().use { output ->
                    while (true) {
                        val read = input.read(buf)
                        if (read <= 0) break
                        output.write(buf, 0, read)
                        downloaded += read
                        val elapsedMs = (System.currentTimeMillis() - startTime).coerceAtLeast(1L)
                        val speed = (downloaded * 1000L) / elapsedMs
                        val pct = ((downloaded * 100L) / totalBytes).toInt().coerceIn(0, 100)
                        onProgress?.invoke(
                            DriveUploadProgress(
                                fileName = destinationFile.name,
                                bytesUploaded = downloaded,
                                totalBytes = totalBytes.coerceAtLeast(downloaded),
                                percent = pct,
                                bytesPerSecond = speed
                            )
                        )
                    }
                }
            }
        }
        destinationFile
    }

    suspend fun upsertJsonFile(
        accessToken: String,
        fileName: String,
        jsonContent: String,
        targetFolderPath: String,
        rootFolderId: String? = null
    ): DriveUploadResult = withContext(Dispatchers.IO) {
        val folderId = ensureFolderHierarchy(accessToken, targetFolderPath, rootFolderId)
        val existingId = findFileIdInFolder(accessToken, fileName, folderId)

        if (existingId != null) {
            val mediaUrl = "${normalizedBase}upload/drive/v3/files/$existingId".toHttpUrl().newBuilder()
                .addQueryParameter("uploadType", "media")
                .addQueryParameter("fields", "id,name,size,webViewLink")
                .build()
            val updateReq = Request.Builder()
                .url(mediaUrl)
                .header("Authorization", "Bearer $accessToken")
                .patch(jsonContent.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            val updated = executeJson(updateReq)
            return@withContext DriveUploadResult(
                fileId = updated.optString("id", existingId),
                name = updated.optString("name", fileName),
                sizeBytes = updated.optString("size").toLongOrNull() ?: jsonContent.toByteArray().size.toLong(),
                cloudPath = DrivePathUtils.normalizeCloudFilePath(targetFolderPath, fileName),
                webViewLink = updated.optString("webViewLink").takeIf { it.isNotBlank() }
            )
        }

        val tempFile = File.createTempFile("zcore_backup_", ".json")
        try {
            tempFile.writeText(jsonContent, Charsets.UTF_8)
            val metaJson = JSONObject().apply {
                put("name", fileName)
                if (folderId != "root") {
                    put("parents", JSONArray().put(folderId))
                }
            }
            val initUrl = "${normalizedBase}upload/drive/v3/files".toHttpUrl().newBuilder()
                .addQueryParameter("uploadType", "resumable")
                .addQueryParameter("fields", "id,name,size,webViewLink")
                .build()
            val bytes = tempFile.length()
            val initReq = Request.Builder()
                .url(initUrl)
                .header("Authorization", "Bearer $accessToken")
                .header("X-Upload-Content-Type", "application/json")
                .header("X-Upload-Content-Length", bytes.toString())
                .post(metaJson.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            val sessionUrl = client.newCall(initReq).execute().use { resp ->
                if (!resp.isSuccessful) {
                    throw DriveApiException(resp.code, resp.body?.string() ?: "HTTP ${resp.code}")
                }
                resp.header("Location") ?: throw DriveApiException(500, "En-tête Location manquant")
            }
            val uploadReq = Request.Builder()
                .url(sessionUrl)
                .put(jsonContent.toRequestBody("application/json; charset=utf-8".toMediaType()))
                .build()
            val created = executeJson(uploadReq)
            DriveUploadResult(
                fileId = created.optString("id"),
                name = created.optString("name", fileName),
                sizeBytes = created.optString("size").toLongOrNull() ?: bytes,
                cloudPath = DrivePathUtils.normalizeCloudFilePath(targetFolderPath, fileName),
                webViewLink = created.optString("webViewLink").takeIf { it.isNotBlank() }
            )
        } finally {
            tempFile.delete()
        }
    }

    suspend fun downloadJsonFileByName(
        accessToken: String,
        fileName: String,
        targetFolderPath: String,
        rootFolderId: String? = null
    ): String? = withContext(Dispatchers.IO) {
        val folderId = ensureFolderHierarchy(accessToken, targetFolderPath, rootFolderId)
        val fileId = findFileIdInFolder(accessToken, fileName, folderId) ?: return@withContext null
        val url = "${normalizedBase}drive/v3/files/$fileId".toHttpUrl().newBuilder()
            .addQueryParameter("alt", "media")
            .build()
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful) {
                throw DriveApiException(resp.code, resp.body?.string() ?: "HTTP ${resp.code}")
            }
            resp.body?.string()
        }
    }

    private fun findFileIdInFolder(accessToken: String, fileName: String, parentId: String): String? {
        val escaped = fileName.replace("'", "\\'")
        val q = "name = '$escaped' and '$parentId' in parents and trashed = false"
        val url = "${normalizedBase}drive/v3/files".toHttpUrl().newBuilder()
            .addQueryParameter("q", q)
            .addQueryParameter("fields", "files(id,name)")
            .build()
        val req = Request.Builder()
            .url(url)
            .header("Authorization", "Bearer $accessToken")
            .get()
            .build()
        val json = executeJson(req)
        val files = json.optJSONArray("files") ?: return null
        return if (files.length() > 0) files.getJSONObject(0).optString("id") else null
    }

    suspend fun deleteRemoteFile(accessToken: String, fileId: String) = withContext(Dispatchers.IO) {
        val req = Request.Builder()
            .url("${normalizedBase}drive/v3/files/$fileId")
            .header("Authorization", "Bearer $accessToken")
            .delete()
            .build()

        client.newCall(req).execute().use { resp ->
            if (!resp.isSuccessful && resp.code != 204) {
                throw DriveApiException(resp.code, resp.body?.string() ?: "HTTP ${resp.code}")
            }
        }
    }

    private fun executeJson(request: Request): JSONObject {
        client.newCall(request).execute().use { resp ->
            val raw = resp.body?.string().orEmpty()
            if (!resp.isSuccessful) {
                throw DriveApiException(resp.code, raw.ifBlank { "HTTP ${resp.code}" })
            }
            return if (raw.isBlank()) JSONObject() else JSONObject(raw)
        }
    }
}

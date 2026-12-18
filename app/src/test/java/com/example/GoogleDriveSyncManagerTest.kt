package com.example

import com.example.data.cloud.DriveApiException
import com.example.data.cloud.DrivePathUtils
import com.example.data.cloud.DriveUploadProgress
import com.example.data.cloud.GoogleDriveSyncManager
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import java.io.File
import java.nio.file.Files

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GoogleDriveSyncManagerTest {

    private lateinit var server: MockWebServer
    private lateinit var syncManager: GoogleDriveSyncManager
    private lateinit var tempDir: File

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
        syncManager = GoogleDriveSyncManager(baseUrl = server.url("/").toString())
        tempDir = Files.createTempDirectory("gdrive_sync_test").toFile()
    }

    @After
    fun tearDown() {
        server.shutdown()
        tempDir.deleteRecursively()
    }

    @Test
    fun `path utilities parse remote segments and detect audio mime types`() {
        val segments = DrivePathUtils.parseRemoteFolderSegments("gdrive:/Z-CORE/Captures/")
        assertEquals(listOf("Z-CORE", "Captures"), segments)

        assertEquals(
            "gdrive:/Z-CORE/Captures/voice_note.m4a",
            DrivePathUtils.normalizeCloudFilePath("gdrive:/Z-CORE/Captures", "voice_note.m4a")
        )
        assertEquals("audio/mp4", DrivePathUtils.detectMimeType("studio.m4a"))
        assertEquals("audio/wav", DrivePathUtils.detectMimeType("capture.WAV"))
        assertEquals("text/html", DrivePathUtils.detectMimeType("LANCE_BIN.HTML"))
        assertEquals(
            "https://www.googleapis.com/auth/drive.file",
            DrivePathUtils.mapScopeToOAuthUri("drive.file")
        )
    }

    @Test
    fun `verifyConnectionAndQuota retrieves user quota creates folders and lists files`() = runBlocking {
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"user":{"displayName":"Test Operator","emailAddress":"operator@gmail.com"},"storageQuota":{"limit":"16106127360","usage":"2147483648"}}"""
            )
        )
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"files": []}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id": "folder_zcore", "name": "Z-CORE"}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"files": [{"id": "folder_captures", "name": "Captures"}]}"""))
        server.enqueue(
            MockResponse().setResponseCode(200).setBody(
                """{"files":[{"id":"drive_file_1","name":"studio_take.m4a","mimeType":"audio/mp4","size":"4096","webViewLink":"https://drive.google.com/file/d/drive_file_1/view"}]}"""
            )
        )

        val check = syncManager.verifyConnectionAndQuota("token_abc", "gdrive:/Z-CORE/Captures/")
        assertEquals("operator@gmail.com", check.userEmail)
        assertEquals("folder_captures", check.targetFolderId)

        val files = syncManager.listRemoteFilesInFolder("token_abc", check.targetFolderId)
        assertEquals(1, files.size)
        assertEquals("studio_take.m4a", files[0].name)
    }

    @Test
    fun `uploadFile performs resumable session and streams exact bytes`() = runBlocking {
        val sampleFile = File(tempDir, "test_audio.m4a")
        val payload = ByteArray(2048) { (it % 127).toByte() }
        sampleFile.writeBytes(payload)

        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"files":[{"id":"f_zcore"}]}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"files":[{"id":"f_captures"}]}"""))
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .addHeader("Location", server.url("/upload_session/123").toString())
        )
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody("""{"id":"uploaded_1","name":"test_audio.m4a","size":"2048","webViewLink":"https://drive.google.com/file/d/uploaded_1/view"}""")
        )

        val progressEvents = mutableListOf<DriveUploadProgress>()
        val result = syncManager.uploadFile(
            accessToken = "token_xyz",
            localFile = sampleFile,
            targetFolderPath = "gdrive:/Z-CORE/Captures/"
        ) { progressEvents.add(it) }

        assertEquals("uploaded_1", result.fileId)
        assertTrue(progressEvents.isNotEmpty())
        assertEquals(100, progressEvents.last().percent)

        // Consume 4 requests and inspect uploaded bytes
        repeat(3) { server.takeRequest() }
        val uploadReq = server.takeRequest()
        assertArrayEquals(payload, uploadReq.body.readByteArray())
    }

    @Test
    fun `unauthorized token throws DriveApiException with isAuthError true`() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(401).setBody("Invalid Credentials"))
        try {
            syncManager.verifyConnectionAndQuota("bad_token", "gdrive:/Z-CORE/")
            fail("Expected DriveApiException")
        } catch (e: DriveApiException) {
            assertEquals(401, e.statusCode)
            assertTrue(e.isAuthError)
        }
    }

    @Test
    fun `downloadFile streams exact remote bytes to destination file`() = runBlocking {
        val remoteBytes = ByteArray(1536) { (it * 3 % 251).toByte() }
        server.enqueue(
            MockResponse()
                .setResponseCode(200)
                .setBody(okio.Buffer().write(remoteBytes))
        )

        val dest = File(tempDir, "downloaded_take.wav")
        val progressList = mutableListOf<DriveUploadProgress>()
        val resultFile = syncManager.downloadFile(
            accessToken = "token_dl",
            fileId = "remote_id_42",
            destinationFile = dest,
            expectedSizeBytes = remoteBytes.size.toLong()
        ) { progressList.add(it) }

        assertEquals(dest.absolutePath, resultFile.absolutePath)
        assertArrayEquals(remoteBytes, dest.readBytes())
        assertTrue(progressList.isNotEmpty())
        assertEquals(100, progressList.last().percent)

        val req = server.takeRequest()
        assertEquals("GET", req.method)
        assertTrue(req.path!!.contains("/drive/v3/files/remote_id_42"))
        assertTrue(req.path!!.contains("alt=media"))
    }

    @Test
    fun `upsertJsonFile creates or updates backup and downloadJsonFileByName restores it`() = runBlocking {
        val backupJson = """{"schemaVersion":1,"recordings":[{"fileName":"take1.wav"}],"macros":[]}"""

        // 1. Upsert when file already exists -> PATCH update
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"files":[{"id":"f_zcore"}]}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"files":[{"id":"f_backup"}]}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"files":[{"id":"backup_file_99","name":"zcore_sqlite_backup.json"}]}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"id":"backup_file_99","name":"zcore_sqlite_backup.json","size":"76"}"""))

        val upsertRes = syncManager.upsertJsonFile(
            accessToken = "token_bak",
            fileName = "zcore_sqlite_backup.json",
            jsonContent = backupJson,
            targetFolderPath = "gdrive:/Z-CORE/Backup/"
        )
        assertEquals("backup_file_99", upsertRes.fileId)

        repeat(3) { server.takeRequest() }
        val patchReq = server.takeRequest()
        assertEquals("PATCH", patchReq.method)
        assertEquals(backupJson, patchReq.body.readUtf8())

        // 2. Download JSON backup by name
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"files":[{"id":"f_zcore"}]}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"files":[{"id":"f_backup"}]}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody("""{"files":[{"id":"backup_file_99","name":"zcore_sqlite_backup.json"}]}"""))
        server.enqueue(MockResponse().setResponseCode(200).setBody(backupJson))

        val restored = syncManager.downloadJsonFileByName(
            accessToken = "token_bak",
            fileName = "zcore_sqlite_backup.json",
            targetFolderPath = "gdrive:/Z-CORE/Backup/"
        )
        assertEquals(backupJson, restored)
    }
}

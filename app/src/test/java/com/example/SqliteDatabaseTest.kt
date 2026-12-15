package com.example

import android.content.Context
import androidx.room.Room
import androidx.sqlite.db.SupportSQLiteDatabase
import androidx.sqlite.db.framework.FrameworkSQLiteOpenHelperFactory
import androidx.test.core.app.ApplicationProvider
import com.example.data.local.AppDatabase
import com.example.data.model.AudioRecording
import com.example.data.model.CommandMacro
import com.example.data.model.GoogleAccountEntity
import com.example.data.repository.AudioRepository
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SqliteDatabaseTest {

    private lateinit var context: Context
    private lateinit var db: AppDatabase
    private lateinit var repository: AudioRepository

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AudioRepository(db)
    }

    @After
    fun tearDown() {
        db.close()
    }

    @Test
    fun `google account SQLite DAO persists activates switches and deletes accounts`() = runBlocking {
        val acc1 = GoogleAccountEntity(
            email = "alice@gmail.com",
            displayName = "Alice",
            driveAuthorized = true
        )
        val acc2 = GoogleAccountEntity(
            email = "bob@gmail.com",
            displayName = "Bob",
            driveAuthorized = false
        )

        repository.saveOrActivateGoogleAccount(acc1)
        var active = repository.activeGoogleAccount.first()
        assertNotNull(active)
        assertEquals("alice@gmail.com", active?.email)

        repository.saveOrActivateGoogleAccount(acc2)
        active = repository.activeGoogleAccount.first()
        assertEquals("bob@gmail.com", active?.email)

        val all = repository.allGoogleAccounts.first()
        assertEquals(2, all.size)
        assertEquals(1, all.count { it.isActive })

        repository.deactivateGoogleAccounts()
        assertNull(repository.activeGoogleAccount.first())

        repository.removeGoogleAccount("alice@gmail.com")
        assertEquals(1, repository.allGoogleAccounts.first().size)
    }

    @Test
    fun `inspectSqlite reports real SQLite version and accurate table counts`() = runBlocking {
        repository.insertRecording(
            AudioRecording(
                title = "SQLite Test",
                fileName = "sqlite_test.wav",
                durationSeconds = 12,
                fileSizeMb = 1.1f,
                localPath = "/tmp/sqlite_test.wav",
                cloudPath = "gdrive:/Z-CORE/sqlite_test.wav"
            )
        )
        repository.insertMacro(
            CommandMacro(
                name = "SQLite Vacuum",
                category = "SQLITE",
                commandText = "sqlite3 audio_sync_hub.db 'VACUUM;'",
                description = "Compact SQLite file"
            )
        )
        repository.logSyncOperation(1L, "upload", "SUCCESS", 100, "1.1 MB")
        repository.saveOrActivateGoogleAccount(
            GoogleAccountEntity(email = "1976ilies@gmail.com", displayName = "Ilies")
        )

        val diag = repository.inspectSqliteDatabase(context)
        assertEquals(AppDatabase.DATABASE_NAME, diag.databaseName)
        assertTrue(diag.sqliteVersion.isNotBlank())
        assertEquals(1, diag.recordingsCount)
        assertEquals(1, diag.macrosCount)
        assertEquals(1, diag.syncLogsCount)
        assertEquals(1, diag.googleAccountsCount)
        assertEquals(3, diag.schemaVersion)
    }

    @Test
    fun `migration 2 to 3 creates google_accounts table cleanly`() {
        val dbName = "migration_test_${System.currentTimeMillis()}.db"
        val helper = FrameworkSQLiteOpenHelperFactory().create(
            androidx.sqlite.db.SupportSQLiteOpenHelper.Configuration.builder(context)
                .name(dbName)
                .callback(object : androidx.sqlite.db.SupportSQLiteOpenHelper.Callback(2) {
                    override fun onCreate(db: SupportSQLiteDatabase) {
                        db.execSQL("CREATE TABLE IF NOT EXISTS audio_recordings (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, title TEXT NOT NULL, fileName TEXT NOT NULL, durationSeconds INTEGER NOT NULL, fileSizeMb REAL NOT NULL, localPath TEXT NOT NULL, cloudPath TEXT NOT NULL, isSynced INTEGER NOT NULL, syncStatus TEXT NOT NULL, sourceStream TEXT NOT NULL, timestamp INTEGER NOT NULL, transcription TEXT NOT NULL, aiSummary TEXT NOT NULL, waveformData TEXT NOT NULL, driveFileId TEXT, driveWebLink TEXT)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS sync_logs (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, recordingId INTEGER, commandExecuted TEXT NOT NULL, status TEXT NOT NULL, progressPercent INTEGER NOT NULL, bytesTransferred TEXT NOT NULL, timestamp INTEGER NOT NULL, errorMessage TEXT)")
                        db.execSQL("CREATE TABLE IF NOT EXISTS command_macros (id INTEGER PRIMARY KEY AUTOINCREMENT NOT NULL, name TEXT NOT NULL, category TEXT NOT NULL, commandText TEXT NOT NULL, description TEXT NOT NULL, isFavorite INTEGER NOT NULL)")
                    }

                    override fun onUpgrade(db: SupportSQLiteDatabase, oldVersion: Int, newVersion: Int) {}
                })
                .build()
        )
        val rawDb = helper.writableDatabase
        AppDatabase.MIGRATION_2_3.migrate(rawDb)
        rawDb.query("SELECT name FROM sqlite_master WHERE type='table' AND name='google_accounts'").use { cursor ->
            assertTrue(cursor.moveToFirst())
        }
        rawDb.close()
        context.deleteDatabase(dbName)
    }
}

package com.example.data.local

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.room.migration.Migration
import androidx.sqlite.db.SupportSQLiteDatabase
import com.example.data.model.AudioRecording
import com.example.data.model.CommandMacro
import com.example.data.model.GoogleAccountEntity
import com.example.data.model.SyncLog
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class SqliteDiagnostics(
    val databaseName: String,
    val sqliteVersion: String,
    val journalMode: String,
    val databaseSizeBytes: Long,
    val recordingsCount: Int,
    val syncLogsCount: Int,
    val macrosCount: Int,
    val googleAccountsCount: Int,
    val schemaVersion: Int = 3
)

@Database(
    entities = [
        AudioRecording::class,
        SyncLog::class,
        CommandMacro::class,
        GoogleAccountEntity::class
    ],
    version = 3,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun audioRecordingDao(): AudioRecordingDao
    abstract fun syncLogDao(): SyncLogDao
    abstract fun commandMacroDao(): CommandMacroDao
    abstract fun googleAccountDao(): GoogleAccountDao

    suspend fun inspectSqlite(context: Context): SqliteDiagnostics = withContext(Dispatchers.IO) {
        val db = openHelper.readableDatabase
        val sqliteVer = db.query("SELECT sqlite_version()").use { c ->
            if (c.moveToFirst()) c.getString(0) else "unknown"
        }
        val journalMode = db.query("PRAGMA journal_mode").use { c ->
            if (c.moveToFirst()) c.getString(0) else "unknown"
        }
        val dbFile = context.applicationContext.getDatabasePath(DATABASE_NAME)
        val walFile = java.io.File("${dbFile.path}-wal")
        val shmFile = java.io.File("${dbFile.path}-shm")
        val totalBytes = (if (dbFile.exists()) dbFile.length() else 0L) +
            (if (walFile.exists()) walFile.length() else 0L) +
            (if (shmFile.exists()) shmFile.length() else 0L)

        SqliteDiagnostics(
            databaseName = DATABASE_NAME,
            sqliteVersion = sqliteVer,
            journalMode = journalMode.uppercase(),
            databaseSizeBytes = totalBytes,
            recordingsCount = audioRecordingDao().getCount(),
            syncLogsCount = syncLogDao().getCount(),
            macrosCount = commandMacroDao().getCount(),
            googleAccountsCount = googleAccountDao().getCount(),
            schemaVersion = 3
        )
    }

    companion object {
        const val DATABASE_NAME = "audio_sync_hub.db"

        @Volatile
        private var INSTANCE: AppDatabase? = null

        val MIGRATION_1_2 = object : Migration(1, 2) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL("ALTER TABLE audio_recordings ADD COLUMN driveFileId TEXT")
                db.execSQL("ALTER TABLE audio_recordings ADD COLUMN driveWebLink TEXT")
            }
        }

        val MIGRATION_2_3 = object : Migration(2, 3) {
            override fun migrate(db: SupportSQLiteDatabase) {
                db.execSQL(
                    """
                    CREATE TABLE IF NOT EXISTS google_accounts (
                        email TEXT NOT NULL PRIMARY KEY,
                        displayName TEXT,
                        photoUrl TEXT,
                        provider TEXT NOT NULL,
                        driveAuthorized INTEGER NOT NULL,
                        driveFolderId TEXT,
                        storageUsedBytes INTEGER NOT NULL,
                        storageLimitBytes INTEGER NOT NULL,
                        isActive INTEGER NOT NULL,
                        lastLoginAt INTEGER NOT NULL
                    )
                    """.trimIndent()
                )
            }
        }

        fun getInstance(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    context.applicationContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .setJournalMode(JournalMode.WRITE_AHEAD_LOGGING)
                    .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                    .build()
                INSTANCE = instance
                instance
            }
        }
    }
}

package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.AudioRecording
import com.example.data.model.CommandMacro
import com.example.data.model.GoogleAccountEntity
import com.example.data.model.SyncLog
import kotlinx.coroutines.flow.Flow

@Dao
interface AudioRecordingDao {
    @Query("SELECT * FROM audio_recordings ORDER BY timestamp DESC")
    fun getAllRecordings(): Flow<List<AudioRecording>>

    @Query("SELECT * FROM audio_recordings WHERE title LIKE '%' || :query || '%' OR fileName LIKE '%' || :query || '%' ORDER BY timestamp DESC")
    fun searchRecordings(query: String): Flow<List<AudioRecording>>

    @Query("SELECT COUNT(*) FROM audio_recordings")
    suspend fun getCount(): Int

    @Query("SELECT COUNT(*) FROM audio_recordings")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM audio_recordings WHERE isSynced = 1")
    fun observeSyncedCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertRecording(recording: AudioRecording): Long

    @Update
    suspend fun updateRecording(recording: AudioRecording)

    @Query("DELETE FROM audio_recordings WHERE id = :id")
    suspend fun deleteRecording(id: Long)
}

@Dao
interface SyncLogDao {
    @Query("SELECT * FROM sync_logs ORDER BY timestamp DESC")
    fun getAllSyncLogs(): Flow<List<SyncLog>>

    @Query("SELECT COUNT(*) FROM sync_logs")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM sync_logs")
    suspend fun getCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertSyncLog(log: SyncLog): Long

    @Update
    suspend fun updateSyncLog(log: SyncLog)

    @Query("DELETE FROM sync_logs")
    suspend fun clearAllLogs()
}

@Dao
interface CommandMacroDao {
    @Query("SELECT * FROM command_macros ORDER BY isFavorite DESC, id ASC")
    fun getAllMacros(): Flow<List<CommandMacro>>

    @Query("SELECT COUNT(*) FROM command_macros")
    suspend fun getCount(): Int

    @Query("SELECT COUNT(*) FROM command_macros")
    fun observeCount(): Flow<Int>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMacro(macro: CommandMacro): Long

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertAll(macros: List<CommandMacro>)

    @Update
    suspend fun updateMacro(macro: CommandMacro)

    @Query("DELETE FROM command_macros WHERE id = :id")
    suspend fun deleteMacro(id: Long)

    @Query("UPDATE command_macros SET isFavorite = :isFavorite WHERE id = :id")
    suspend fun toggleFavorite(id: Long, isFavorite: Boolean)
}

@Dao
interface GoogleAccountDao {
    @Query("SELECT * FROM google_accounts WHERE isActive = 1 ORDER BY lastLoginAt DESC LIMIT 1")
    fun observeActiveAccount(): Flow<GoogleAccountEntity?>

    @Query("SELECT * FROM google_accounts ORDER BY isActive DESC, lastLoginAt DESC")
    fun observeAllAccounts(): Flow<List<GoogleAccountEntity>>

    @Query("SELECT * FROM google_accounts WHERE isActive = 1 ORDER BY lastLoginAt DESC LIMIT 1")
    suspend fun getActiveAccount(): GoogleAccountEntity?

    @Query("SELECT * FROM google_accounts WHERE email = :email LIMIT 1")
    suspend fun getAccountByEmail(email: String): GoogleAccountEntity?

    @Query("SELECT COUNT(*) FROM google_accounts")
    suspend fun getCount(): Int

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertAccount(account: GoogleAccountEntity)

    @Query("UPDATE google_accounts SET isActive = 0")
    suspend fun deactivateAllAccounts()

    @Query("UPDATE google_accounts SET isActive = 1, lastLoginAt = :timestamp WHERE email = :email")
    suspend fun activateAccount(email: String, timestamp: Long)

    @Query("DELETE FROM google_accounts WHERE email = :email")
    suspend fun deleteAccount(email: String)
}

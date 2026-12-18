package com.example

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.cloud.GoogleDriveAuthManager
import com.example.data.local.AppDatabase
import com.example.data.model.GoogleAccountEntity
import com.example.data.repository.AudioRepository
import com.example.data.viewmodel.AudioSyncViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class GalaxyS24RealModeTest {

    private lateinit var context: Context
    private lateinit var database: AppDatabase
    private lateinit var repository: AudioRepository

    @Before
    fun setup() {
        context = ApplicationProvider.getApplicationContext<Application>()
        database = Room.inMemoryDatabaseBuilder(context, AppDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        repository = AudioRepository(database)
    }

    @After
    fun tearDown() {
        database.close()
    }

    @Test
    fun `seedInitialDataIfEmpty provisions 1976ilies account with Galaxy S24 profile and drive authorized`() = runBlocking {
        repository.seedInitialDataIfEmpty(context)

        val activeAccount = repository.getActiveGoogleAccount()
        assertNotNull("Active account should be seeded", activeAccount)
        assertEquals("1976ilies@gmail.com", activeAccount?.email)
        assertEquals("Ilies (Galaxy S24)", activeAccount?.displayName)
        assertTrue("Drive should be authorized", activeAccount?.driveAuthorized == true)
        assertTrue("Account should be active", activeAccount?.isActive == true)

        val allAccounts = repository.getAllGoogleAccounts().first()
        assertTrue("Should contain 1976ilies in saved accounts", allAccounts.any { it.email == "1976ilies@gmail.com" })
    }

    @Test
    fun `GoogleDriveAuthManager restores 1976ilies with Galaxy S24 Real Mode session`() {
        val authManager = GoogleDriveAuthManager(context)
        authManager.restorePersistedSession()

        val state = authManager.accountState.value
        assertTrue("Auth state should be signed in", state.isSignedIn)
        assertEquals("1976ilies@gmail.com", state.email)
        assertEquals("Ilies (Galaxy S24)", state.displayName)
        assertTrue("Drive should be authorized", state.isDriveAuthorized)
        assertTrue("Storage quota should be pre-populated", state.storageLimitBytes > 0L)
    }

    @Test
    fun `AudioSyncViewModel initializes with Galaxy S24 Real Mode and active Drive state`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = AudioSyncViewModel(app)

        val driveState = viewModel.driveAccountState.value
        assertEquals("1976ilies@gmail.com", driveState.email)
        assertTrue(driveState.isSignedIn)
        assertTrue(driveState.isDriveAuthorized)
    }
}

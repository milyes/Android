package com.example

import android.app.Application
import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.data.cloud.GoogleDriveAuthManager
import com.example.data.local.AppDatabase
import com.example.data.repository.AudioRepository
import com.example.data.viewmodel.AudioSyncViewModel
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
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
    fun `seedInitialDataIfEmpty provisions 1976ilies account without fake drive token or quota`() = runBlocking {
        repository.seedInitialDataIfEmpty()

        val activeAccount = repository.getActiveGoogleAccount()
        assertNotNull("Active account should be seeded", activeAccount)
        assertEquals("1976ilies@gmail.com", activeAccount?.email)
        assertEquals("Ilies (Galaxy S24)", activeAccount?.displayName)
        assertFalse("Drive should wait for real OAuth2 authorization", activeAccount?.driveAuthorized == true)
        assertEquals(0L, activeAccount?.storageUsedBytes)
        assertEquals(0L, activeAccount?.storageLimitBytes)
        assertTrue("Account should be active", activeAccount?.isActive == true)

        val allAccounts = repository.allGoogleAccounts.first()
        assertTrue("Should contain 1976ilies in saved accounts", allAccounts.any { it.email == "1976ilies@gmail.com" })
    }

    @Test
    fun `GoogleDriveAuthManager restores 1976ilies with no fake placeholder access token`() = runBlocking {
        val authManager = GoogleDriveAuthManager(context, repository)
        authManager.restorePersistedSession()

        val state = authManager.accountState.value
        assertTrue("Auth state should be signed in with account profile", state.isSignedIn)
        assertEquals("1976ilies@gmail.com", state.email)
        assertEquals("Ilies (Galaxy S24)", state.displayName)
        assertNull("Placeholder access token must not be injected", state.accessToken)
        assertFalse("Drive should not report authorized without a real OAuth2 token", state.isDriveAuthorized)
        assertFalse("hasValidToken must be false without real OAuth2 token", state.hasValidToken)
        assertEquals(0L, state.storageLimitBytes)
    }

    @Test
    fun `AudioSyncViewModel initializes with Galaxy S24 account ready for real OAuth2`() = runBlocking {
        val app = ApplicationProvider.getApplicationContext<Application>()
        val viewModel = AudioSyncViewModel(app)
        // Wait for async session restore
        var waited = 0
        while (viewModel.driveAccountState.value.email == null && waited < 40) {
            kotlinx.coroutines.delay(50)
            waited++
        }

        val driveState = viewModel.driveAccountState.value
        assertEquals("1976ilies@gmail.com", driveState.email)
        assertTrue(driveState.isSignedIn)
        assertNull("No fake token should be present", driveState.accessToken)
        assertFalse("hasValidToken must require a real OAuth2 token", driveState.hasValidToken)
    }
}

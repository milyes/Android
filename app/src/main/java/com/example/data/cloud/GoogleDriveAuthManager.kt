package com.example.data.cloud

import android.content.Context
import android.content.Intent
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.R
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val Context.driveDataStore by preferencesDataStore(name = "drive_auth_prefs")

class GoogleDriveAuthManager(private val context: Context) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val credentialManager = CredentialManager.create(context)

    private val _accountState = MutableStateFlow(DriveAccountState())
    val accountState: StateFlow<DriveAccountState> = _accountState.asStateFlow()

    private val _pendingResolution = MutableStateFlow<android.app.PendingIntent?>(null)
    val pendingResolution: StateFlow<android.app.PendingIntent?> = _pendingResolution.asStateFlow()

    val autoSyncPreference: Flow<Boolean> = context.driveDataStore.data.map { prefs ->
        prefs[KEY_AUTO_SYNC] ?: true
    }

    init {
        scope.launch {
            val prefs = context.driveDataStore.data.first()
            val savedToken = prefs[KEY_ACCESS_TOKEN]
            val savedEmail = prefs[KEY_EMAIL]
            val savedName = prefs[KEY_DISPLAY_NAME]
            val isManual = prefs[KEY_IS_MANUAL] ?: false
            if (!savedToken.isNullOrBlank()) {
                _accountState.update {
                    it.copy(
                        isSignedIn = true,
                        isDriveAuthorized = true,
                        email = savedEmail,
                        displayName = savedName,
                        accessToken = savedToken,
                        isManualToken = isManual
                    )
                }
            }
        }
    }

    suspend fun saveAutoSyncPreference(enabled: Boolean) {
        context.driveDataStore.edit { it[KEY_AUTO_SYNC] = enabled }
    }

    suspend fun signInAndAuthorize(
        activityContext: Context,
        driveScope: String
    ): Result<DriveAccountState> {
        return runCatching {
            val webClientId = context.getString(R.string.google_oauth_web_client_id)
            val option = GetSignInWithGoogleOption.Builder(webClientId).build()
            val req = GetCredentialRequest.Builder().addCredentialOption(option).build()
            val result = credentialManager.getCredential(activityContext, req)
            val cred = result.credential
            if (cred is CustomCredential &&
                cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                val googleId = GoogleIdTokenCredential.createFrom(cred.data)
                _accountState.update {
                    it.copy(
                        isSignedIn = true,
                        email = googleId.id,
                        displayName = googleId.displayName
                    )
                }
                context.driveDataStore.edit {
                    it[KEY_EMAIL] = googleId.id
                    if (!googleId.displayName.isNullOrBlank()) {
                        it[KEY_DISPLAY_NAME] = googleId.displayName!!
                    }
                }
            }
            authorizeGoogleDrive(activityContext, driveScope).getOrThrow()
        }
    }

    suspend fun authorizeGoogleDrive(
        activityContext: Context,
        driveScope: String
    ): Result<DriveAccountState> {
        return runCatching {
            val scopeUri = DrivePathUtils.mapScopeToOAuthUri(driveScope)
            val authReq = AuthorizationRequest.builder()
                .setRequestedScopes(
                    listOf(
                        Scope(scopeUri),
                        Scope("https://www.googleapis.com/auth/userinfo.email")
                    )
                )
                .build()
            val authResult = suspendCancellableCoroutine { cont ->
                Identity.getAuthorizationClient(activityContext)
                    .authorize(authReq)
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resumeWithException(it) }
            }

            if (authResult.hasResolution()) {
                _pendingResolution.value = authResult.pendingIntent
                throw IllegalStateException("Veuillez valider le consentement Google Drive.")
            }

            val token = authResult.accessToken
                ?: throw IllegalStateException("Jeton Google Drive absent")
            persistAuthorizedToken(token, isManual = false)
            _accountState.value
        }
    }

    suspend fun requestDriveAuthorizationSilent(driveScope: String): String? {
        return runCatching {
            val scopeUri = DrivePathUtils.mapScopeToOAuthUri(driveScope)
            val authReq = AuthorizationRequest.builder()
                .setRequestedScopes(listOf(Scope(scopeUri)))
                .build()
            val authResult = suspendCancellableCoroutine { cont ->
                Identity.getAuthorizationClient(context)
                    .authorize(authReq)
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resumeWithException(it) }
            }
            if (!authResult.hasResolution() && !authResult.accessToken.isNullOrBlank()) {
                persistAuthorizedToken(authResult.accessToken!!, isManual = false)
                authResult.accessToken
            } else {
                null
            }
        }.getOrNull()
    }

    suspend fun handleAuthorizationIntentResult(data: Intent?): Result<DriveAccountState> {
        return runCatching {
            if (data == null) throw IllegalStateException("Consentement annulé")
            val authResult = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
            val token = authResult.accessToken ?: throw IllegalStateException("Jeton OAuth2 non reçu")
            persistAuthorizedToken(token, isManual = false)
            _accountState.value
        }
    }

    fun consumePendingResolution() {
        _pendingResolution.value = null
    }

    suspend fun setManualAccessToken(rawToken: String) {
        persistAuthorizedToken(rawToken.removePrefix("Bearer ").trim(), isManual = true)
    }

    fun markTokenInvalid(error: String?) {
        _accountState.update {
            it.copy(
                isDriveAuthorized = false,
                accessToken = null,
                authErrorMessage = error
            )
        }
    }

    suspend fun updateFromDriveAbout(
        email: String?,
        displayName: String?,
        usedBytes: Long,
        limitBytes: Long,
        folderId: String,
        folderPath: String
    ) {
        _accountState.update {
            it.copy(
                isSignedIn = true,
                isDriveAuthorized = true,
                email = email ?: it.email,
                displayName = displayName ?: it.displayName,
                storageUsedBytes = usedBytes,
                storageLimitBytes = limitBytes,
                targetFolderId = folderId,
                targetFolderPath = folderPath,
                authErrorMessage = null
            )
        }
        context.driveDataStore.edit {
            if (!email.isNullOrBlank()) it[KEY_EMAIL] = email
            if (!displayName.isNullOrBlank()) it[KEY_DISPLAY_NAME] = displayName
        }
    }

    suspend fun signOut() {
        runCatching {
            credentialManager.clearCredentialState(ClearCredentialStateRequest())
        }
        context.driveDataStore.edit {
            it.remove(KEY_ACCESS_TOKEN)
            it.remove(KEY_EMAIL)
            it.remove(KEY_DISPLAY_NAME)
            it.remove(KEY_IS_MANUAL)
        }
        _accountState.value = DriveAccountState()
    }

    private suspend fun persistAuthorizedToken(token: String, isManual: Boolean) {
        context.driveDataStore.edit {
            it[KEY_ACCESS_TOKEN] = token
            it[KEY_IS_MANUAL] = isManual
        }
        _accountState.update {
            it.copy(
                isSignedIn = true,
                isDriveAuthorized = true,
                accessToken = token,
                isManualToken = isManual,
                authErrorMessage = null
            )
        }
    }

    companion object {
        private val KEY_ACCESS_TOKEN = stringPreferencesKey("drive_access_token")
        private val KEY_EMAIL = stringPreferencesKey("drive_email")
        private val KEY_DISPLAY_NAME = stringPreferencesKey("drive_display_name")
        private val KEY_IS_MANUAL = booleanPreferencesKey("drive_is_manual")
        private val KEY_AUTO_SYNC = booleanPreferencesKey("drive_auto_sync")
    }
}

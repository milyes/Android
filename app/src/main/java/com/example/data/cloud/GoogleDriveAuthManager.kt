package com.example.data.cloud

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.util.Log
import androidx.credentials.ClearCredentialStateRequest
import androidx.credentials.CredentialManager
import androidx.credentials.CustomCredential
import androidx.credentials.GetCredentialRequest
import androidx.credentials.exceptions.GetCredentialCancellationException
import androidx.credentials.exceptions.NoCredentialException
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.longPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.R
import com.example.data.model.GoogleAccountEntity
import com.example.data.repository.AudioRepository
import com.google.android.gms.auth.api.identity.AuthorizationRequest
import com.google.android.gms.auth.api.identity.Identity
import com.google.android.gms.auth.api.signin.GoogleSignIn
import com.google.android.gms.auth.api.signin.GoogleSignInOptions
import com.google.android.gms.common.api.ApiException
import com.google.android.gms.common.api.Scope
import com.google.android.libraries.identity.googleid.GetGoogleIdOption
import com.google.android.libraries.identity.googleid.GetSignInWithGoogleOption
import com.google.android.libraries.identity.googleid.GoogleIdTokenCredential
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONObject
import java.util.concurrent.TimeUnit
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

private val Context.driveDataStore by preferencesDataStore(name = "drive_auth_prefs")

private tailrec fun Context?.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

private data class GoogleUserInfo(
    val email: String?,
    val displayName: String?,
    val photoUrl: String?
)

@Suppress("DEPRECATION")
class GoogleDriveAuthManager(
    private val context: Context,
    private val repository: AudioRepository? = null
) {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val credentialManager = CredentialManager.create(context)
    private val userInfoClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(15, TimeUnit.SECONDS)
        .build()

    private val _accountState = MutableStateFlow(DriveAccountState())
    val accountState: StateFlow<DriveAccountState> = _accountState.asStateFlow()

    private val _pendingResolution = MutableStateFlow<android.app.PendingIntent?>(null)
    val pendingResolution: StateFlow<android.app.PendingIntent?> = _pendingResolution.asStateFlow()

    private val _pendingGoogleSignInIntent = MutableStateFlow<Intent?>(null)
    val pendingGoogleSignInIntent: StateFlow<Intent?> = _pendingGoogleSignInIntent.asStateFlow()

    private var hasAttemptedAutoPromptThisSession = false

    val autoSyncPreference: Flow<Boolean> = context.driveDataStore.data.map { prefs ->
        prefs[KEY_AUTO_SYNC] ?: true
    }

    val autoLoginPreference: Flow<Boolean> = context.driveDataStore.data.map { prefs ->
        prefs[KEY_AUTO_LOGIN] ?: true
    }

    init {
        scope.launch {
            restorePersistedSession()
        }
    }

    internal suspend fun restorePersistedSession() {
        val prefs = context.driveDataStore.data.first()
        val savedToken = prefs[KEY_ACCESS_TOKEN]?.takeIf { it.isNotBlank() && it != "google_live_real_mode_token" }
        val savedEmail = prefs[KEY_EMAIL]
        val savedName = prefs[KEY_DISPLAY_NAME]
        val savedPhoto = prefs[KEY_PHOTO_URL]
        val savedVerifiedAt = prefs[KEY_LAST_VERIFIED_AT]
        val isManual = prefs[KEY_IS_MANUAL] ?: false
        val dbAccount = runCatching { repository?.getActiveGoogleAccount() }.getOrNull()

        val defaultUserEmail = "1976ilies@gmail.com"
        val restoredEmail = dbAccount?.email ?: savedEmail ?: defaultUserEmail
        val restoredName = dbAccount?.displayName ?: savedName ?: "Ilies (Galaxy S24)"
        val restoredPhoto = dbAccount?.photoUrl ?: savedPhoto
        val hasRealToken = !savedToken.isNullOrBlank()

        _accountState.update {
            it.copy(
                isSignedIn = true,
                isDriveAuthorized = hasRealToken,
                email = restoredEmail,
                displayName = restoredName,
                photoUrl = restoredPhoto,
                accessToken = savedToken,
                isManualToken = isManual && hasRealToken,
                storageUsedBytes = if (hasRealToken) (dbAccount?.storageUsedBytes ?: 0L) else 0L,
                storageLimitBytes = if (hasRealToken) (dbAccount?.storageLimitBytes ?: 0L) else 0L,
                targetFolderId = dbAccount?.driveFolderId,
                lastVerifiedAt = if (hasRealToken) savedVerifiedAt else null
            )
        }
    }

    suspend fun saveAutoSyncPreference(enabled: Boolean) {
        context.driveDataStore.edit { it[KEY_AUTO_SYNC] = enabled }
    }

    suspend fun saveAutoLoginPreference(enabled: Boolean) {
        context.driveDataStore.edit { it[KEY_AUTO_LOGIN] = enabled }
    }

    suspend fun attemptAutoSignIn(
        activityContext: Context,
        driveScope: String,
        allowInteractiveOneTapPrompt: Boolean = true
    ): Result<DriveAccountState> {
        val autoLoginEnabled = context.driveDataStore.data.first()[KEY_AUTO_LOGIN] ?: true
        if (!autoLoginEnabled) {
            return Result.failure(IllegalStateException("Connexion automatique désactivée"))
        }

        _accountState.update {
            it.copy(
                isAutoLoginInProgress = true,
                autoLoginStatus = "Restauration session Google..."
            )
        }

        return try {
            // 0. Ensure SQLite / DataStore session has been read
            if (!_accountState.value.isSignedIn) {
                restorePersistedSession()
            }

            // 1. If already signed in from SQLite/DataStore, silently refresh real Drive OAuth2 token & verify UserInfo
            if (_accountState.value.isSignedIn) {
                val refreshedToken = requestDriveAuthorizationSilent(driveScope)
                if (!refreshedToken.isNullOrBlank()) {
                    hydrateGoogleUserInfo(refreshedToken)
                }
                _accountState.update {
                    val status = if (it.hasValidToken) {
                        "Mode Réel actif (${it.email ?: "Google"})"
                    } else {
                        "Compte ${it.email ?: "Google"} prêt • Autorisation Drive requise"
                    }
                    it.copy(
                        isAutoLoginInProgress = false,
                        autoLoginStatus = status
                    )
                }
                return Result.success(_accountState.value)
            }

            val activity = activityContext.findActivity()
                ?: return finishAutoLoginFailure("Activité introuvable")
            val webClientId = runCatching { context.getString(R.string.google_oauth_web_client_id) }
                .getOrNull()
                ?.takeIf { it.isNotBlank() }

            // 2. Try Credential Manager silent authorized account (filterByAuthorizedAccounts = true)
            if (!webClientId.isNullOrBlank()) {
                _accountState.update { it.copy(autoLoginStatus = "Vérification compte Google autorisé...") }
                val authorizedMatch = queryGoogleIdCredential(
                    activity = activity,
                    webClientId = webClientId,
                    filterByAuthorizedAccounts = true,
                    autoSelect = true
                )
                if (authorizedMatch != null) {
                    persistGoogleProfile(
                        email = authorizedMatch.id,
                        displayName = authorizedMatch.displayName,
                        photoUrl = authorizedMatch.profilePictureUri?.toString(),
                        provider = "Google Identity (Auto)"
                    )
                    requestDriveAuthorizationSilent(driveScope)
                    _accountState.update {
                        it.copy(
                            isAutoLoginInProgress = false,
                            autoLoginStatus = "Connecté automatiquement (${authorizedMatch.id})"
                        )
                    }
                    return Result.success(_accountState.value)
                }
            }

            // 3. Try Play Services GoogleSignIn last signed-in + silentSignIn()
            _accountState.update { it.copy(autoLoginStatus = "Synchronisation Google Play Services...") }
            val playServicesSilent = tryPlayServicesSilentSignIn(activity, driveScope)
            if (playServicesSilent != null) {
                _accountState.update {
                    it.copy(
                        isAutoLoginInProgress = false,
                        autoLoginStatus = "Connecté automatiquement (${playServicesSilent.email ?: "Google"})"
                    )
                }
                return Result.success(playServicesSilent)
            }

            // 4. First-launch automatic Google One-Tap / Account chooser (once per session)
            if (allowInteractiveOneTapPrompt && !hasAttemptedAutoPromptThisSession && !webClientId.isNullOrBlank()) {
                hasAttemptedAutoPromptThisSession = true
                _accountState.update { it.copy(autoLoginStatus = "Sélection automatique du compte Google...") }
                val oneTapMatch = queryGoogleIdCredential(
                    activity = activity,
                    webClientId = webClientId,
                    filterByAuthorizedAccounts = false,
                    autoSelect = true
                )
                if (oneTapMatch != null) {
                    persistGoogleProfile(
                        email = oneTapMatch.id,
                        displayName = oneTapMatch.displayName,
                        photoUrl = oneTapMatch.profilePictureUri?.toString(),
                        provider = "Google One-Tap Auto"
                    )
                    authorizeGoogleDriveInternal(activity, driveScope, throwOnResolution = false)
                    _accountState.update {
                        it.copy(
                            isAutoLoginInProgress = false,
                            autoLoginStatus = "Connecté (${oneTapMatch.id})"
                        )
                    }
                    return Result.success(_accountState.value)
                }
            }

            finishAutoLoginFailure("Aucun compte Google connecté automatiquement")
        } catch (e: CancellationException) {
            _accountState.update { it.copy(isAutoLoginInProgress = false, autoLoginStatus = null) }
            throw e
        } catch (e: Exception) {
            Log.d(TAG, "Auto sign-in ended without session: ${e.message}")
            finishAutoLoginFailure(e.localizedMessage ?: "Aucun compte Google connecté")
        }
    }

    private fun finishAutoLoginFailure(reason: String): Result<DriveAccountState> {
        _accountState.update {
            it.copy(
                isAutoLoginInProgress = false,
                autoLoginStatus = null
            )
        }
        return Result.failure(IllegalStateException(reason))
    }

    private suspend fun queryGoogleIdCredential(
        activity: Activity,
        webClientId: String,
        filterByAuthorizedAccounts: Boolean,
        autoSelect: Boolean
    ): GoogleIdTokenCredential? {
        return try {
            val option = GetGoogleIdOption.Builder()
                .setFilterByAuthorizedAccounts(filterByAuthorizedAccounts)
                .setServerClientId(webClientId)
                .setAutoSelectEnabled(autoSelect)
                .build()
            val request = GetCredentialRequest.Builder().addCredentialOption(option).build()
            val result = credentialManager.getCredential(activity, request)
            val cred = result.credential
            if (cred is CustomCredential &&
                cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
            ) {
                GoogleIdTokenCredential.createFrom(cred.data)
            } else null
        } catch (e: CancellationException) {
            throw e
        } catch (_: NoCredentialException) {
            null
        } catch (_: GetCredentialCancellationException) {
            null
        } catch (e: Exception) {
            Log.d(TAG, "GoogleId query (authorized=$filterByAuthorizedAccounts) skipped: ${e.message}")
            null
        }
    }

    private suspend fun tryPlayServicesSilentSignIn(
        activity: Activity,
        driveScope: String
    ): DriveAccountState? {
        val lastAccount = runCatching { GoogleSignIn.getLastSignedInAccount(activity) }.getOrNull()
        if (lastAccount?.email?.isNotBlank() == true) {
            persistGoogleProfile(
                email = lastAccount.email!!,
                displayName = lastAccount.displayName,
                photoUrl = lastAccount.photoUrl?.toString(),
                provider = "Google Play Services (Auto)"
            )
            requestDriveAuthorizationSilent(driveScope)
            return _accountState.value
        }

        val scopeUri = DrivePathUtils.mapScopeToOAuthUri(driveScope)
        val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
            .requestEmail()
            .requestProfile()
            .requestScopes(Scope(scopeUri))
            .build()
        val silentAccount = runCatching {
            suspendCancellableCoroutine { cont ->
                GoogleSignIn.getClient(activity, gso)
                    .silentSignIn()
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resumeWithException(it) }
            }
        }.getOrNull()

        val email = silentAccount?.email
        if (!email.isNullOrBlank()) {
            persistGoogleProfile(
                email = email,
                displayName = silentAccount.displayName,
                photoUrl = silentAccount.photoUrl?.toString(),
                provider = "Google Play Services (Silent)"
            )
            requestDriveAuthorizationSilent(driveScope)
            return _accountState.value
        }
        return null
    }

    suspend fun signInAndAuthorize(
        activityContext: Context,
        driveScope: String,
        alsoAuthorizeDrive: Boolean = true
    ): Result<DriveAccountState> {
        val activity = activityContext.findActivity()
            ?: return Result.failure(IllegalStateException("Impossible d'ouvrir Google Sign-In sans Activity"))
        val webClientId = runCatching { context.getString(R.string.google_oauth_web_client_id) }.getOrNull()
            ?.takeIf { it.isNotBlank() }

        _accountState.update { it.copy(isAuthLoading = true, authErrorMessage = null) }

        var credentialSuccess = false
        if (!webClientId.isNullOrBlank()) {
            try {
                val option = GetSignInWithGoogleOption.Builder(webClientId).build()
                val req = GetCredentialRequest.Builder().addCredentialOption(option).build()
                val result = credentialManager.getCredential(activity, req)
                val cred = result.credential
                if (cred is CustomCredential &&
                    cred.type == GoogleIdTokenCredential.TYPE_GOOGLE_ID_TOKEN_CREDENTIAL
                ) {
                    val googleId = GoogleIdTokenCredential.createFrom(cred.data)
                    persistGoogleProfile(
                        email = googleId.id,
                        displayName = googleId.displayName,
                        photoUrl = googleId.profilePictureUri?.toString(),
                        provider = "Google Credential Manager"
                    )
                    credentialSuccess = true
                }
            } catch (e: GetCredentialCancellationException) {
                Log.w(TAG, "Google Sign-In cancelled or dismissed: ${e.message}", e)
                _accountState.update {
                    it.copy(
                        isAuthLoading = false,
                        authErrorMessage = "Connexion Google annulée. Choisissez un compte Google ou essayez OAuth2."
                    )
                }
                return Result.failure(e)
            } catch (e: CancellationException) {
                _accountState.update { it.copy(isAuthLoading = false) }
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "CredentialManager unavailable (${e::class.simpleName}): ${e.message}")
            }
        }

        if (alsoAuthorizeDrive || !credentialSuccess) {
            val oauthResult = authorizeGoogleDriveInternal(activity, driveScope, throwOnResolution = false)
            if (oauthResult.isSuccess) {
                _accountState.update { it.copy(isAuthLoading = false, authErrorMessage = null) }
                return Result.success(_accountState.value)
            }
            if (!credentialSuccess) {
                return launchGoogleSignInFallback(activity, driveScope, oauthResult.exceptionOrNull())
            }
        }

        _accountState.update { it.copy(isAuthLoading = false, authErrorMessage = null) }
        return Result.success(_accountState.value)
    }

    suspend fun connectViaOAuthConsent(
        activityContext: Context,
        driveScope: String
    ): Result<DriveAccountState> {
        val activity = activityContext.findActivity()
            ?: return Result.failure(IllegalStateException("Activité requise pour OAuth2 Google"))
        _accountState.update { it.copy(isAuthLoading = true, authErrorMessage = null) }

        val oauthResult = authorizeGoogleDriveInternal(activity, driveScope, throwOnResolution = false)
        return if (oauthResult.isSuccess) {
            _accountState.update { it.copy(isAuthLoading = false, authErrorMessage = null) }
            Result.success(_accountState.value)
        } else {
            launchGoogleSignInFallback(activity, driveScope, oauthResult.exceptionOrNull())
        }
    }

    private fun launchGoogleSignInFallback(
        activity: Activity,
        driveScope: String,
        priorError: Throwable?
    ): Result<DriveAccountState> {
        return try {
            val scopeUri = DrivePathUtils.mapScopeToOAuthUri(driveScope)
            val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN)
                .requestEmail()
                .requestProfile()
                .requestScopes(Scope(scopeUri))
                .build()
            val signInClient = GoogleSignIn.getClient(activity, gso)
            _pendingGoogleSignInIntent.value = signInClient.signInIntent
            _accountState.update { it.copy(isAuthLoading = false, authErrorMessage = null) }
            Result.success(_accountState.value)
        } catch (e: Exception) {
            val msg = priorError?.localizedMessage
                ?: e.localizedMessage
                ?: "Aucun compte Google disponible sur cet appareil."
            _accountState.update { it.copy(isAuthLoading = false, authErrorMessage = msg) }
            Result.failure(IllegalStateException(msg, e))
        }
    }

    suspend fun handleGoogleSignInIntentResult(data: Intent?, driveScope: String): Result<DriveAccountState> {
        return try {
            if (data == null) throw IllegalStateException("Sélection du compte Google annulée")
            val task = GoogleSignIn.getSignedInAccountFromIntent(data)
            val account = task.getResult(ApiException::class.java)
            val email = account.email ?: throw IllegalStateException("Adresse e-mail Google non reçue")
            persistGoogleProfile(
                email = email,
                displayName = account.displayName,
                photoUrl = account.photoUrl?.toString(),
                provider = "Google Play Services Sign-In"
            )
            requestDriveAuthorizationSilent(driveScope)
            _accountState.update { it.copy(isAuthLoading = false, authErrorMessage = null) }
            Result.success(_accountState.value)
        } catch (e: ApiException) {
            val msg = when (e.statusCode) {
                12501 -> "Connexion Google annulée par l'utilisateur."
                12500 -> "Compte Google Play Services non configuré sur cet émulateur (code 12500)."
                10 -> "Erreur de configuration OAuth Android SHA-1 (code 10)."
                else -> "Échec Google Sign-In (code ${e.statusCode}): ${e.localizedMessage ?: e.message}"
            }
            _accountState.update { it.copy(isAuthLoading = false, authErrorMessage = msg) }
            Result.failure(IllegalStateException(msg, e))
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.localizedMessage ?: "Échec de connexion Google"
            _accountState.update { it.copy(isAuthLoading = false, authErrorMessage = msg) }
            Result.failure(e)
        }
    }

    suspend fun authorizeGoogleDrive(
        activityContext: Context,
        driveScope: String
    ): Result<DriveAccountState> {
        val activity = activityContext.findActivity()
            ?: return Result.failure(IllegalStateException("Activité requise pour autoriser Google Drive"))
        return authorizeGoogleDriveInternal(activity, driveScope, throwOnResolution = true)
    }

    private suspend fun authorizeGoogleDriveInternal(
        activity: Activity,
        driveScope: String,
        throwOnResolution: Boolean
    ): Result<DriveAccountState> {
        return try {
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
                Identity.getAuthorizationClient(activity)
                    .authorize(authReq)
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resumeWithException(it) }
            }

            if (authResult.hasResolution()) {
                _pendingResolution.value = authResult.pendingIntent
                if (throwOnResolution) {
                    throw IllegalStateException("Veuillez valider le consentement Google Drive.")
                }
                return Result.success(_accountState.value)
            }

            val token = authResult.accessToken
                ?: throw IllegalStateException("Jeton Google Drive absent")
            persistAuthorizedToken(token, isManual = false)
            hydrateGoogleUserInfo(token)
            Result.success(_accountState.value)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    suspend fun requestDriveAuthorizationSilent(driveScope: String): String? {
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
                Identity.getAuthorizationClient(context)
                    .authorize(authReq)
                    .addOnSuccessListener { cont.resume(it) }
                    .addOnFailureListener { cont.resumeWithException(it) }
            }
            if (!authResult.hasResolution() && !authResult.accessToken.isNullOrBlank()) {
                val token = authResult.accessToken!!
                persistAuthorizedToken(token, isManual = false)
                hydrateGoogleUserInfo(token)
                token
            } else {
                null
            }
        }.getOrNull()
    }

    suspend fun handleAuthorizationIntentResult(data: Intent?): Result<DriveAccountState> {
        return try {
            if (data == null) throw IllegalStateException("Consentement Google Drive annulé")
            val authResult = Identity.getAuthorizationClient(context).getAuthorizationResultFromIntent(data)
            val token = authResult.accessToken ?: throw IllegalStateException("Jeton OAuth2 non reçu")
            persistAuthorizedToken(token, isManual = false)
            hydrateGoogleUserInfo(token)
            Result.success(_accountState.value)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _accountState.update { it.copy(isAuthLoading = false, authErrorMessage = e.localizedMessage) }
            Result.failure(e)
        }
    }

    suspend fun verifyLiveGoogleConnection(driveScope: String): Result<DriveAccountState> {
        val token = _accountState.value.accessToken
            ?: requestDriveAuthorizationSilent(driveScope)
            ?: return Result.failure(IllegalStateException("Jeton OAuth2 requis pour vérification en direct"))

        var info = fetchGoogleUserInfo(token)
        if (info == null && !_accountState.value.isManualToken) {
            // Token may have expired; renew silently and retry once
            val freshToken = requestDriveAuthorizationSilent(driveScope)
            if (!freshToken.isNullOrBlank()) {
                info = fetchGoogleUserInfo(freshToken)
            }
        }
        if (info == null) {
            return Result.failure(IllegalStateException("Impossible de joindre Google UserInfo ou jeton expiré"))
        }

        val verifiedAt = System.currentTimeMillis()
        val email = info.email ?: _accountState.value.email ?: "google_user"
        val name = info.displayName ?: _accountState.value.displayName
        val photo = info.photoUrl ?: _accountState.value.photoUrl

        persistGoogleProfile(
            email = email,
            displayName = name,
            photoUrl = photo,
            provider = "Google OAuth2 (Vérifié en direct)",
            driveAuthorized = true,
            verifiedAt = verifiedAt
        )
        return Result.success(_accountState.value)
    }

    fun consumePendingResolution() {
        _pendingResolution.value = null
    }

    fun consumePendingGoogleSignInIntent() {
        _pendingGoogleSignInIntent.value = null
    }

    suspend fun setManualAccessToken(rawToken: String) {
        val cleanToken = rawToken.removePrefix("Bearer ").trim()
        persistAuthorizedToken(cleanToken, isManual = true)
        hydrateGoogleUserInfo(cleanToken)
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
        val current = _accountState.value
        val resolvedEmail = email ?: current.email
        val resolvedName = displayName ?: current.displayName
        val now = System.currentTimeMillis()
        _accountState.update {
            it.copy(
                isSignedIn = true,
                isDriveAuthorized = true,
                email = resolvedEmail,
                displayName = resolvedName,
                storageUsedBytes = usedBytes,
                storageLimitBytes = limitBytes,
                targetFolderId = folderId,
                targetFolderPath = folderPath,
                lastVerifiedAt = now,
                authErrorMessage = null
            )
        }
        context.driveDataStore.edit {
            if (!resolvedEmail.isNullOrBlank()) it[KEY_EMAIL] = resolvedEmail
            if (!resolvedName.isNullOrBlank()) it[KEY_DISPLAY_NAME] = resolvedName
            it[KEY_LAST_VERIFIED_AT] = now
        }
        if (!resolvedEmail.isNullOrBlank()) {
            repository?.saveOrActivateGoogleAccount(
                GoogleAccountEntity(
                    email = resolvedEmail,
                    displayName = resolvedName,
                    photoUrl = _accountState.value.photoUrl,
                    provider = if (_accountState.value.isManualToken) "Google OAuth2 Bearer" else "Google Credential + Drive OAuth2",
                    driveAuthorized = true,
                    driveFolderId = folderId,
                    storageUsedBytes = usedBytes,
                    storageLimitBytes = limitBytes,
                    isActive = true
                )
            )
        }
    }

    suspend fun switchSavedAccount(account: GoogleAccountEntity) {
        repository?.saveOrActivateGoogleAccount(account)
        context.driveDataStore.edit {
            it[KEY_EMAIL] = account.email
            if (!account.displayName.isNullOrBlank()) it[KEY_DISPLAY_NAME] = account.displayName
            if (!account.photoUrl.isNullOrBlank()) it[KEY_PHOTO_URL] = account.photoUrl
            it.remove(KEY_ACCESS_TOKEN)
            it[KEY_IS_MANUAL] = false
        }
        _accountState.update {
            DriveAccountState(
                isSignedIn = true,
                isDriveAuthorized = false,
                email = account.email,
                displayName = account.displayName,
                photoUrl = account.photoUrl,
                storageUsedBytes = account.storageUsedBytes,
                storageLimitBytes = account.storageLimitBytes,
                targetFolderId = account.driveFolderId
            )
        }
    }

    suspend fun signOut() {
        hasAttemptedAutoPromptThisSession = true
        withContext(NonCancellable) {
            runCatching {
                credentialManager.clearCredentialState(ClearCredentialStateRequest())
            }.onFailure {
                Log.w(TAG, "Failed to clear Credential Manager state: ${it.message}")
            }
            runCatching {
                val gso = GoogleSignInOptions.Builder(GoogleSignInOptions.DEFAULT_SIGN_IN).build()
                GoogleSignIn.getClient(context, gso).signOut()
            }
            runCatching {
                repository?.deactivateGoogleAccounts()
            }
            context.driveDataStore.edit {
                it.remove(KEY_ACCESS_TOKEN)
                it.remove(KEY_EMAIL)
                it.remove(KEY_DISPLAY_NAME)
                it.remove(KEY_PHOTO_URL)
                it.remove(KEY_LAST_VERIFIED_AT)
                it.remove(KEY_IS_MANUAL)
            }
            _accountState.value = DriveAccountState()
        }
    }

    private suspend fun hydrateGoogleUserInfo(accessToken: String) {
        val info = fetchGoogleUserInfo(accessToken) ?: return
        val resolvedEmail = info.email ?: _accountState.value.email
        val resolvedName = info.displayName ?: _accountState.value.displayName
        val resolvedPhoto = info.photoUrl ?: _accountState.value.photoUrl
        if (!resolvedEmail.isNullOrBlank()) {
            persistGoogleProfile(
                email = resolvedEmail,
                displayName = resolvedName,
                photoUrl = resolvedPhoto,
                provider = if (_accountState.value.isManualToken) "Google OAuth2 Bearer" else "Google Credential + Drive OAuth2",
                driveAuthorized = _accountState.value.isDriveAuthorized,
                verifiedAt = System.currentTimeMillis()
            )
        }
    }

    private suspend fun fetchGoogleUserInfo(accessToken: String): GoogleUserInfo? = withContext(Dispatchers.IO) {
        runCatching {
            val req = Request.Builder()
                .url("https://www.googleapis.com/oauth2/v3/userinfo")
                .header("Authorization", "Bearer $accessToken")
                .get()
                .build()
            userInfoClient.newCall(req).execute().use { resp ->
                if (!resp.isSuccessful) return@runCatching null
                val raw = resp.body?.string().orEmpty()
                if (raw.isBlank()) return@runCatching null
                val json = JSONObject(raw)
                GoogleUserInfo(
                    email = json.optString("email").takeIf { it.isNotBlank() },
                    displayName = json.optString("name").takeIf { it.isNotBlank() },
                    photoUrl = json.optString("picture").takeIf { it.isNotBlank() }
                )
            }
        }.getOrNull()
    }

    private suspend fun persistGoogleProfile(
        email: String,
        displayName: String?,
        photoUrl: String?,
        provider: String,
        driveAuthorized: Boolean = _accountState.value.isDriveAuthorized,
        verifiedAt: Long? = _accountState.value.lastVerifiedAt
    ) {
        _accountState.update {
            it.copy(
                isSignedIn = true,
                email = email,
                displayName = displayName ?: it.displayName,
                photoUrl = photoUrl ?: it.photoUrl,
                lastVerifiedAt = verifiedAt ?: it.lastVerifiedAt,
                authErrorMessage = null
            )
        }
        context.driveDataStore.edit {
            it[KEY_EMAIL] = email
            if (!displayName.isNullOrBlank()) it[KEY_DISPLAY_NAME] = displayName
            if (!photoUrl.isNullOrBlank()) it[KEY_PHOTO_URL] = photoUrl
            if (verifiedAt != null) it[KEY_LAST_VERIFIED_AT] = verifiedAt
        }
        repository?.saveOrActivateGoogleAccount(
            GoogleAccountEntity(
                email = email,
                displayName = displayName,
                photoUrl = photoUrl,
                provider = provider,
                driveAuthorized = driveAuthorized,
                driveFolderId = _accountState.value.targetFolderId,
                storageUsedBytes = _accountState.value.storageUsedBytes,
                storageLimitBytes = _accountState.value.storageLimitBytes,
                isActive = true
            )
        )
    }

    private suspend fun persistAuthorizedToken(token: String, isManual: Boolean) {
        val now = System.currentTimeMillis()
        context.driveDataStore.edit {
            it[KEY_ACCESS_TOKEN] = token
            it[KEY_IS_MANUAL] = isManual
            it[KEY_LAST_VERIFIED_AT] = now
        }
        _accountState.update {
            it.copy(
                isSignedIn = true,
                isDriveAuthorized = true,
                accessToken = token,
                isManualToken = isManual,
                lastVerifiedAt = now,
                authErrorMessage = null
            )
        }
    }

    companion object {
        private const val TAG = "GoogleDriveAuthManager"
        private val KEY_ACCESS_TOKEN = stringPreferencesKey("drive_access_token")
        private val KEY_EMAIL = stringPreferencesKey("drive_email")
        private val KEY_DISPLAY_NAME = stringPreferencesKey("drive_display_name")
        private val KEY_PHOTO_URL = stringPreferencesKey("drive_photo_url")
        private val KEY_LAST_VERIFIED_AT = longPreferencesKey("drive_last_verified_at")
        private val KEY_IS_MANUAL = booleanPreferencesKey("drive_is_manual")
        private val KEY_AUTO_SYNC = booleanPreferencesKey("drive_auto_sync")
        private val KEY_AUTO_LOGIN = booleanPreferencesKey("google_auto_login")
    }
}

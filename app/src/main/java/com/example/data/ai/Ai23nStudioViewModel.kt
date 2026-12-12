package com.example.data.ai

import android.app.Application
import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.provider.OpenableColumns
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.File
import java.util.Locale
import java.util.concurrent.TimeUnit

data class Ia22VisionUiState(
    val bitmap: Bitmap? = null,
    val sourceBadge: String = "AUTO: INIT",
    val sourceLabel: String = "Aucune image active",
    val brightness: Float = 1.0f,
    val contrast: Float = 1.0f,
    val referenceSignature: List<Float> = emptyList(),
    val matchResult: VisionMatchResult? = null,
    val ipAddress: String = "192.168.2.10:8080",
    val isScanningNetwork: Boolean = false,
    val discoveredIps: List<String> = emptyList(),
    val networkScanLog: String = "Prêt pour scan 192.168.2.x...",
    val statusMessage: String = "Initialisation locale prête.",
    val faceStatusMessage: String = "Aucune référence enregistrée.",
    val lastExportedBinFile: File? = null
)

data class ForensicUiState(
    val snapshot: ForensicVaultSnapshot = ForensicVaultSnapshot(),
    val isBusy: Boolean = false,
    val statusMessage: String = "Importez vos fichiers HTML/JSON/TXT...",
    val sealStatusMessage: String? = null,
    val sealIsError: Boolean = false,
    val unlockStatusMessage: String? = null,
    val unlockIsError: Boolean = false,
    val unlockedVault: UnlockedForensicVault? = null,
    val lastExportedFile: File? = null
)

class Ai23nStudioViewModel(application: Application) : AndroidViewModel(application) {

    private val prefs = application.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    private val probeClient = OkHttpClient.Builder()
        .connectTimeout(900, TimeUnit.MILLISECONDS)
        .readTimeout(1500, TimeUnit.MILLISECONDS)
        .build()

    private val _visionState = MutableStateFlow(loadInitialVisionState())
    val visionState: StateFlow<Ia22VisionUiState> = _visionState.asStateFlow()

    private val _forensicState = MutableStateFlow(ForensicUiState())
    val forensicState: StateFlow<ForensicUiState> = _forensicState.asStateFlow()

    private fun loadInitialVisionState(): Ia22VisionUiState {
        val saved = prefs.getString(KEY_FACE_SIGNATURE, null)
        val parsed = saved?.split(",")
            ?.mapNotNull { it.trim().toFloatOrNull() }
            ?.takeIf { it.size == 16 }
            .orEmpty()
        val msg = if (parsed.size == 16) {
            "Référence enregistrée en mémoire locale (16 pts)."
        } else {
            "Aucune référence enregistrée."
        }
        return Ia22VisionUiState(
            referenceSignature = parsed,
            faceStatusMessage = msg
        )
    }

    fun setVisionCapturedBitmap(bitmap: Bitmap) {
        _visionState.update {
            it.copy(
                bitmap = bitmap,
                sourceBadge = "CAMERA",
                sourceLabel = "Capture Caméra (${bitmap.width}x${bitmap.height})",
                matchResult = null,
                statusMessage = "Capture caméra chargée localement."
            )
        }
    }

    fun loadVisionImageFromUri(uri: Uri) {
        viewModelScope.launch {
            val context = getApplication<Application>()
            val decoded = withContext(Dispatchers.IO) {
                runCatching { decodeSampledBitmapFromUri(context, uri, maxSizePx = 1280) }.getOrNull()
            }
            val fileName = withContext(Dispatchers.IO) { resolveDisplayName(context, uri) }
            if (decoded != null) {
                _visionState.update {
                    it.copy(
                        bitmap = decoded,
                        sourceBadge = "UPLOAD",
                        sourceLabel = "$fileName (${decoded.width}x${decoded.height})",
                        matchResult = null,
                        statusMessage = "Image importée hors-ligne: $fileName"
                    )
                }
            } else {
                _visionState.update {
                    it.copy(
                        sourceBadge = "ERREUR",
                        statusMessage = "Impossible de décoder l'image sélectionnée."
                    )
                }
            }
        }
    }

    fun updateBrightness(value: Float) {
        _visionState.update { it.copy(brightness = value.coerceIn(0.5f, 1.5f)) }
    }

    fun updateContrast(value: Float) {
        _visionState.update { it.copy(contrast = value.coerceIn(0.5f, 1.8f)) }
    }

    fun updateIpAddress(ip: String) {
        _visionState.update { it.copy(ipAddress = ip) }
    }

    fun registerVisionFaceSignature() {
        val currentBitmap = _visionState.value.bitmap
        if (currentBitmap == null) {
            _visionState.update {
                it.copy(faceStatusMessage = "Chargez une photo ou image avant d'enregistrer.")
            }
            return
        }
        viewModelScope.launch {
            val sig = withContext(Dispatchers.Default) {
                Ai23nNativeEngine.extract16PointSignature(currentBitmap)
            }
            prefs.edit()
                .putString(KEY_FACE_SIGNATURE, sig.joinToString(","))
                .apply()

            _visionState.update {
                it.copy(
                    referenceSignature = sig,
                    matchResult = VisionMatchResult(100f, true, sig),
                    faceStatusMessage = "Visage enregistré en local (signature 16 pts).",
                    statusMessage = "Signature faciale sauvegardée hors-ligne."
                )
            }
        }
    }

    fun recognizeVisionFaceSignature() {
        val state = _visionState.value
        val currentBitmap = state.bitmap
        if (currentBitmap == null) {
            _visionState.update {
                it.copy(faceStatusMessage = "Aucune image active à analyser.")
            }
            return
        }
        if (state.referenceSignature.size != 16) {
            _visionState.update {
                it.copy(faceStatusMessage = "Enregistrez d'abord un visage de référence.")
            }
            return
        }
        viewModelScope.launch {
            val match = withContext(Dispatchers.Default) {
                val candidate = Ai23nNativeEngine.extract16PointSignature(currentBitmap)
                Ai23nNativeEngine.compareSignatures(state.referenceSignature, candidate)
            }
            val pctText = String.format(Locale.US, "%.1f%%", match.scorePercent)
            val verdict = if (match.isMatch) {
                "CORRESPONDANCE CONFIRMÉE ($pctText)"
            } else {
                "NON IDENTIFIÉ ($pctText)"
            }
            _visionState.update {
                it.copy(
                    matchResult = match,
                    faceStatusMessage = verdict,
                    statusMessage = "Analyse IA22 Vision terminée: $verdict"
                )
            }
        }
    }

    fun clearVisionFaceSignature() {
        prefs.edit().remove(KEY_FACE_SIGNATURE).apply()
        _visionState.update {
            it.copy(
                referenceSignature = emptyList(),
                matchResult = null,
                faceStatusMessage = "Référence effacée.",
                statusMessage = "Mémoire faciale locale purgée."
            )
        }
    }

    fun scanLocalNetwork192() {
        if (_visionState.value.isScanningNetwork) return
        _visionState.update {
            it.copy(
                isScanningNetwork = true,
                networkScanLog = "Scan local 192.168.2.x en cours (port 8080)...",
                statusMessage = "Recherche caméras IP 192.168.2.x..."
            )
        }
        viewModelScope.launch {
            val ends = listOf(10, 11, 12, 20, 50, 100)
            val found = mutableListOf<String>()
            val logLines = mutableListOf<String>()

            withContext(Dispatchers.IO) {
                for (end in ends) {
                    val hostPort = "192.168.2.$end:8080"
                    val ok = probeCameraEndpoint(hostPort)
                    if (ok) {
                        found.add(hostPort)
                        logLines.add("[DÉTECTÉ] http://$hostPort/shot.jpg")
                    } else {
                        logLines.add("[TIMED OUT] $hostPort")
                    }
                }
            }

            val summary = if (found.isEmpty()) {
                "Aucune caméra IP 192.168.2.x active détectée.\n" + logLines.joinToString("\n")
            } else {
                "Caméras détectées: ${found.joinToString(", ")}\n" + logLines.joinToString("\n")
            }

            _visionState.update {
                it.copy(
                    isScanningNetwork = false,
                    discoveredIps = found,
                    ipAddress = found.firstOrNull() ?: it.ipAddress,
                    networkScanLog = summary,
                    sourceBadge = if (found.isNotEmpty()) "IP: ${found.first()}" else "AUTO: OFFLINE",
                    statusMessage = if (found.isNotEmpty()) {
                        "${found.size} caméra(s) IP détectée(s)"
                    } else {
                        "Scan terminé — aucune caméra 192.168.2.x joignable."
                    }
                )
            }
        }
    }

    fun fetchIpCameraFrame(rawIp: String) {
        val cleanIp = rawIp.trim()
            .removePrefix("http://")
            .removePrefix("https://")
            .trimEnd('/')
        if (cleanIp.isBlank()) {
            _visionState.update { it.copy(statusMessage = "Adresse IP caméra requise.") }
            return
        }

        _visionState.update {
            it.copy(
                ipAddress = cleanIp,
                statusMessage = "Connexion à http://$cleanIp/shot.jpg..."
            )
        }

        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val req = Request.Builder()
                        .url("http://$cleanIp/shot.jpg")
                        .get()
                        .build()
                    probeClient.newCall(req).execute().use { resp ->
                        if (!resp.isSuccessful) {
                            throw IllegalStateException("HTTP ${resp.code}")
                        }
                        val bytes = resp.body?.bytes()
                            ?: throw IllegalStateException("Réponse vide")
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                            ?: throw IllegalStateException("Image MJPEG/JPEG invalide")
                    }
                }
            }

            result.onSuccess { bmp ->
                _visionState.update {
                    it.copy(
                        bitmap = bmp,
                        sourceBadge = "IP: $cleanIp",
                        sourceLabel = "Flux IP http://$cleanIp/shot.jpg",
                        matchResult = null,
                        statusMessage = "Image IP capturée depuis $cleanIp"
                    )
                }
            }.onFailure { err ->
                _visionState.update {
                    it.copy(
                        sourceBadge = "IP: HORS LIGNE",
                        statusMessage = "Échec connexion $cleanIp (${err.message ?: "injoignable"})"
                    )
                }
            }
        }
    }

    fun exportIa22BinPackage() {
        viewModelScope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val context = getApplication<Application>()
                    val assetHtml = context.assets
                        .open("aistudio/ai23n-ia22-vision__1__1be965c9.html")
                        .bufferedReader()
                        .use { it.readText() }
                    val binBytes = Ai23nNativeEngine.buildIa22BinaryPackage(assetHtml)
                    val outDir = File(context.filesDir, "storage").apply { mkdirs() }
                    val outFile = File(outDir, "ai23n-ia22-vision.bin")
                    outFile.writeBytes(binBytes)
                    outFile
                }
            }
            result.onSuccess { file ->
                _visionState.update {
                    it.copy(
                        lastExportedBinFile = file,
                        statusMessage = "Binaire .BIN exporté: ${file.name} (${file.length() / 1024} KB)"
                    )
                }
            }.onFailure { err ->
                _visionState.update {
                    it.copy(statusMessage = "Erreur export .BIN: ${err.message}")
                }
            }
        }
    }

    fun ingestForensicDocuments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        _forensicState.update {
            it.copy(isBusy = true, statusMessage = "Ingestion SHA-256 & masquage PII en cours...")
        }
        viewModelScope.launch {
            val context = getApplication<Application>()
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val loaded = mutableListOf<Pair<String, ByteArray>>()
                    for (uri in uris) {
                        val name = resolveDisplayName(context, uri)
                        val bytes = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                            ?: continue
                        loaded.add(name to bytes)
                    }
                    Ai23nNativeEngine.ingestFiles(_forensicState.value.snapshot, loaded)
                }
            }
            result.onSuccess { updated ->
                _forensicState.update {
                    it.copy(
                        snapshot = updated,
                        isBusy = false,
                        statusMessage = "${updated.rawContents.size} fichier(s) indexé(s) • Merkle: ${updated.merkleRoot.take(12)}..."
                    )
                }
            }.onFailure { err ->
                _forensicState.update {
                    it.copy(
                        isBusy = false,
                        statusMessage = "Erreur ingestion: ${err.message}"
                    )
                }
            }
        }
    }

    fun purgeForensicRam() {
        _forensicState.value = ForensicUiState(statusMessage = "RAM purgée.")
    }

    fun exportForensicReportMd() {
        val snap = _forensicState.value.snapshot
        if (snap.rawContents.isEmpty()) {
            _forensicState.update { it.copy(statusMessage = "Importez d'abord des fichiers.") }
            return
        }
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                val outDir = File(getApplication<Application>().filesDir, "storage").apply { mkdirs() }
                val outFile = File(outDir, "AI23N_REPORT.md")
                outFile.writeText(Ai23nNativeEngine.buildMarkdownReport(snap))
                outFile
            }
            _forensicState.update {
                it.copy(
                    lastExportedFile = file,
                    statusMessage = "Rapport exporté: ${file.name} (${file.length()} B)"
                )
            }
        }
    }

    fun exportForensicManifestJson() {
        val snap = _forensicState.value.snapshot
        if (snap.rawContents.isEmpty()) {
            _forensicState.update { it.copy(statusMessage = "Importez d'abord des fichiers.") }
            return
        }
        viewModelScope.launch {
            val file = withContext(Dispatchers.IO) {
                val outDir = File(getApplication<Application>().filesDir, "storage").apply { mkdirs() }
                val outFile = File(outDir, "AI23N_MANIFEST.json")
                outFile.writeText(Ai23nNativeEngine.buildManifestJson(snap))
                outFile
            }
            _forensicState.update {
                it.copy(
                    lastExportedFile = file,
                    statusMessage = "Manifeste exporté: ${file.name} (${file.length()} B)"
                )
            }
        }
    }

    fun sealForensicVault(password: String, useMasked: Boolean, asIso9660: Boolean) {
        val snap = _forensicState.value.snapshot
        if (password.isBlank() || snap.rawContents.isEmpty()) {
            _forensicState.update {
                it.copy(
                    sealStatusMessage = "[!] Fichiers ou mot de passe maître manquants.",
                    sealIsError = true
                )
            }
            return
        }
        _forensicState.update {
            it.copy(
                isBusy = true,
                sealStatusMessage = "Dérivation PBKDF2-SHA256 (300k itérations) & chiffrement AES-256-GCM...",
                sealIsError = false
            )
        }
        viewModelScope.launch {
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    val bytes = Ai23nNativeEngine.sealEncryptedVault(
                        snapshot = snap,
                        password = password,
                        useMaskedContents = useMasked,
                        asIso9660 = asIso9660
                    )
                    val hash = Ai23nNativeEngine.sha256Hex(bytes)
                    val fileName = if (asIso9660) "AI23N_FORENSIC_VAULT.iso" else "AI23N_GCM_VAULT.bin"
                    val outDir = File(getApplication<Application>().filesDir, "storage").apply { mkdirs() }
                    val outFile = File(outDir, fileName)
                    outFile.writeBytes(bytes)
                    outFile to hash
                }
            }
            result.onSuccess { (file, hash) ->
                val tag = if (asIso9660) "ISO" else "BIN"
                _forensicState.update {
                    it.copy(
                        isBusy = false,
                        lastExportedFile = file,
                        sealStatusMessage = "[OK] $tag généré (${file.name}) • SHA256: $hash",
                        sealIsError = false
                    )
                }
            }.onFailure { err ->
                _forensicState.update {
                    it.copy(
                        isBusy = false,
                        sealStatusMessage = "[ERREUR] ${err.message ?: "Échec chiffrement"}",
                        sealIsError = true
                    )
                }
            }
        }
    }

    fun unlockForensicVault(uri: Uri, password: String) {
        if (password.isBlank()) {
            _forensicState.update {
                it.copy(
                    unlockStatusMessage = "[!] Saisissez le mot de passe de déchiffrement.",
                    unlockIsError = true
                )
            }
            return
        }
        _forensicState.update {
            it.copy(
                isBusy = true,
                unlockStatusMessage = "Vérification GCM & déchiffrement en RAM...",
                unlockIsError = false
            )
        }
        viewModelScope.launch {
            val context = getApplication<Application>()
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    val raw = context.contentResolver.openInputStream(uri)?.use { it.readBytes() }
                        ?: throw IllegalStateException("Impossible de lire le coffre sélectionné")
                    Ai23nNativeEngine.unlockEncryptedVault(raw, password)
                }
            }
            result.onSuccess { unlocked ->
                _forensicState.update {
                    it.copy(
                        isBusy = false,
                        unlockedVault = unlocked,
                        unlockStatusMessage = "[OK] Déchiffré en RAM • ${unlocked.files.size} entrée(s).",
                        unlockIsError = false
                    )
                }
            }.onFailure {
                _forensicState.update {
                    it.copy(
                        isBusy = false,
                        unlockedVault = null,
                        unlockStatusMessage = "[ERREUR] Mot de passe incorrect ou fichier altéré.",
                        unlockIsError = true
                    )
                }
            }
        }
    }

    private fun probeCameraEndpoint(hostPort: String): Boolean {
        return runCatching {
            val req = Request.Builder()
                .url("http://$hostPort/shot.jpg")
                .head()
                .build()
            probeClient.newCall(req).execute().use { resp ->
                resp.isSuccessful
            }
        }.getOrDefault(false)
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
            ?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (idx >= 0) {
                        val name = cursor.getString(idx)
                        if (!name.isNullOrBlank()) return name
                    }
                }
            }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "fichier_${System.currentTimeMillis()}"
    }

    private fun decodeSampledBitmapFromUri(context: Context, uri: Uri, maxSizePx: Int): Bitmap? {
        val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, boundsOpts)
        }
        var sample = 1
        while (boundsOpts.outWidth / sample > maxSizePx || boundsOpts.outHeight / sample > maxSizePx) {
            sample *= 2
        }
        val decodeOpts = BitmapFactory.Options().apply { inSampleSize = sample }
        return context.contentResolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, decodeOpts)
        }
    }

    companion object {
        private const val PREFS_NAME = "ia22_vision_prefs"
        private const val KEY_FACE_SIGNATURE = "ia22_face_ref"
    }
}

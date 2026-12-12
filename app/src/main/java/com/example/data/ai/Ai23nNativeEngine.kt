package com.example.data.ai

import android.graphics.Bitmap
import android.graphics.Color
import org.json.JSONArray
import org.json.JSONObject
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import kotlin.math.abs
import kotlin.math.ceil

data class ForensicDeviceRecord(
    val source: String,
    val fileName: String,
    val model: String,
    val detailA: String,
    val detailB: String
)

data class ForensicMaskResult(
    val maskedText: String,
    val piiCount: Int
)

data class ForensicVaultSnapshot(
    val rawContents: Map<String, String> = emptyMap(),
    val maskedContents: Map<String, String> = emptyMap(),
    val fileHashes: Map<String, String> = emptyMap(),
    val records: List<ForensicDeviceRecord> = emptyList(),
    val totalPiiMasked: Int = 0,
    val merkleRoot: String = ""
)

data class UnlockedForensicVault(
    val utcTimestamp: String,
    val merkleRoot: String,
    val recordsJson: String,
    val files: Map<String, String>
)

data class VisionMatchResult(
    val scorePercent: Float,
    val isMatch: Boolean,
    val signature: List<Float>
)

object Ai23nNativeEngine {

    private val VAULT_MAGIC = byteArrayOf(
        'A'.code.toByte(), 'I'.code.toByte(), '2'.code.toByte(), '3'.code.toByte(),
        'N'.code.toByte(), '_'.code.toByte(), 'G'.code.toByte(), 'C'.code.toByte(),
        'M'.code.toByte(), '_'.code.toByte(), 'V'.code.toByte(), '4'.code.toByte(),
        0, 0, 0, 0
    )

    private val IA22_BIN_HEADER = byteArrayOf(
        0x41, 0x49, 0x32, 0x33, 0x4E, 0x00, 0x02, 0x03
    )

    private const val PBKDF2_ITERATIONS = 300_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val GCM_TAG_BITS = 128
    private const val ISO_SECTOR_SIZE = 2048

    fun extract16PointSignature(bitmap: Bitmap): List<Float> {
        val scaled = Bitmap.createScaledBitmap(bitmap, 64, 64, true)
        val pixels = IntArray(64 * 64)
        scaled.getPixels(pixels, 0, 64, 0, 0, 64, 64)
        if (scaled != bitmap) {
            scaled.recycle()
        }

        val buckets = DoubleArray(16)
        for (b in 0 until 16) {
            var sum = 0.0
            val start = b * 256
            val end = (b + 1) * 256
            for (i in start until end) {
                val px = pixels[i]
                val r = Color.red(px)
                val g = Color.green(px)
                val bl = Color.blue(px)
                sum += 0.299 * r + 0.587 * g + 0.114 * bl
            }
            buckets[b] = sum / 64.0
        }

        val mean = buckets.average()
        return buckets.map { (it - mean).toFloat() }
    }

    fun compareSignatures(reference: List<Float>, candidate: List<Float>): VisionMatchResult {
        if (reference.size != 16 || candidate.size != 16) {
            return VisionMatchResult(scorePercent = 0f, isMatch = false, signature = candidate)
        }
        var diff = 0.0
        var max = 0.0
        for (i in 0 until 16) {
            diff += abs(reference[i] - candidate[i])
            max += abs(reference[i]) + abs(candidate[i])
        }
        val denom = if (max == 0.0) 1.0 else max
        val score = (100.0 - (diff / denom * 180.0)).coerceIn(0.0, 100.0).toFloat()
        return VisionMatchResult(
            scorePercent = score,
            isMatch = score >= 80f,
            signature = candidate
        )
    }

    fun buildIa22BinaryPackage(payloadText: String): ByteArray {
        val payloadBytes = payloadText.toByteArray(Charsets.UTF_8)
        return IA22_BIN_HEADER + payloadBytes
    }

    fun sha256Hex(bytes: ByteArray): String {
        val digest = MessageDigest.getInstance("SHA-256").digest(bytes)
        return digest.joinToString("") { "%02x".format(it) }
    }

    fun computeMerkleRoot(hashes: Collection<String>): String {
        if (hashes.isEmpty()) return ""
        var level = hashes.sorted()
        while (level.size > 1) {
            val padded = if (level.size % 2 != 0) level + level.last() else level
            val next = ArrayList<String>(padded.size / 2)
            for (i in padded.indices step 2) {
                val combined = (padded[i] + padded[i + 1]).toByteArray(Charsets.UTF_8)
                next.add(sha256Hex(combined))
            }
            level = next
        }
        return level.first()
    }

    fun maskPii(text: String): ForensicMaskResult {
        var count = 0
        var out = text
        val rules = listOf(
            Regex("\\b\\d{15}\\b") to "[IMEI]",
            Regex("\\b[0-9a-fA-F]{16,32}\\b") to "[HEX_ID]",
            Regex("\\b\\d{1,3}(?:\\.\\d{1,3}){3}\\b") to "[IPV4]",
            Regex("[a-zA-Z0-9._%+-]+@[a-zA-Z0-9.-]+\\.[a-zA-Z]{2,}") to "[EMAIL]"
        )
        for ((regex, replacement) in rules) {
            out = regex.replace(out) {
                count++
                replacement
            }
        }
        return ForensicMaskResult(maskedText = out, piiCount = count)
    }

    fun parseForensicRecords(fileName: String, content: String): List<ForensicDeviceRecord> {
        val plain = content.replace(Regex("<[^>]+>"), "\n")
        val out = mutableListOf<ForensicDeviceRecord>()

        if (plain.contains("ANDROID DEVICE CONFIGURATION SERVICE")) {
            fun extractField(key: String): String {
                val m = Regex("$key\\s*:\\s*([^\\n]+)").find(plain)
                return m?.groupValues?.getOrNull(1)?.trim().orEmpty().ifBlank { "N/A" }
            }
            out.add(
                ForensicDeviceRecord(
                    source = "Google",
                    fileName = fileName,
                    model = extractField("Modèle"),
                    detailA = "TZ: ${extractField("Fuseau horaire")}",
                    detailB = "Reg: ${extractField("Heure d'inscription")}"
                )
            )
        } else if (plain.contains("Type d’appareil") || plain.contains("Type d'appareil")) {
            val blocks = plain.split(Regex("Appareil Android \\d+"))
            val dates = Regex("\\d{1,2}\\s+[a-zéû]+\\s+\\d{4}\\s+à\\s+\\d{2}:\\d{2}", RegexOption.IGNORE_CASE)
                .findAll(plain).map { it.value }.toList()
            blocks.drop(1).forEachIndexed { idx, block ->
                val model = Regex("Type d[’']appareil\\s*([^\\n]+)").find(block)?.groupValues?.getOrNull(1)?.trim() ?: "?"
                val locale = Regex("Device Locale\\s*([^\\n]+)").find(block)?.groupValues?.getOrNull(1)?.trim() ?: "?"
                out.add(
                    ForensicDeviceRecord(
                        source = "Facebook",
                        fileName = fileName,
                        model = model,
                        detailA = "Locale: $locale",
                        detailB = dates.getOrNull(idx) ?: "?"
                    )
                )
            }
        }
        return out
    }

    fun ingestFiles(
        existing: ForensicVaultSnapshot,
        newFiles: List<Pair<String, ByteArray>>
    ): ForensicVaultSnapshot {
        val rawMap = existing.rawContents.toMutableMap()
        val maskedMap = existing.maskedContents.toMutableMap()
        val hashes = existing.fileHashes.toMutableMap()
        val records = existing.records.toMutableList()
        var piiTotal = existing.totalPiiMasked

        for ((name, bytes) in newFiles) {
            val text = bytes.toString(Charsets.UTF_8)
            rawMap[name] = text
            hashes[name] = sha256Hex(bytes)
            val masked = maskPii(text)
            maskedMap[name] = masked.maskedText
            piiTotal += masked.piiCount
            records.removeAll { it.fileName == name }
            records.addAll(parseForensicRecords(name, text))
        }

        val merkle = computeMerkleRoot(hashes.values)
        return ForensicVaultSnapshot(
            rawContents = rawMap,
            maskedContents = maskedMap,
            fileHashes = hashes,
            records = records,
            totalPiiMasked = piiTotal,
            merkleRoot = merkle
        )
    }

    fun buildMarkdownReport(snapshot: ForensicVaultSnapshot): String {
        val utc = currentUtcIso()
        val recordsJson = buildRecordsJsonArray(snapshot.records).toString(2)
        return buildString {
            appendLine("# AI23N Report")
            appendLine("- UTC: $utc")
            appendLine("- Merkle: `${snapshot.merkleRoot}`")
            appendLine("- Files: ${snapshot.rawContents.size}")
            appendLine("- PII Masked: ${snapshot.totalPiiMasked}")
            appendLine("```json")
            appendLine(recordsJson)
            appendLine("```")
        }
    }

    fun buildManifestJson(snapshot: ForensicVaultSnapshot): String {
        val root = JSONObject().apply {
            put("utc", currentUtcIso())
            put("merkle", snapshot.merkleRoot)
            put("piiMasked", snapshot.totalPiiMasked)
            put("hashes", JSONObject(snapshot.fileHashes))
            put("records", buildRecordsJsonArray(snapshot.records))
        }
        return root.toString(2)
    }

    fun sealEncryptedVault(
        snapshot: ForensicVaultSnapshot,
        password: String,
        useMaskedContents: Boolean = true,
        asIso9660: Boolean = false
    ): ByteArray {
        require(password.isNotEmpty()) { "Mot de passe maître requis" }
        require(snapshot.rawContents.isNotEmpty()) { "Importez d'abord au moins un fichier" }

        val contentsMap = if (useMaskedContents) snapshot.maskedContents else snapshot.rawContents
        val payloadJson = JSONObject().apply {
            put("utc", currentUtcIso())
            put("merkle", snapshot.merkleRoot)
            put("hashes", JSONObject(snapshot.fileHashes))
            put("records", buildRecordsJsonArray(snapshot.records))
            put("contents", JSONObject(contentsMap))
        }.toString()

        val rng = SecureRandom()
        val salt = ByteArray(SALT_BYTES).also { rng.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { rng.nextBytes(it) }

        val key = deriveAesKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val ciphertext = cipher.doFinal(payloadJson.toByteArray(Charsets.UTF_8))

        val bin = ByteArray(VAULT_MAGIC.size + SALT_BYTES + IV_BYTES + ciphertext.size)
        System.arraycopy(VAULT_MAGIC, 0, bin, 0, VAULT_MAGIC.size)
        System.arraycopy(salt, 0, bin, VAULT_MAGIC.size, SALT_BYTES)
        System.arraycopy(iv, 0, bin, VAULT_MAGIC.size + SALT_BYTES, IV_BYTES)
        System.arraycopy(ciphertext, 0, bin, VAULT_MAGIC.size + SALT_BYTES + IV_BYTES, ciphertext.size)

        return if (asIso9660) wrapInIso9660(bin) else bin
    }

    fun unlockEncryptedVault(rawBytes: ByteArray, password: String): UnlockedForensicVault {
        require(password.isNotEmpty()) { "Mot de passe requis" }
        val sig = VAULT_MAGIC.copyOfRange(0, 12)
        var offset = -1
        for (i in 0..(rawBytes.size - 16)) {
            var matched = true
            for (j in sig.indices) {
                if (rawBytes[i + j] != sig[j]) {
                    matched = false
                    break
                }
            }
            if (matched) {
                offset = i
                break
            }
        }
        require(offset >= 0) { "Signature AI23N_GCM_V4 introuvable dans le fichier" }

        val slice = rawBytes.copyOfRange(offset, rawBytes.size)
        val salt = slice.copyOfRange(16, 32)
        val iv = slice.copyOfRange(32, 44)
        var end = slice.size
        while (end > 44 && slice[end - 1].toInt() == 0) {
            end--
        }
        val ciphertext = slice.copyOfRange(44, end)

        val key = deriveAesKey(password, salt)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key, GCMParameterSpec(GCM_TAG_BITS, iv))
        val plaintext = cipher.doFinal(ciphertext).toString(Charsets.UTF_8)

        val json = JSONObject(plaintext)
        val manifest = JSONObject().apply {
            put("utc", json.optString("utc"))
            put("merkle", json.optString("merkle"))
            put("records", json.optJSONArray("records") ?: JSONArray())
        }.toString(2)

        val files = linkedMapOf("MANIFESTE.json" to manifest)
        val contentsObj = json.optJSONObject("contents")
        if (contentsObj != null) {
            val keys = contentsObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                files[k] = contentsObj.optString(k)
            }
        }

        return UnlockedForensicVault(
            utcTimestamp = json.optString("utc"),
            merkleRoot = json.optString("merkle"),
            recordsJson = (json.optJSONArray("records") ?: JSONArray()).toString(2),
            files = files
        )
    }

    private fun wrapInIso9660(bin: ByteArray): ByteArray {
        val fileSectors = ceil(bin.size.toDouble() / ISO_SECTOR_SIZE).toInt().coerceAtLeast(1)
        val totalSectors = 20 + fileSectors
        val iso = ByteArray(totalSectors * ISO_SECTOR_SIZE)
        val cd001 = "CD001".toByteArray(Charsets.US_ASCII)
        val volId = "AI23N_VAULT".padEnd(32, ' ').toByteArray(Charsets.US_ASCII)

        val pvdOffset = 16 * ISO_SECTOR_SIZE
        iso[pvdOffset] = 1
        System.arraycopy(cd001, 0, iso, pvdOffset + 1, cd001.size)
        iso[pvdOffset + 6] = 1
        System.arraycopy(volId, 0, iso, pvdOffset + 40, volId.size)

        ByteBuffer.wrap(iso).apply {
            order(ByteOrder.LITTLE_ENDIAN)
            putInt(pvdOffset + 80, totalSectors)
            putShort(pvdOffset + 128, ISO_SECTOR_SIZE.toShort())
            order(ByteOrder.BIG_ENDIAN)
            putInt(pvdOffset + 84, totalSectors)
            putShort(pvdOffset + 130, ISO_SECTOR_SIZE.toShort())
        }

        val termOffset = 17 * ISO_SECTOR_SIZE
        iso[termOffset] = 255.toByte()
        System.arraycopy(cd001, 0, iso, termOffset + 1, cd001.size)
        iso[termOffset + 6] = 1

        System.arraycopy(bin, 0, iso, 20 * ISO_SECTOR_SIZE, bin.size)
        return iso
    }

    private fun deriveAesKey(password: String, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(password.toCharArray(), salt, PBKDF2_ITERATIONS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val keyBytes = factory.generateSecret(spec).encoded
        return SecretKeySpec(keyBytes, "AES")
    }

    private fun buildRecordsJsonArray(records: List<ForensicDeviceRecord>): JSONArray {
        val arr = JSONArray()
        for (r in records) {
            arr.put(
                JSONObject().apply {
                    put("src", r.source)
                    put("file", r.fileName)
                    put("model", r.model)
                    put("detailA", r.detailA)
                    put("detailB", r.detailB)
                }
            )
        }
        return arr
    }

    private fun currentUtcIso(): String {
        val sdf = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US)
        sdf.timeZone = TimeZone.getTimeZone("UTC")
        return sdf.format(Date())
    }
}

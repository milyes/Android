package com.example

import android.graphics.Bitmap
import android.graphics.Color
import com.example.data.ai.Ai23nNativeEngine
import com.example.data.ai.ForensicVaultSnapshot
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Ai23nNativeEngineTest {

    @Test
    fun `extract16PointSignature produces 16 features and self-matches at 100 percent`() {
        val bmpA = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until 64) {
                for (x in 0 until 64) {
                    val shade = if (y < 32) 230 else 30
                    setPixel(x, y, Color.rgb(shade, shade, shade))
                }
            }
        }
        val bmpB = Bitmap.createBitmap(64, 64, Bitmap.Config.ARGB_8888).apply {
            for (y in 0 until 64) {
                for (x in 0 until 64) {
                    val shade = if (y < 32) 30 else 230
                    setPixel(x, y, Color.rgb(shade, shade, shade))
                }
            }
        }

        val sigA = Ai23nNativeEngine.extract16PointSignature(bmpA)
        val sigB = Ai23nNativeEngine.extract16PointSignature(bmpB)

        assertEquals(16, sigA.size)
        val selfMatch = Ai23nNativeEngine.compareSignatures(sigA, sigA)
        assertEquals(100f, selfMatch.scorePercent, 0.01f)
        assertTrue(selfMatch.isMatch)

        val mismatch = Ai23nNativeEngine.compareSignatures(sigA, sigB)
        assertFalse(mismatch.isMatch)
        assertTrue(mismatch.scorePercent < 20f)
    }

    @Test
    fun `buildIa22BinaryPackage prepends expected AI23N header`() {
        val pkg = Ai23nNativeEngine.buildIa22BinaryPackage("<html>test</html>")
        assertArrayEquals(
            byteArrayOf(0x41, 0x49, 0x32, 0x33, 0x4E, 0x00, 0x02, 0x03),
            pkg.copyOfRange(0, 8)
        )
        assertEquals("<html>test</html>", pkg.copyOfRange(8, pkg.size).toString(Charsets.UTF_8))
    }

    @Test
    fun `maskPii redacts IMEI HEX_ID IPv4 and Email and counts occurrences`() {
        val sample = "IMEI=123456789012345 id=0123456789abcdef0123 ip=192.168.2.10 mail=analyst@zcore.io"
        val res = Ai23nNativeEngine.maskPii(sample)

        assertEquals(4, res.piiCount)
        assertTrue(res.maskedText.contains("[IMEI]"))
        assertTrue(res.maskedText.contains("[HEX_ID]"))
        assertTrue(res.maskedText.contains("[IPV4]"))
        assertTrue(res.maskedText.contains("[EMAIL]"))
        assertFalse(res.maskedText.contains("123456789012345"))
        assertFalse(res.maskedText.contains("analyst@zcore.io"))
    }

    @Test
    fun `parseForensicRecords extracts Google and Facebook device entries`() {
        val googleHtml = """
            <div>ANDROID DEVICE CONFIGURATION SERVICE</div>
            <p>Modèle : Pixel 9 Pro</p>
            <p>Fuseau horaire : America/Toronto</p>
            <p>Heure d'inscription : 2026-10-01 12:00 UTC</p>
        """.trimIndent()
        val googleRecords = Ai23nNativeEngine.parseForensicRecords("google_cfg.html", googleHtml)
        assertEquals(1, googleRecords.size)
        assertEquals("Google", googleRecords[0].source)
        assertEquals("Pixel 9 Pro", googleRecords[0].model)
        assertTrue(googleRecords[0].detailA.contains("America/Toronto"))

        val fbHtml = """
            <div>Appareil Android 1</div>
            <div>Type d’appareil Pixel 8</div>
            <div>Device Locale fr_CA</div>
            <div>12 octobre 2026 à 14:30</div>
        """.trimIndent()
        val fbRecords = Ai23nNativeEngine.parseForensicRecords("fb_devices.html", fbHtml)
        assertEquals(1, fbRecords.size)
        assertEquals("Facebook", fbRecords[0].source)
        assertEquals("Pixel 8", fbRecords[0].model)
        assertTrue(fbRecords[0].detailA.contains("fr_CA"))
    }

    @Test
    fun `ingestFiles computes deterministic Merkle root regardless of ingestion order`() {
        val f1 = "a.txt" to "alpha 192.168.2.1".toByteArray()
        val f2 = "b.txt" to "beta user@example.com".toByteArray()

        val snapForward = Ai23nNativeEngine.ingestFiles(ForensicVaultSnapshot(), listOf(f1, f2))
        val snapReverse = Ai23nNativeEngine.ingestFiles(ForensicVaultSnapshot(), listOf(f2, f1))

        assertEquals(snapForward.merkleRoot, snapReverse.merkleRoot)
        assertNotEquals("", snapForward.merkleRoot)
        assertEquals(2, snapForward.totalPiiMasked)
    }

    @Test
    fun `seal and unlock round-trips AES-256-GCM BIN and ISO 9660 vaults and rejects bad password`() {
        val sampleHtml = "<p>ANDROID DEVICE CONFIGURATION SERVICE\nModèle : Galaxy S25\nMail: secret@test.org</p>"
        val snapshot = Ai23nNativeEngine.ingestFiles(
            ForensicVaultSnapshot(),
            listOf("device.html" to sampleHtml.toByteArray())
        )

        val binBytes = Ai23nNativeEngine.sealEncryptedVault(
            snapshot = snapshot,
            password = "VaultPassword#2026",
            useMaskedContents = true,
            asIso9660 = false
        )
        assertEquals("AI23N_GCM_V4", binBytes.copyOfRange(0, 12).toString(Charsets.UTF_8))

        val unlockedBin = Ai23nNativeEngine.unlockEncryptedVault(binBytes, "VaultPassword#2026")
        assertEquals(snapshot.merkleRoot, unlockedBin.merkleRoot)
        assertTrue(unlockedBin.files.containsKey("MANIFESTE.json"))
        assertTrue(unlockedBin.files["device.html"].orEmpty().contains("[EMAIL]"))

        try {
            Ai23nNativeEngine.unlockEncryptedVault(binBytes, "WrongPassword")
            fail("Expected AES-GCM authentication failure with wrong password")
        } catch (_: Exception) {
            // Expected AEADBadTagException
        }

        val isoBytes = Ai23nNativeEngine.sealEncryptedVault(
            snapshot = snapshot,
            password = "IsoPassword#2026",
            useMaskedContents = false,
            asIso9660 = true
        )
        // Verify ISO 9660 Primary Volume Descriptor at sector 16 (offset 32768)
        val pvdOffset = 16 * 2048
        assertEquals(1.toByte(), isoBytes[pvdOffset])
        assertEquals("CD001", isoBytes.copyOfRange(pvdOffset + 1, pvdOffset + 6).toString(Charsets.US_ASCII))

        val unlockedIso = Ai23nNativeEngine.unlockEncryptedVault(isoBytes, "IsoPassword#2026")
        assertEquals(snapshot.merkleRoot, unlockedIso.merkleRoot)
        assertTrue(unlockedIso.files["device.html"].orEmpty().contains("secret@test.org"))
    }
}

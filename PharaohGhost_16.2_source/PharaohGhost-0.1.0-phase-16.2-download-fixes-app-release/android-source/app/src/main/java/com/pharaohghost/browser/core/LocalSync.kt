package com.pharaohghost.browser.core

import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.AEADBadTagException
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Fully local sync core (owner decision 2026-12-24).
 *
 * No Google account, no sync server, no cloud restore. Devices pair on
 * the same Wi-Fi with ephemeral ECDH and a transcript fingerprint the
 * user compares on both screens (phase 16.03; no pairing code), or
 * exchange an encrypted `.pgsync` backup file the user keeps.
 *
 * HARD RULE: sync/backup never contains a Google password or any
 * website/page password, cookies, session tokens, or autofill
 * credentials. The only passphrase here is the one the user invents
 * for the backup file; it never leaves the device and is never stored.
 */

object PairingConfirmation {
    // Speakable Arabic words for a quick visual check. The phrase is
    // only a convenience: the 128-bit fingerprint below is the value
    // that must match exactly on both devices.
    private val words = listOf(
        "قمر", "جمل", "نجمة", "نيل", "شمس", "هرم", "نخلة", "بحر",
        "رمل", "صقر", "لوتس", "مفتاح", "مركب", "عين", "تاج", "باب",
    )
    private val marks = listOf("🌙", "🐪", "⭐", "🌊", "☀️", "🔺", "🌴", "🐚")

    /**
     * Builds the confirmation from a SHA-256 transcript hash.
     *
     * Fingerprint: the first 128 bits, shown as eight groups of four
     * hex digits so it can be compared group by group. Phrase: six
     * Arabic words plus marks from later hash bytes (a quick check,
     * never a substitute for the fingerprint).
     */
    fun fromTranscriptHash(hash: ByteArray): LiveSyncConfirmation {
        require(hash.size >= 32) { "transcript hash too short" }
        val fingerprint = hash.copyOfRange(0, 16)
            .joinToString("") { "%02x".format(it.toInt() and 0xFF) }
            .chunked(4)
            .joinToString(" ")
            .uppercase()
        val w = (0 until 6).map {
            words[hash[16 + it].toInt().and(0xFF) % words.size]
        }
        val m = (0 until 3).map {
            marks[hash[22 + it].toInt().and(0xFF) % marks.size]
        }
        return LiveSyncConfirmation(
            phrase = m.joinToString(" ") + " " + w.joinToString(" · "),
            fingerprint = fingerprint,
        )
    }

    /** Convenience for tests/callers holding the raw transcript. */
    fun fromTranscript(transcript: ByteArray): LiveSyncConfirmation =
        fromTranscriptHash(
            MessageDigest.getInstance("SHA-256").digest(transcript),
        )
}

/** Rejects any record that tries to carry secrets into sync/backup. */
object SyncSecretGuard {
    private val forbiddenKeys = listOf(
        "\"password\"", "\"passwd\"", "\"cookie\"", "\"cookies\"",
        "\"sessiontoken\"", "\"accesstoken\"", "\"refreshtoken\"",
        "\"autofill\"", "\"credential\"", "\"credentials\"",
    )

    fun validate(records: Collection<SyncRecord>) {
        for (record in records) {
            val payload = record.payloadJson.lowercase()
            val hit = forbiddenKeys.firstOrNull { it in payload }
            require(hit == null) {
                "Sync record ${record.id} rejected: secrets never sync ($hit)"
            }
        }
    }
}

/**
 * Encrypted backup file format v1:
 * magic "PGSYNC1" | salt(16) | iv(12) | AES-GCM ciphertext.
 * Key = PBKDF2-HMAC-SHA256(passphrase, salt). Wrong passphrase fails
 * authentication and imports nothing.
 */
object BackupCrypto {
    private val magic = "PGSYNC1".toByteArray(Charsets.US_ASCII)
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val ITERATIONS = 210_000
    private const val KEY_BITS = 256

    fun encrypt(plaintext: ByteArray, passphrase: CharArray, random: SecureRandom = SecureRandom()): ByteArray {
        require(passphrase.isNotEmpty()) { "Backup passphrase must not be empty" }
        val salt = ByteArray(SALT_BYTES).also { random.nextBytes(it) }
        val iv = ByteArray(IV_BYTES).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, key(passphrase, salt), GCMParameterSpec(128, iv))
        cipher.updateAAD(magic)
        return magic + salt + iv + cipher.doFinal(plaintext)
    }

    /** @throws AEADBadTagException on wrong passphrase or tampered file. */
    fun decrypt(fileBytes: ByteArray, passphrase: CharArray): ByteArray {
        require(fileBytes.size > magic.size + SALT_BYTES + IV_BYTES) { "Backup file too small" }
        require(fileBytes.copyOfRange(0, magic.size).contentEquals(magic)) { "Not a Pharaoh Ghost sync backup" }
        val salt = fileBytes.copyOfRange(magic.size, magic.size + SALT_BYTES)
        val iv = fileBytes.copyOfRange(magic.size + SALT_BYTES, magic.size + SALT_BYTES + IV_BYTES)
        val ciphertext = fileBytes.copyOfRange(magic.size + SALT_BYTES + IV_BYTES, fileBytes.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, key(passphrase, salt), GCMParameterSpec(128, iv))
        cipher.updateAAD(magic)
        return cipher.doFinal(ciphertext)
    }

    private fun key(passphrase: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase, salt, ITERATIONS, KEY_BITS)
        val bytes = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
            .generateSecret(spec).encoded
        spec.clearPassword()
        return SecretKeySpec(bytes, "AES")
    }
}

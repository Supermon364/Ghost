package com.pharaohghost.browser

import com.pharaohghost.browser.core.BackupCrypto
import com.pharaohghost.browser.core.PairingConfirmation
import com.pharaohghost.browser.core.SyncRecord
import com.pharaohghost.browser.core.SyncRecordType
import com.pharaohghost.browser.core.SyncSecretGuard
import com.pharaohghost.browser.core.liveSyncHostExchange
import com.pharaohghost.browser.core.liveSyncJoinExchange
import java.io.PipedInputStream
import java.io.PipedOutputStream
import com.pharaohghost.browser.core.buildSyncPayload
import com.pharaohghost.browser.core.buildThemeFileJson
import com.pharaohghost.browser.core.DesignProfiles
import com.pharaohghost.browser.core.parseSyncPayload
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import javax.crypto.AEADBadTagException

class LocalSyncTest {
    @Test fun confirmationFingerprintIs128BitAndDeterministic() {
        val transcript = "device-a|device-b|pairing-id".toByteArray()
        val first = PairingConfirmation.fromTranscript(transcript)
        val second = PairingConfirmation.fromTranscript(transcript.copyOf())
        assertEquals(first, second)
        // Eight groups of four hex digits = 128 bits.
        assertEquals(8, first.fingerprint.split(" ").size)
        assertTrue(first.fingerprint.replace(" ", "").all {
            it.isDigit() || it in 'A'..'F'
        })
        assertFalse(
            first.fingerprint ==
                PairingConfirmation.fromTranscript("other".toByteArray())
                    .fingerprint,
        )
        assertTrue(first.phrase.isNotBlank())
    }

    @Test fun backupRoundTripAndWrongPassphrase() {
        val plain = "{\"bookmarks\":141}".toByteArray()
        val file = BackupCrypto.encrypt(plain, "كلمة-سر-الملف".toCharArray())
        assertFalse(file.decodeToString().contains("bookmarks"))
        assertArrayEquals(plain, BackupCrypto.decrypt(file, "كلمة-سر-الملف".toCharArray()))
        try {
            BackupCrypto.decrypt(file, "wrong".toCharArray())
            fail("wrong passphrase must fail authentication")
        } catch (expected: AEADBadTagException) {
            // Imports nothing.
        }
        val tampered = file.copyOf().also { it[it.lastIndex] = (it[it.lastIndex] + 1).toByte() }
        try {
            BackupCrypto.decrypt(tampered, "كلمة-سر-الملف".toCharArray())
            fail("tampered backup must fail authentication")
        } catch (expected: AEADBadTagException) {
            // Imports nothing.
        }
    }

    @Test fun secretsNeverSync() {
        val clean = SyncRecord(
            "b1", SyncRecordType.BOOKMARK,
            "{\"title\":\"Example\",\"url\":\"https://example.com\"}",
            version = 1, deviceId = "phone",
        )
        SyncSecretGuard.validate(listOf(clean))
        for (payload in listOf(
            "{\"password\":\"hunter2\"}",
            "{\"cookie\":\"session=abc\"}",
            "{\"sessionToken\":\"abc\"}",
            "{\"autofill\":\"x\"}",
        )) {
            try {
                SyncSecretGuard.validate(
                    listOf(clean.copy(id = "bad", payloadJson = payload)),
                )
                fail("secret payload must be rejected: $payload")
            } catch (expected: IllegalArgumentException) {
                // Hard rule enforced.
            }
        }
    }

    @Test fun syncPayloadRoundTripAndSecretKeyRejection() {
        val payload = buildSyncPayload(
            bookmarks = listOf("مثال" to "https://example.com"),
            history = listOf("بحث" to "https://www.google.com/search?q=x"),
            settings = mapOf(
                "arabic" to "true",
                "hagezi_tier" to "pro-mini",
                "allow_hosts" to "example.org",
                "password" to "must-not-sync",
            ),
            themeJson = buildThemeFileJson(DesignProfiles(), null),
        )
        val text = payload.decodeToString()
        assertFalse(text.contains("must-not-sync"))
        val bundle = parseSyncPayload(payload)!!
        assertEquals(1, bundle.bookmarks.size)
        assertEquals(1, bundle.history.size)
        assertEquals("pro-mini", bundle.settings["hagezi_tier"])
        assertTrue(bundle.theme?.phone != null)
        assertTrue(bundle.theme?.tablet != null)
        // A hand-crafted payload with a secret key is rejected whole.
        val evil = "PHARAOH-GHOST-SYNC-1\nS\tpassword\thunter2\nEND"
        assertEquals(null, parseSyncPayload(evil.toByteArray()))
        val evilCookie = "PHARAOH-GHOST-SYNC-1\nS\tcookie\tsession=abc\nEND"
        assertEquals(null, parseSyncPayload(evilCookie.toByteArray()))
        // A bundle from an older version carrying a removed feature's
        // setting still imports; that one key is dropped, not applied.
        val legacy = "PHARAOH-GHOST-SYNC-1\n" +
            "B\tمثال\thttps://example.com\n" +
            "S\tlegacy_ads\ttrue\nS\tarabic\ttrue\nEND"
        val legacyBundle = parseSyncPayload(legacy.toByteArray())!!
        assertEquals(1, legacyBundle.bookmarks.size)
        assertEquals("true", legacyBundle.settings["arabic"])
        assertFalse(legacyBundle.settings.containsKey("legacy_ads"))
        // And it is never written into a new payload either.
        val rebuilt = buildSyncPayload(
            emptyList(), emptyList(),
            mapOf("legacy_ads" to "true", "arabic" to "true"), null,
        ).decodeToString()
        assertFalse(rebuilt.contains("legacy_ads"))
    }

    @Test fun liveSyncExchangesPayloadsOverStreams() {
        // The sandbox intercepts Java TCP connects, so the handshake is
        // verified over cross-connected pipes; socket code is a thin
        // wrapper around the same exchange functions.
        val hostPayload = buildSyncPayload(
            listOf("Host" to "https://host.example"), emptyList(),
            mapOf("arabic" to "true"), null,
        )
        val joinPayload = buildSyncPayload(
            listOf("Join" to "https://join.example"), emptyList(),
            mapOf("arabic" to "false"), null,
        )
        var hostConfirmation: com.pharaohghost.browser.core.LiveSyncConfirmation? = null
        var joinConfirmation: com.pharaohghost.browser.core.LiveSyncConfirmation? = null
        val hostIn = PipedInputStream(64 * 1024)
        val joinOut = PipedOutputStream(hostIn)
        val joinIn = PipedInputStream(64 * 1024)
        val hostOut = PipedOutputStream(joinIn)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val hostResult = executor.submit<ByteArray> {
                liveSyncHostExchange(
                    hostIn, hostOut, hostPayload,
                    onConfirmation = { hostConfirmation = it },
                    awaitConfirm = { true },
                )
            }
            val receivedByJoin = liveSyncJoinExchange(
                joinIn, joinOut, joinPayload,
                onConfirmation = { joinConfirmation = it },
                awaitConfirm = { true },
            )
            val receivedByHost = hostResult.get(30, TimeUnit.SECONDS)
            assertEquals(hostConfirmation, joinConfirmation)
            assertTrue(hostConfirmation!!.fingerprint.isNotEmpty())
            assertEquals(
                "https://host.example",
                parseSyncPayload(receivedByJoin)!!.bookmarks.single().second,
            )
            assertEquals(
                "https://join.example",
                parseSyncPayload(receivedByHost)!!.bookmarks.single().second,
            )
        } finally {
            executor.shutdownNow()
        }
    }

    @Test fun liveSyncRejectedConfirmationExchangesNothing() {
        val payload = buildSyncPayload(
            listOf("Host" to "https://host.example"), emptyList(), emptyMap(), null,
        )
        val hostIn = PipedInputStream(64 * 1024)
        val joinOut = PipedOutputStream(hostIn)
        val joinIn = PipedInputStream(64 * 1024)
        val hostOut = PipedOutputStream(joinIn)
        val executor = Executors.newSingleThreadExecutor()
        try {
            val hostResult = executor.submit<ByteArray> {
                liveSyncHostExchange(
                    hostIn, hostOut, payload,
                    onConfirmation = {}, awaitConfirm = { true },
                )
            }
            try {
                liveSyncJoinExchange(
                    joinIn, joinOut, payload,
                    onConfirmation = {}, awaitConfirm = { false },
                )
                fail("rejected confirmation must not exchange payloads")
            } catch (expected: Exception) {
                // Local rejection closes the stream before payload.
            }
            try {
                hostResult.get(30, TimeUnit.SECONDS)
                fail("host must not receive a payload after rejection")
            } catch (expected: Exception) {
                // Expected.
            }
        } finally {
            runCatching { joinOut.close() }
            runCatching { hostOut.close() }
            executor.shutdownNow()
        }
    }
}

package com.pharaohghost.browser.core

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.math.BigInteger
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket
import java.security.AlgorithmParameters
import java.security.KeyFactory
import java.security.KeyPair
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.SecureRandom
import java.security.interfaces.ECPublicKey
import java.security.spec.ECGenParameterSpec
import java.security.spec.ECParameterSpec
import java.security.spec.ECPoint
import java.security.spec.ECPublicKeySpec
import javax.crypto.Cipher
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * Live same-Wi-Fi sync transport, protocol v2 (phase 16.03, P0).
 *
 * There is no pairing code and no known-plaintext proof. Each side
 * generates an ephemeral P-256 key pair and a 32-byte nonce, exchanges
 * a strict hello frame, and derives direction-separated AES-256-GCM
 * keys with HKDF-HMAC-SHA256 over the ECDH secret and the full
 * transcript (version, roles, nonces, public keys). The user compares
 * a 128-bit fingerprint plus an Arabic phrase derived from the
 * transcript hash on both devices; a relay that substitutes a key
 * changes the fingerprint. Both sides must confirm locally, and each
 * side must receive the peer's authenticated confirmation, before any
 * payload frame moves. Frames are bound by AAD to the transcript,
 * direction and sequence number, so replay and direction-swap fail.
 * The old six-digit protocol is rejected: its first frame is not a
 * v2 hello.
 */
data class LiveSyncConfirmation(
    val phrase: String,
    val fingerprint: String,
)

internal enum class LiveSyncRole(val wireValue: Int, val label: String) {
    HOST(1, "host"),
    JOIN(2, "join"),
}

internal class LiveSyncHello(
    val role: LiveSyncRole,
    val nonce: ByteArray,
    val publicKeyBytes: ByteArray,
    val frameBytes: ByteArray,
)

private const val LIVE_SYNC_MAGIC = "PGSYNC-LIVE-2"
private const val LIVE_SYNC_VERSION = 2
private const val MAX_FRAME_BYTES = 2 * 1024 * 1024
private const val NONCE_BYTES = 32
private const val PUBLIC_KEY_BYTES = 65
private const val CONFIRM_PLAINTEXT = "PGSYNC-LIVE-2-CONFIRM"

// P-256 domain parameters (FIPS 186-4 / SEC 2), used to validate a
// peer point explicitly instead of trusting provider behaviour.
private val P256_P = BigInteger(
    "FFFFFFFF00000001000000000000000000000000FFFFFFFFFFFFFFFFFFFFFFFF", 16,
)
private val P256_A = BigInteger(
    "FFFFFFFF00000001000000000000000000000000FFFFFFFFFFFFFFFFFFFFFFFC", 16,
)
private val P256_B = BigInteger(
    "5AC635D8AA3A93E7B3EBBD55769886BC651D06B0CC53B0F63BCE3C3E27D2604B", 16,
)

private fun lengthPrefixed(out: ByteArrayOutputStream, bytes: ByteArray) {
    out.write((bytes.size ushr 24) and 0xFF)
    out.write((bytes.size ushr 16) and 0xFF)
    out.write((bytes.size ushr 8) and 0xFF)
    out.write(bytes.size and 0xFF)
    out.write(bytes)
}

internal fun liveSyncTranscript(
    hostHello: ByteArray,
    joinHello: ByteArray,
): ByteArray {
    val out = ByteArrayOutputStream()
    lengthPrefixed(out, LIVE_SYNC_MAGIC.toByteArray(Charsets.US_ASCII))
    lengthPrefixed(out, byteArrayOf(LIVE_SYNC_VERSION.toByte()))
    lengthPrefixed(out, LiveSyncRole.HOST.label.toByteArray(Charsets.US_ASCII))
    lengthPrefixed(out, hostHello)
    lengthPrefixed(out, LiveSyncRole.JOIN.label.toByteArray(Charsets.US_ASCII))
    lengthPrefixed(out, joinHello)
    return out.toByteArray()
}

private fun fixed32(value: BigInteger): ByteArray {
    val raw = value.toByteArray()
    require(raw.size <= 33) { "coordinate too large" }
    val unsigned = if (raw.size == 33) {
        require(raw[0].toInt() == 0) { "negative coordinate" }
        raw.copyOfRange(1, raw.size)
    } else {
        raw
    }
    require(unsigned.size <= 32) { "coordinate too large" }
    return ByteArray(32 - unsigned.size) + unsigned
}

internal fun encodeP256PublicKey(key: ECPublicKey): ByteArray {
    val point = key.w
    require(point != ECPoint.POINT_INFINITY) { "point at infinity" }
    return byteArrayOf(0x04) + fixed32(point.affineX) + fixed32(point.affineY)
}

/**
 * Decodes an uncompressed P-256 point with strict validation:
 * exact length, 0x04 prefix, coordinates in [0, p), not infinity,
 * and on the curve y^2 = x^3 + a*x + b (mod p).
 */
internal fun decodeP256PublicKey(bytes: ByteArray): ECPublicKey {
    require(bytes.size == PUBLIC_KEY_BYTES) { "bad public key length" }
    require(bytes[0].toInt() == 0x04) { "bad public key format" }
    val x = BigInteger(1, bytes.copyOfRange(1, 33))
    val y = BigInteger(1, bytes.copyOfRange(33, 65))
    require(x.signum() >= 0 && x < P256_P) { "x out of range" }
    require(y.signum() >= 0 && y < P256_P) { "y out of range" }
    require(!(x.signum() == 0 && y.signum() == 0)) { "point at infinity" }
    // BigInteger.TWO needs API 33; minSdk is 26.
    val left = y.modPow(BigInteger.valueOf(2), P256_P)
    val right = x.modPow(BigInteger.valueOf(3), P256_P)
        .add(P256_A.multiply(x))
        .add(P256_B)
        .mod(P256_P)
    require(left == right) { "point is not on P-256" }

    val parameters = AlgorithmParameters.getInstance("EC")
    parameters.init(ECGenParameterSpec("secp256r1"))
    val spec = parameters.getParameterSpec(ECParameterSpec::class.java)
    val key = KeyFactory.getInstance("EC")
        .generatePublic(ECPublicKeySpec(ECPoint(x, y), spec))
    return key as ECPublicKey
}

internal fun buildLiveSyncHello(
    role: LiveSyncRole,
    keyPair: KeyPair,
    nonce: ByteArray,
): LiveSyncHello {
    require(nonce.size == NONCE_BYTES) { "bad nonce length" }
    val publicKey = keyPair.public as ECPublicKey
    val publicKeyBytes = encodeP256PublicKey(publicKey)
    val out = ByteArrayOutputStream()
    out.write(LIVE_SYNC_MAGIC.toByteArray(Charsets.US_ASCII))
    out.write(LIVE_SYNC_VERSION)
    out.write(role.wireValue)
    out.write(nonce)
    out.write(publicKeyBytes)
    return LiveSyncHello(role, nonce.copyOf(), publicKeyBytes, out.toByteArray())
}

internal fun parseLiveSyncHello(
    frame: ByteArray,
    expectedRole: LiveSyncRole,
): LiveSyncHello {
    val magic = LIVE_SYNC_MAGIC.toByteArray(Charsets.US_ASCII)
    val expectedSize = magic.size + 2 + NONCE_BYTES + PUBLIC_KEY_BYTES
    require(frame.size == expectedSize) { "not a live-sync v2 hello" }
    require(frame.copyOfRange(0, magic.size).contentEquals(magic)) {
        "not a live-sync v2 hello"
    }
    require(frame[magic.size].toInt() == LIVE_SYNC_VERSION) {
        "unsupported live-sync version"
    }
    require(frame[magic.size + 1].toInt() == expectedRole.wireValue) {
        "unexpected live-sync role"
    }
    val nonceStart = magic.size + 2
    val nonce = frame.copyOfRange(nonceStart, nonceStart + NONCE_BYTES)
    val publicKeyBytes = frame.copyOfRange(
        nonceStart + NONCE_BYTES, frame.size,
    )
    // Strict point validation happens here, before any key agreement.
    decodeP256PublicKey(publicKeyBytes)
    return LiveSyncHello(expectedRole, nonce, publicKeyBytes, frame.copyOf())
}

private fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
    val mac = Mac.getInstance("HmacSHA256")
    mac.init(SecretKeySpec(key, "HmacSHA256"))
    return mac.doFinal(data)
}

/** HKDF-HMAC-SHA256 (RFC 5869) with the transcript hash as salt. */
internal fun hkdfSha256(
    ikm: ByteArray,
    salt: ByteArray,
    info: ByteArray,
    length: Int,
): ByteArray {
    require(length in 1..(255 * 32)) { "bad HKDF length" }
    val prk = hmacSha256(salt, ikm)
    val out = ByteArrayOutputStream()
    var previous = ByteArray(0)
    var counter = 1
    while (out.size() < length) {
        previous = hmacSha256(
            prk, previous + info + byteArrayOf(counter.toByte()),
        )
        out.write(previous)
        counter++
    }
    return out.toByteArray().copyOf(length)
}

/**
 * One established live-sync session. Direction keys are separate and
 * every frame's AAD binds transcript hash, direction and sequence.
 */
internal class LiveSyncSession(
    private val localRole: LiveSyncRole,
    private val transcriptHash: ByteArray,
    private val hostToJoinKey: SecretKeySpec,
    private val joinToHostKey: SecretKeySpec,
    val confirmation: LiveSyncConfirmation,
) {
    private fun keyFor(direction: LiveSyncRole): SecretKeySpec =
        if (direction == LiveSyncRole.HOST) hostToJoinKey else joinToHostKey

    private fun other(role: LiveSyncRole): LiveSyncRole =
        if (role == LiveSyncRole.HOST) LiveSyncRole.JOIN else LiveSyncRole.HOST

    private fun aad(direction: LiveSyncRole, sequence: Long): ByteArray {
        val out = ByteArrayOutputStream()
        lengthPrefixed(out, LIVE_SYNC_MAGIC.toByteArray(Charsets.US_ASCII))
        lengthPrefixed(out, transcriptHash)
        lengthPrefixed(
            out,
            "${direction.label}-to-${other(direction).label}"
                .toByteArray(Charsets.US_ASCII),
        )
        val seq = ByteArray(8)
        var value = sequence
        for (i in 7 downTo 0) {
            seq[i] = (value and 0xFF).toByte()
            value = value ushr 8
        }
        lengthPrefixed(out, seq)
        return out.toByteArray()
    }

    fun encrypt(
        sequence: Long,
        plaintext: ByteArray,
        random: SecureRandom,
    ): ByteArray {
        require(sequence >= 0) { "bad sequence" }
        val iv = ByteArray(12).also { random.nextBytes(it) }
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.ENCRYPT_MODE, keyFor(localRole), GCMParameterSpec(128, iv),
        )
        cipher.updateAAD(aad(localRole, sequence))
        return iv + cipher.doFinal(plaintext)
    }

    fun decrypt(sequence: Long, frame: ByteArray): ByteArray {
        require(sequence >= 0) { "bad sequence" }
        require(frame.size > 12) { "frame too small" }
        val peer = other(localRole)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            keyFor(peer),
            GCMParameterSpec(128, frame.copyOfRange(0, 12)),
        )
        cipher.updateAAD(aad(peer, sequence))
        return cipher.doFinal(frame.copyOfRange(12, frame.size))
    }
}

internal fun establishLiveSyncSession(
    localRole: LiveSyncRole,
    localKeyPair: KeyPair,
    hostHello: LiveSyncHello,
    joinHello: LiveSyncHello,
): LiveSyncSession {
    val peerHello = if (localRole == LiveSyncRole.HOST) joinHello else hostHello
    val peerKey = decodeP256PublicKey(peerHello.publicKeyBytes)
    val agreement = KeyAgreement.getInstance("ECDH")
    agreement.init(localKeyPair.private)
    agreement.doPhase(peerKey, true)
    val secret = agreement.generateSecret()
    try {
        require(secret.isNotEmpty() && secret.any { it.toInt() != 0 }) {
            "empty ECDH secret"
        }
        val transcript = liveSyncTranscript(
            hostHello.frameBytes, joinHello.frameBytes,
        )
        val transcriptHash = MessageDigest.getInstance("SHA-256")
            .digest(transcript)
        fun derive(label: String): SecretKeySpec {
            val info = ByteArrayOutputStream().also { out ->
                lengthPrefixed(out, label.toByteArray(Charsets.US_ASCII))
                lengthPrefixed(out, transcriptHash)
            }.toByteArray()
            return SecretKeySpec(
                hkdfSha256(secret, transcriptHash, info, 32), "AES",
            )
        }
        return LiveSyncSession(
            localRole = localRole,
            transcriptHash = transcriptHash,
            hostToJoinKey = derive("PGSYNC-LIVE-2 host-to-join"),
            joinToHostKey = derive("PGSYNC-LIVE-2 join-to-host"),
            confirmation = PairingConfirmation
                .fromTranscriptHash(transcriptHash),
        )
    } finally {
        secret.fill(0)
    }
}

internal fun generateP256KeyPair(random: SecureRandom): KeyPair {
    val generator = KeyPairGenerator.getInstance("EC")
    generator.initialize(ECGenParameterSpec("secp256r1"), random)
    return generator.generateKeyPair()
}

private fun writeFrame(output: DataOutputStream, bytes: ByteArray) {
    require(bytes.size <= MAX_FRAME_BYTES) { "frame too large" }
    output.writeInt(bytes.size)
    output.write(bytes)
    output.flush()
}

private fun readFrame(input: DataInputStream): ByteArray {
    val size = input.readInt()
    require(size in 1..MAX_FRAME_BYTES) { "bad frame size: $size" }
    val bytes = ByteArray(size)
    input.readFully(bytes)
    return bytes
}

/**
 * Protocol exchange over already-connected streams. Kept separate from
 * sockets so the full handshake is testable without a network.
 */
internal fun liveSyncHostExchange(
    rawInput: InputStream,
    rawOutput: OutputStream,
    payload: ByteArray,
    onConfirmation: (LiveSyncConfirmation) -> Unit,
    awaitConfirm: () -> Boolean,
    isCancelled: () -> Boolean = { false },
): ByteArray {
    val input = DataInputStream(rawInput)
    val output = DataOutputStream(rawOutput)
    try {
        val random = SecureRandom()
        val keyPair = generateP256KeyPair(random)
        val nonce = ByteArray(NONCE_BYTES).also { random.nextBytes(it) }
        val hostHello = buildLiveSyncHello(LiveSyncRole.HOST, keyPair, nonce)
        writeFrame(output, hostHello.frameBytes)
        val joinHello = parseLiveSyncHello(
            readFrame(input), LiveSyncRole.JOIN,
        )
        val session = establishLiveSyncSession(
            LiveSyncRole.HOST, keyPair, hostHello, joinHello,
        )
        onConfirmation(session.confirmation)
        // The peer must confirm first; then the local user. No payload
        // moves until both authenticated confirmations exist.
        val peerConfirm = session.decrypt(0, readFrame(input)).decodeToString()
        require(peerConfirm == CONFIRM_PLAINTEXT) { "peer did not confirm" }
        require(!isCancelled() && awaitConfirm()) {
            "local user did not confirm"
        }
        writeFrame(
            output,
            session.encrypt(
                0, CONFIRM_PLAINTEXT.toByteArray(Charsets.US_ASCII), random,
            ),
        )
        writeFrame(output, session.encrypt(1, payload, random))
        return session.decrypt(1, readFrame(input))
    } finally {
        runCatching { rawOutput.close() }
        runCatching { rawInput.close() }
    }
}

internal fun liveSyncJoinExchange(
    rawInput: InputStream,
    rawOutput: OutputStream,
    payload: ByteArray,
    onConfirmation: (LiveSyncConfirmation) -> Unit,
    awaitConfirm: () -> Boolean,
    isCancelled: () -> Boolean = { false },
): ByteArray {
    val input = DataInputStream(rawInput)
    val output = DataOutputStream(rawOutput)
    try {
        val hostHello = parseLiveSyncHello(
            readFrame(input), LiveSyncRole.HOST,
        )
        val random = SecureRandom()
        val keyPair = generateP256KeyPair(random)
        val nonce = ByteArray(NONCE_BYTES).also { random.nextBytes(it) }
        val joinHello = buildLiveSyncHello(LiveSyncRole.JOIN, keyPair, nonce)
        writeFrame(output, joinHello.frameBytes)
        val session = establishLiveSyncSession(
            LiveSyncRole.JOIN, keyPair, hostHello, joinHello,
        )
        onConfirmation(session.confirmation)
        require(!isCancelled() && awaitConfirm()) {
            "local user did not confirm"
        }
        writeFrame(
            output,
            session.encrypt(
                0, CONFIRM_PLAINTEXT.toByteArray(Charsets.US_ASCII), random,
            ),
        )
        val peerConfirm = session.decrypt(0, readFrame(input)).decodeToString()
        require(peerConfirm == CONFIRM_PLAINTEXT) { "peer did not confirm" }
        val remote = session.decrypt(1, readFrame(input))
        writeFrame(output, session.encrypt(1, payload, random))
        return remote
    } finally {
        runCatching { rawOutput.close() }
        runCatching { rawInput.close() }
    }
}

/**
 * Host side. [run] blocks; call it on a worker thread.
 * [onConfirmation] fires once the ECDH transcript exists; the user
 * must compare the fingerprint/phrase on both devices and confirm
 * before any payload moves. Returns the peer payload.
 */
class LiveSyncHost(
    private val payload: ByteArray,
    private val onConfirmation: (LiveSyncConfirmation) -> Unit,
    private val awaitConfirm: () -> Boolean,
    private val acceptTimeoutMs: Int = 120_000,
) {
    private val server = ServerSocket(0)
    @Volatile private var socket: Socket? = null
    @Volatile private var cancelled = false

    val port: Int get() = server.localPort

    fun cancel() {
        cancelled = true
        runCatching { socket?.close() }
        runCatching { server.close() }
    }

    fun run(): ByteArray {
        try {
            server.soTimeout = acceptTimeoutMs
            val peer = server.accept()
            socket = peer
            // Same-Wi-Fi only: a peer outside the private LAN ranges
            // is dropped before any handshake byte is read.
            val peerAddress = peer.inetAddress
            require(
                peerAddress != null &&
                    (peerAddress.isLoopbackAddress ||
                        isPrivateLanIpv4(peerAddress.hostAddress)),
            ) { "live-sync peer is not on the local network" }
            peer.soTimeout = 90_000
            return liveSyncHostExchange(
                peer.getInputStream(), peer.getOutputStream(),
                payload, onConfirmation, awaitConfirm,
            ) { cancelled }
        } finally {
            cancel()
        }
    }
}

/** Joiner side; same contract as [LiveSyncHost]. No pairing code. */
class LiveSyncJoin(
    private val hostAddress: String,
    private val port: Int,
    private val payload: ByteArray,
    private val onConfirmation: (LiveSyncConfirmation) -> Unit,
    private val awaitConfirm: () -> Boolean,
) {
    @Volatile private var socket: Socket? = null
    @Volatile private var cancelled = false

    fun cancel() {
        cancelled = true
        runCatching { socket?.close() }
    }

    fun run(): ByteArray {
        // Same-Wi-Fi only, enforced before connecting: private IPv4
        // literal only, never a public address or a DNS name.
        require(isPrivateLanIpv4(hostAddress)) {
            "live-sync address is not a private local-network address"
        }
        val peer = Socket()
        socket = peer
        try {
            peer.connect(InetSocketAddress(hostAddress, port), 15_000)
            peer.soTimeout = 90_000
            return liveSyncJoinExchange(
                peer.getInputStream(), peer.getOutputStream(),
                payload, onConfirmation, awaitConfirm,
            ) { cancelled }
        } finally {
            cancel()
        }
    }
}

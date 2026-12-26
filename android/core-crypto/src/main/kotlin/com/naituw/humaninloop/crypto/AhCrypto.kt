package com.naituw.humaninloop.crypto

import org.bouncycastle.crypto.InvalidCipherTextException
import org.bouncycastle.crypto.agreement.X25519Agreement
import org.bouncycastle.crypto.digests.SHA256Digest
import org.bouncycastle.crypto.generators.HKDFBytesGenerator
import org.bouncycastle.crypto.macs.HMac
import org.bouncycastle.crypto.modes.ChaCha20Poly1305
import org.bouncycastle.crypto.params.AEADParameters
import org.bouncycastle.crypto.params.HKDFParameters
import org.bouncycastle.crypto.params.KeyParameter
import org.bouncycastle.crypto.params.X25519PrivateKeyParameters
import org.bouncycastle.crypto.params.X25519PublicKeyParameters
import java.io.ByteArrayOutputStream
import java.security.SecureRandom
import java.util.Locale

/**
 * Where an encrypted envelope travels; bound into ChaCha20-Poly1305 AAD so ciphertexts
 * cannot be replayed across topics or between MQTT topics and push notifications.
 */
sealed class EnvelopeScope {
    data class Topic(val topic: String) : EnvelopeScope()
    data object Push : EnvelopeScope()
}

/**
 * Wire protocol v1 cryptographic primitives: X25519, HKDF-SHA256, HMAC-SHA256, and ChaCha20-Poly1305.
 * Uses BouncyCastle lightweight APIs so behavior is identical on desktop JVM tests and Android API 26+.
 * Mirrors `AHProtocol/Crypto.swift` and `src-tauri/src/ios/crypto.rs`, pinned by `ios/Fixtures/wire-v1/crypto.json`.
 */
object AhCrypto {
    const val KEY_LENGTH = 32
    const val NONCE_LENGTH = 12
    const val TAG_LENGTH = 16

    private val secureRandom = SecureRandom()

    /**
     * Ephemeral X25519 key pair used during pairing.
     */
    class KeyPair private constructor(private val privateKey: X25519PrivateKeyParameters) {
        val publicKey: ByteArray
            get() = privateKey.generatePublicKey().encoded

        val secretKey: ByteArray
            get() = privateKey.encoded

        constructor() : this(X25519PrivateKeyParameters(secureRandom))

        /**
         * Computes the raw 32-byte X25519 shared secret with [peerPublic].
         * Returns `null` if [peerPublic] is not 32 bytes or produces a non-contributory all-zero secret.
         */
        fun sharedSecret(peerPublic: ByteArray): ByteArray? {
            if (peerPublic.size != KEY_LENGTH) return null
            val peer = try {
                X25519PublicKeyParameters(peerPublic, 0)
            } catch (_: IllegalArgumentException) {
                return null
            }
            val agreement = X25519Agreement()
            agreement.init(privateKey)
            val shared = ByteArray(agreement.agreementSize)
            try {
                agreement.calculateAgreement(peer, shared, 0)
            } catch (_: IllegalStateException) {
                return null
            } catch (_: IllegalArgumentException) {
                return null
            }
            // Constant-time non-zero check to reject low-order points.
            var diff = 0
            for (b in shared) {
                diff = diff or (b.toInt() and 0xFF)
            }
            return if (diff != 0) shared else null
        }

        companion object {
            /**
             * Restores an X25519 key pair from a 32-byte raw private scalar (fixtures and tests).
             */
            fun fromSecret(secret: ByteArray): KeyPair {
                require(secret.size == KEY_LENGTH) { "X25519 secret must be $KEY_LENGTH bytes" }
                return KeyPair(X25519PrivateKeyParameters(secret, 0))
            }
        }
    }

    /**
     * Symmetric directional keys and SAS key derived during pairing.
     */
    data class PairKeys(
        val m2p: ByteArray,
        val p2m: ByteArray,
        val sas: ByteArray,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is PairKeys) return false
            return m2p.contentEquals(other.m2p) && p2m.contentEquals(other.p2m) && sas.contentEquals(other.sas)
        }

        override fun hashCode(): Int {
            var result = m2p.contentHashCode()
            result = 31 * result + p2m.contentHashCode()
            result = 31 * result + sas.contentHashCode()
            return result
        }
    }

    /**
     * Transcript inputs bound into [derivePairKeys].
     */
    data class PairContext(
        val macId: String,
        val phoneId: String,
        val ticketId: String,
        val ticketSecret: ByteArray,
        val macPublic: ByteArray,
        val phonePublic: ByteArray,
    ) {
        override fun equals(other: Any?): Boolean {
            if (this === other) return true
            if (other !is PairContext) return false
            return macId == other.macId &&
                phoneId == other.phoneId &&
                ticketId == other.ticketId &&
                ticketSecret.contentEquals(other.ticketSecret) &&
                macPublic.contentEquals(other.macPublic) &&
                phonePublic.contentEquals(other.phonePublic)
        }

        override fun hashCode(): Int {
            var result = macId.hashCode()
            result = 31 * result + phoneId.hashCode()
            result = 31 * result + ticketId.hashCode()
            result = 31 * result + ticketSecret.contentHashCode()
            result = 31 * result + macPublic.contentHashCode()
            result = 31 * result + phonePublic.contentHashCode()
            return result
        }
    }

    /**
     * `k_t = HKDF-SHA256(ikm = ticketSecret, salt = "ah1-ticket", info = ticketId, L = 32)`.
     */
    fun ticketKey(ticketSecret: ByteArray, ticketId: String): ByteArray =
        hkdfSha256(
            ikm = ticketSecret,
            salt = "ah1-ticket".toByteArray(Charsets.UTF_8),
            info = ticketId.toByteArray(Charsets.UTF_8),
            length = KEY_LENGTH,
        )

    /**
     * `okm = HKDF-SHA256(ikm = ss, salt = ticketSecret,
     * info = "ah1-pair" || 0x00 || macId || 0x00 || phoneId || 0x00 || ticketId || 0x00 || eMacPub || ePhonePub,
     * L = 96)`, split into `m2p[0..32]`, `p2m[32..64]`, `sas[64..96]`.
     */
    fun derivePairKeys(sharedSecret: ByteArray, context: PairContext): PairKeys {
        val info = ByteArrayOutputStream(160)
        info.write("ah1-pair".toByteArray(Charsets.UTF_8))
        for (part in arrayOf(context.macId, context.phoneId, context.ticketId)) {
            info.write(0)
            info.write(part.toByteArray(Charsets.UTF_8))
        }
        info.write(0)
        info.write(context.macPublic)
        info.write(context.phonePublic)
        val okm = hkdfSha256(
            ikm = sharedSecret,
            salt = context.ticketSecret,
            info = info.toByteArray(),
            length = KEY_LENGTH * 3,
        )
        return PairKeys(
            m2p = okm.copyOfRange(0, 32),
            p2m = okm.copyOfRange(32, 64),
            sas = okm.copyOfRange(64, 96),
        )
    }

    /**
     * Six-digit SAS verification code: first 4 bytes of `HMAC-SHA256(kSas, "ah1-sas")`
     * as an unsigned big-endian 32-bit integer modulo 1,000,000, zero-padded.
     */
    fun sasCode(kSas: ByteArray): String {
        val mac = hmacSha256(kSas, "ah1-sas".toByteArray(Charsets.UTF_8))
        val n = (
            ((mac[0].toLong() and 0xFFL) shl 24) or
                ((mac[1].toLong() and 0xFFL) shl 16) or
                ((mac[2].toLong() and 0xFFL) shl 8) or
                (mac[3].toLong() and 0xFFL)
            ) % 1_000_000L
        return String.format(Locale.US, "%06d", n)
    }

    /**
     * HKDF-SHA256 (RFC 5869).
     */
    fun hkdfSha256(ikm: ByteArray, salt: ByteArray, info: ByteArray, length: Int): ByteArray {
        val hkdf = HKDFBytesGenerator(SHA256Digest())
        hkdf.init(HKDFParameters(ikm, salt, info))
        val out = ByteArray(length)
        hkdf.generateBytes(out, 0, length)
        return out
    }

    /**
     * HMAC-SHA256 (RFC 2104).
     */
    fun hmacSha256(key: ByteArray, data: ByteArray): ByteArray {
        val hmac = HMac(SHA256Digest())
        hmac.init(KeyParameter(key))
        hmac.update(data, 0, data.size)
        val out = ByteArray(hmac.macSize)
        hmac.doFinal(out, 0)
        return out
    }

    /**
     * Builds the exact wire v1 ChaCha20-Poly1305 Associated Data string:
     * `"ah1|" + (<topic> or "push") + "|" + sender + "|" + kid + ("|z1" if compressed)`.
     */
    fun buildAad(scope: EnvelopeScope, sender: String, kid: Int, compressed: Boolean = false): ByteArray {
        val base = when (scope) {
            is EnvelopeScope.Topic -> "ah1|${scope.topic}|$sender|$kid"
            EnvelopeScope.Push -> "ah1|push|$sender|$kid"
        }
        val text = if (compressed) "$base|z1" else base
        return text.toByteArray(Charsets.UTF_8)
    }

    /**
     * Encrypts [plaintext] with ChaCha20-Poly1305 (RFC 8439), returning `ciphertext || tag(16)`.
     */
    fun seal(key: ByteArray, nonce: ByteArray, aad: ByteArray, plaintext: ByteArray): ByteArray {
        require(key.size == KEY_LENGTH) { "ChaCha20-Poly1305 key must be $KEY_LENGTH bytes" }
        require(nonce.size == NONCE_LENGTH) { "ChaCha20-Poly1305 nonce must be $NONCE_LENGTH bytes" }
        val cipher = ChaCha20Poly1305()
        cipher.init(true, AEADParameters(KeyParameter(key), TAG_LENGTH * 8, nonce, aad))
        val out = ByteArray(cipher.getOutputSize(plaintext.size))
        var len = cipher.processBytes(plaintext, 0, plaintext.size, out, 0)
        len += cipher.doFinal(out, len)
        return if (len == out.size) out else out.copyOf(len)
    }

    /**
     * Decrypts `ciphertext || tag(16)` with ChaCha20-Poly1305 (RFC 8439).
     * Returns `null` when parameters are invalid or authentication fails.
     */
    fun open(key: ByteArray, nonce: ByteArray, aad: ByteArray, ciphertext: ByteArray): ByteArray? {
        if (key.size != KEY_LENGTH || nonce.size != NONCE_LENGTH || ciphertext.size < TAG_LENGTH) {
            return null
        }
        val cipher = ChaCha20Poly1305()
        cipher.init(false, AEADParameters(KeyParameter(key), TAG_LENGTH * 8, nonce, aad))
        val out = ByteArray(cipher.getOutputSize(ciphertext.size))
        return try {
            var len = cipher.processBytes(ciphertext, 0, ciphertext.size, out, 0)
            len += cipher.doFinal(out, len)
            if (len == out.size) out else out.copyOf(len)
        } catch (_: InvalidCipherTextException) {
            null
        }
    }
}

package com.cove.bridge.near

import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.MessageDigest
import java.security.PrivateKey
import java.security.SecureRandom
import java.security.spec.X509EncodedKeySpec
import javax.crypto.KeyAgreement
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

/**
 * Cove Nearby (item 289.1): the arithmetic two phones agree on their keys with. Nothing here knows Android, so both ends run
 * against each other on the PC (tools/cove/near_deneme.sh).
 */
internal object NearCrypto {
    private val random = SecureRandom()

    /** What stands before the 32 raw bytes of an X25519 public key in its X.509 form. */
    private val X25519_HEAD = byteArrayOf(0x30, 0x2a, 0x30, 0x05, 0x06, 0x03, 0x2b, 0x65, 0x6e, 0x03, 0x21, 0x00)
    const val KEY_SIZE = 32
    const val NONCE_SIZE = 16

    class Ephemeral(val secret: PrivateKey, val public: ByteArray)

    fun bytes(n: Int) = ByteArray(n).also(random::nextBytes)

    fun ephemeral(): Ephemeral {
        val pair = KeyPairGenerator.getInstance("XDH").generateKeyPair()
        return Ephemeral(pair.private, pair.public.encoded.let { it.copyOfRange(it.size - KEY_SIZE, it.size) })
    }

    fun agree(mine: Ephemeral, theirs: ByteArray): ByteArray {
        val key = KeyFactory.getInstance("XDH").generatePublic(X509EncodedKeySpec(X25519_HEAD + theirs))
        val shared = KeyAgreement.getInstance("XDH").run {
            init(mine.secret)
            doPhase(key, true)
            generateSecret()
        }
        // a point of small order gives the same secret to everybody
        if (shared.all { it == 0.toByte() }) throw NearException(NearException.BROKEN, "bad key")
        return shared
    }

    fun sha256(vararg parts: ByteArray): ByteArray =
        MessageDigest.getInstance("SHA-256").run {
            parts.forEach(::update)
            digest()
        }

    fun hmac(key: ByteArray, vararg parts: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").run {
            init(SecretKeySpec(key, "HmacSHA256"))
            parts.forEach(::update)
            doFinal()
        }
}

/** Every key of one meeting, out of the shared secret and all that was said in the open (HKDF, RFC 5869). */
internal class NearKeys(shared: ByteArray, val transcript: ByteArray) {
    private val root = NearCrypto.hmac(transcript, shared)

    /** 32 bytes for one use, named by [use]. */
    fun key(use: String): ByteArray = NearCrypto.hmac(root, "cove-near/$use".toByteArray(), byteArrayOf(1))

    /**
     * Six digits, the same on both screens only when nobody stands between the two phones: the sender commits to its key
     * before it sees the receiver's, so one in the middle has a single try in a million.
     */
    val code: String by lazy {
        val k = key("code")
        var n = 0L
        for (i in 0 until 7) n = (n shl 8) or (k[i].toLong() and 0xff)
        "%06d".format(java.util.Locale.ROOT, n % 1_000_000)
    }
}

class NearException(val reason: String, message: String = reason, cause: Throwable? = null) :
    java.io.IOException(message, cause) {
    companion object {
        /** What the other side sent is not the protocol, or was changed on the way. */
        const val BROKEN = "broken"
        /** The link went away. */
        const val LOST = "lost"
        /** The other side takes only from devices that it knows. */
        const val UNKNOWN = "unknown"
        const val DECLINED = "declined"
        /** Its owner is already looking at another request. */
        const val BUSY = "busy"
        const val CANCELLED = "cancelled"
        /** Not enough room on the receiving phone. */
        const val FULL = "full"
        /** A file could not be read or written. */
        const val FILE = "file"
        const val TIMEOUT = "timeout"
        /** No Wi-Fi way between the two. */
        const val NO_WAY = "no_way"
    }
}

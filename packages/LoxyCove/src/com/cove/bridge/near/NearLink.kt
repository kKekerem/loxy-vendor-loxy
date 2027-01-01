package com.cove.bridge.near

import java.io.Closeable
import java.io.DataInputStream
import java.io.EOFException
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import javax.crypto.Cipher
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/** Two streams to the other phone: a Bluetooth channel or a Wi-Fi socket. */
class NearPipe(val input: InputStream, val output: OutputStream, private val onClose: () -> Unit) : Closeable {
    @Volatile
    private var closed = false

    override fun close() {
        if (closed) return
        closed = true
        runCatching(onClose)
    }
}

/**
 * Sealed frames over a [NearPipe]: length, then AES-256-GCM over the kind and the contents. The number of the frame is its
 * nonce, so a frame that is changed, repeated, left out or moved does not open. One thread may read while others send.
 */
internal class NearLink(private val pipe: NearPipe, sendKey: ByteArray, receiveKey: ByteArray) : Closeable {
    class Frame(val kind: Int, private val buffer: ByteArray, val offset: Int, val size: Int) {
        val bytes: ByteArray get() = buffer
        fun data() = DataInputStream(buffer.inputStream(offset, size))
    }

    private val sealer = Cipher.getInstance(CIPHER)
    private val opener = Cipher.getInstance(CIPHER)
    private val sendSpec = SecretKeySpec(sendKey, "AES")
    private val receiveSpec = SecretKeySpec(receiveKey, "AES")
    private var sent = 0L
    private var received = 0L
    private var out = ByteArray(0)
    private var sealedIn = ByteArray(0)
    private var openIn = ByteArray(0)
    private val head = ByteArray(4)

    @Synchronized
    fun send(kind: Int, data: ByteArray = EMPTY, offset: Int = 0, size: Int = data.size - offset) {
        require(size <= MAX_DATA)
        val whole = 4 + 1 + size + TAG
        if (out.size < whole) out = ByteArray(whole)
        ByteBuffer.wrap(out).putInt(1 + size + TAG)
        sealer.init(Cipher.ENCRYPT_MODE, sendSpec, GCMParameterSpec(TAG * 8, nonce(sent++)))
        sealer.updateAAD(out, 0, 4)
        var at = 4
        at += sealer.update(byteArrayOf(kind.toByte()), 0, 1, out, at)
        sealer.doFinal(data, offset, size, out, at)
        try {
            pipe.output.write(out, 0, whole)
            pipe.output.flush()
        } catch (e: IOException) {
            throw NearException(NearException.LOST, "send", e)
        }
    }

    /** The next frame; its bytes are good until the next call. */
    fun receive(): Frame {
        val size: Int
        try {
            readFully(pipe.input, head, 4)
            size = ByteBuffer.wrap(head).int
            if (size < 1 + TAG || size > 1 + MAX_DATA + TAG) throw NearException(NearException.BROKEN, "frame of $size")
            if (sealedIn.size < size) {
                sealedIn = ByteArray(size)
                openIn = ByteArray(size)
            }
            readFully(pipe.input, sealedIn, size)
        } catch (e: NearException) {
            throw e
        } catch (e: IOException) {
            throw NearException(NearException.LOST, "receive", e)
        }
        opener.init(Cipher.DECRYPT_MODE, receiveSpec, GCMParameterSpec(TAG * 8, nonce(received++)))
        opener.updateAAD(head, 0, 4)
        val n = try {
            opener.doFinal(sealedIn, 0, size, openIn, 0)
        } catch (e: java.security.GeneralSecurityException) {
            throw NearException(NearException.BROKEN, "seal", e)
        }
        return Frame(openIn[0].toInt() and 0xff, openIn, 1, n - 1)
    }

    override fun close() = pipe.close()

    private fun nonce(n: Long): ByteArray = ByteBuffer.allocate(12).putInt(0).putLong(n).array()

    companion object {
        private const val CIPHER = "AES/GCM/NoPadding"
        private const val TAG = 16
        /** An offer of five thousand files has to fit; the files themselves come in much smaller pieces. */
        const val MAX_DATA = 4 * 1024 * 1024
        private val EMPTY = ByteArray(0)

        fun readFully(input: InputStream, into: ByteArray, size: Int) {
            var at = 0
            while (at < size) {
                val n = input.read(into, at, size - at)
                if (n < 0) throw EOFException()
                at += n
            }
        }
    }
}

/**
 * The first words between two phones, in the open: the sender's promise about its key, the receiver's key, the sender's key.
 * All that follows is sealed.
 */
internal object NearHandshake {
    private val MAGIC = "CVN1".toByteArray()

    class Met(val keys: NearKeys, val link: NearLink)

    fun asSender(pipe: NearPipe): Met = guarded {
        val mine = NearCrypto.ephemeral()
        val nonce = NearCrypto.bytes(NearCrypto.NONCE_SIZE)
        val promise = NearCrypto.sha256(MAGIC, mine.public, nonce)
        pipe.output.write(MAGIC + promise)
        pipe.output.flush()
        val theirs = read(pipe, NearCrypto.KEY_SIZE)
        val theirNonce = read(pipe, NearCrypto.NONCE_SIZE)
        pipe.output.write(mine.public + nonce)
        pipe.output.flush()
        val keys = keys(NearCrypto.agree(mine, theirs), promise, theirs, theirNonce, mine.public, nonce)
        Met(keys, NearLink(pipe, keys.key(TO_RECEIVER), keys.key(TO_SENDER)))
    }

    fun asReceiver(pipe: NearPipe): Met = guarded {
        if (!read(pipe, MAGIC.size).contentEquals(MAGIC)) throw NearException(NearException.BROKEN, "not Cove")
        val promise = read(pipe, 32)
        val mine = NearCrypto.ephemeral()
        val nonce = NearCrypto.bytes(NearCrypto.NONCE_SIZE)
        pipe.output.write(mine.public + nonce)
        pipe.output.flush()
        val theirs = read(pipe, NearCrypto.KEY_SIZE)
        val theirNonce = read(pipe, NearCrypto.NONCE_SIZE)
        if (!NearCrypto.sha256(MAGIC, theirs, theirNonce).contentEquals(promise)) {
            throw NearException(NearException.BROKEN, "promise not kept")
        }
        val keys = keys(NearCrypto.agree(mine, theirs), promise, mine.public, nonce, theirs, theirNonce)
        Met(keys, NearLink(pipe, keys.key(TO_SENDER), keys.key(TO_RECEIVER)))
    }

    private fun keys(shared: ByteArray, vararg said: ByteArray) = NearKeys(shared, NearCrypto.sha256(MAGIC, *said))

    private fun read(pipe: NearPipe, size: Int) = ByteArray(size).also { NearLink.readFully(pipe.input, it, size) }

    private inline fun <T> guarded(block: () -> T): T =
        try {
            block()
        } catch (e: NearException) {
            throw e
        } catch (e: IOException) {
            throw NearException(NearException.LOST, "handshake", e)
        } catch (e: java.security.GeneralSecurityException) {
            throw NearException(NearException.BROKEN, "handshake", e)
        }

    const val TO_RECEIVER = "to-receiver"
    const val TO_SENDER = "to-sender"
}

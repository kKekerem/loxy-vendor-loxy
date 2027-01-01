package com.cove.bridge.pc

import com.cove.bridge.near.NearCrypto
import com.cove.bridge.near.NearException
import com.cove.bridge.near.NearKeys
import com.cove.bridge.near.NearLink
import com.cove.bridge.near.NearName
import com.cove.bridge.near.NearPipe
import com.cove.bridge.near.NearSelf
import com.cove.bridge.near.NearSession
import com.cove.bridge.near.NearWords.blob
import com.cove.bridge.near.NearWords.pack
import com.cove.bridge.near.NearWords.text
import com.cove.bridge.near.NearWords.unpack
import java.io.Closeable
import java.io.IOException
import java.security.GeneralSecurityException
import java.security.KeyFactory
import java.security.KeyPairGenerator
import java.security.PrivateKey
import java.security.PublicKey
import java.security.Signature
import java.security.spec.ECGenParameterSpec
import java.security.spec.X509EncodedKeySpec
import javax.crypto.KeyAgreement

/** The curve that both Android and Windows bring along: P-256. A key travels as its bare point, 65 bytes. */
internal object PcCurve {
    const val POINT = 65
    /** What stands before the point in the X.509 form of every P-256 key; no other curve fits behind it. */
    private val HEAD = byteArrayOf(
        0x30, 0x59, 0x30, 0x13, 0x06, 0x07, 0x2a, 0x86.toByte(), 0x48, 0xce.toByte(), 0x3d, 0x02, 0x01,
        0x06, 0x08, 0x2a, 0x86.toByte(), 0x48, 0xce.toByte(), 0x3d, 0x03, 0x01, 0x07, 0x03, 0x42, 0x00
    )

    class Own(val secret: PrivateKey, val point: ByteArray)

    fun fresh(): Own {
        val p = KeyPairGenerator.getInstance("EC").run {
            initialize(ECGenParameterSpec("secp256r1"))
            generateKeyPair()
        }
        return Own(p.private, pointOf(p.public.encoded))
    }

    fun pointOf(x509: ByteArray): ByteArray {
        if (x509.size != HEAD.size + POINT || !x509.copyOf(HEAD.size).contentEquals(HEAD)) throw GeneralSecurityException("not P-256")
        return x509.copyOfRange(HEAD.size, x509.size)
    }

    /** Throws when [point] does not lie on the curve. */
    private fun key(point: ByteArray): PublicKey {
        if (point.size != POINT || point[0].toInt() != 4) throw GeneralSecurityException("not a point")
        return KeyFactory.getInstance("EC").generatePublic(X509EncodedKeySpec(HEAD + point))
    }

    fun agree(mine: Own, theirs: ByteArray): ByteArray =
        KeyAgreement.getInstance("ECDH").run {
            init(mine.secret)
            doPhase(key(theirs), true)
            generateSecret()
        }

    fun signed(point: ByteArray, data: ByteArray, signature: ByteArray): Boolean =
        try {
            Signature.getInstance("SHA256withECDSA").run {
                initVerify(key(point))
                update(data)
                verify(signature)
            }
        } catch (e: GeneralSecurityException) {
            false
        }
}

/** The computer at the other end, proven: the same [key] every time it is the same computer. */
class PcPeer(val name: String, val id: String, val key: ByteArray)

/**
 * One sealed link from this phone to a computer. The first words are open: the phone's promise about its key, the computer's
 * key, the phone's key. Then the computer says who it is and proves it, and only then does the phone, so that whoever answers
 * in the computer's place learns nothing. [code] is the same on both screens when nobody stands between the two.
 */
internal class PcCall private constructor(val link: NearLink, private val keys: NearKeys, val peer: PcPeer) : Closeable {
    val code: String get() = keys.code

    /** The next word; STOP comes out as the exception that it carries. */
    fun hear(vararg expected: Int): NearLink.Frame {
        val f = link.receive()
        if (f.kind == PcWords.STOP) throw NearException(unpack(f) { text(40) }, "the computer stopped")
        if (f.kind !in expected) throw NearException(NearException.BROKEN, "word ${f.kind}")
        return f
    }

    /** The computer's answer to what was asked last, with the number that belongs to it. */
    fun welcome(): Long = unpack(hear(PcWords.WELCOME)) {
        val yes = readBoolean()
        val why = text(40)
        if (!yes) throw NearException(why.ifEmpty { NearException.DECLINED }, "not welcome")
        readLong()
    }

    fun stop(reason: String) {
        runCatching { link.send(PcWords.STOP, pack { text(reason) }) }
        close()
    }

    override fun close() = link.close()

    companion object {
        private val MAGIC = "CVP1".toByteArray()
        /** Asks a computer in the open what it is called; what it answers proves nothing. */
        val ASK = "CVPI".toByteArray()

        /** [wanted]: the key of the computer that this phone knows, or null while pairing. */
        fun open(pipe: NearPipe, self: NearSelf, id: String, purpose: Int, wanted: ByteArray?): PcCall =
            try {
                val (keys, link) = meet(pipe)
                val f = link.receive()
                if (f.kind != PcWords.WHO) throw NearException(NearException.BROKEN, "word ${f.kind}")
                val peer = unpack(f) {
                    val name = text(400)
                    val theirId = text(100)
                    val key = blob(PcCurve.POINT)
                    val signature = blob(200)
                    if (!PcCurve.signed(key, proof(keys, "pc"), signature)) throw NearException(NearException.BROKEN, "signature")
                    PcPeer(NearName.safe(name).take(40), theirId, key)
                }
                if (wanted != null && !NearSession.sameBytes(wanted, peer.key)) throw NearException(STRANGER, "another computer")
                link.send(PcWords.WHO, pack {
                    text(self.name)
                    text(id)
                    blob(PcCurve.pointOf(self.publicKey))
                    blob(self.sign(proof(keys, "phone")))
                    writeByte(purpose)
                })
                PcCall(link, keys, peer).also { if (purpose != PcWords.FOR_PAIR) it.welcome() }
            } catch (e: IOException) {
                pipe.close()
                throw e as? NearException ?: NearException(NearException.LOST, "handshake", e)
            } catch (e: GeneralSecurityException) {
                pipe.close()
                throw NearException(NearException.BROKEN, "handshake", e)
            }

        private fun meet(pipe: NearPipe): Pair<NearKeys, NearLink> {
            val mine = PcCurve.fresh()
            val nonce = NearCrypto.bytes(NearCrypto.NONCE_SIZE)
            val promise = NearCrypto.sha256(MAGIC, mine.point, nonce)
            pipe.output.write(MAGIC + promise)
            pipe.output.flush()
            val theirs = ByteArray(PcCurve.POINT)
            NearLink.readFully(pipe.input, theirs, theirs.size)
            val theirNonce = ByteArray(NearCrypto.NONCE_SIZE)
            NearLink.readFully(pipe.input, theirNonce, theirNonce.size)
            pipe.output.write(mine.point + nonce)
            pipe.output.flush()
            val said = NearCrypto.sha256(MAGIC, promise, theirs, theirNonce, mine.point, nonce)
            val keys = NearKeys(PcCurve.agree(mine, theirs), said)
            return keys to NearLink(pipe, keys.key(TO_PC), keys.key(TO_PHONE))
        }

        private fun proof(keys: NearKeys, who: String) = "cove-pc-id/$who/".toByteArray() + keys.transcript

        private const val TO_PC = "to-pc"
        private const val TO_PHONE = "to-phone"
        /** Somebody answers, but it is not the computer that this phone knows. */
        const val STRANGER = "stranger"
    }
}

package com.cove.bridge.near

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.IOException

/** What the two phones say to each other inside the sealed link. A newer Cove may add fields at the end of any of these. */
internal object NearWords {
    const val WHO = 1
    const val OFFER = 2
    const val ANSWER = 3
    /** Receiver: how it can be reached. Sender: which way it takes, or that it needs the receiver's own network. */
    const val ROUTE = 4
    /** Receiver: from which file, from which byte of it. */
    const val NEED = 5
    const val DATA = 6
    const val FILE_END = 7
    const val DONE = 8
    const val STOP = 9
    /** Sender: still here, but the app that owns the file takes its time to hand it over (a file in the cloud). */
    const val PULSE = 10

    const val MAX_FILES = 5000
    private const val MAX_TEXT = 200_000

    inline fun pack(block: DataOutputStream.() -> Unit): ByteArray =
        ByteArrayOutputStream().also { DataOutputStream(it).block() }.toByteArray()

    inline fun <T> unpack(frame: NearLink.Frame, block: DataInputStream.() -> T): T =
        try {
            frame.data().block()
        } catch (e: NearException) {
            throw e
        } catch (e: IOException) {
            throw NearException(NearException.BROKEN, "word ${frame.kind}", e)
        }

    fun DataOutputStream.text(s: String) {
        val b = s.toByteArray()
        writeInt(b.size)
        write(b)
    }

    fun DataInputStream.text(limit: Int = MAX_TEXT): String = String(blob(limit))

    fun DataOutputStream.blob(b: ByteArray) {
        writeInt(b.size)
        write(b)
    }

    fun DataInputStream.blob(limit: Int): ByteArray {
        val n = readInt()
        if (n < 0 || n > limit) throw NearException(NearException.BROKEN, "field of $n")
        return ByteArray(n).also(::readFully)
    }
}

/** One thing that is sent. [size] is -1 when the app that shares it does not tell. */
data class NearItem(val name: String, val mime: String, val size: Long)

/** What is offered: files, or a [text] (a link, a note). */
data class NearOffer(val items: List<NearItem>, val text: String? = null) {
    val totalBytes: Long get() = if (items.any { it.size < 0 }) -1 else items.sumOf { it.size }
}

/** The other phone, once it has proven who it is. [known] = both phones remember each other, so no code is compared. */
data class NearPeer(val id: String, val name: String, val known: Boolean, val code: String)

/** A device that this phone remembers. [sight] lets this phone recognise it while it hides from everybody else. */
data class NearKnown(val id: String, val name: String, val sight: ByteArray)

/** A Wi-Fi network that the receiving phone opens for one transfer. */
data class NearDirect(val network: String, val password: String)

/** Where the receiver waits for the files, in the network that it is in. */
internal class Route(val hosts: List<String>, val port: Int)

/** Who this phone is. The key never leaves the phone; [sign] proves that it is here. */
interface NearSelf {
    val name: String
    /** The public half, X.509. */
    val publicKey: ByteArray
    /** What a remembered device needs to recognise this phone while it hides. */
    val sight: ByteArray
    fun sign(data: ByteArray): ByteArray
    fun known(id: String): NearKnown?
    fun remember(device: NearKnown)
}

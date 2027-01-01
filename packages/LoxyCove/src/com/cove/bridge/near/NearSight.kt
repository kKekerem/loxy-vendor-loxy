package com.cove.bridge.near

import java.nio.ByteBuffer

/**
 * What a phone says in the air over Bluetooth, 15 bytes of Cove's own field: "CV", version, role, how to call it, and a tag.
 * A phone open to everybody adds its name in a second field. A phone that hides says only the tag, which a device that it
 * remembers can work out with the key it was given, and nobody else can tie to anything: it changes every quarter hour.
 */
internal object NearSight {
    const val ROLE = 3
    private const val VERSION = 1
    private const val SALT = 4
    private const val PRINT = 5
    /** "CV", version, role, channel (2), salt, print. */
    const val SIZE = 6 + SALT + PRINT
    /** What is left of a 31 byte answer after the field's own head. */
    const val MAX_NAME = 27

    class Seen(val channel: Int, val tag: ByteArray)

    fun write(channel: Int, sight: ByteArray, salt: ByteArray = NearCrypto.bytes(SALT)): ByteArray =
        ByteBuffer.allocate(SIZE).put('C'.code.toByte()).put('V'.code.toByte()).put(VERSION.toByte()).put(ROLE.toByte())
            .putShort(channel.toShort()).put(salt).put(print(sight, salt)).array()

    fun read(data: ByteArray): Seen? {
        if (data.size < SIZE || data[0] != 'C'.code.toByte() || data[1] != 'V'.code.toByte() || data[3].toInt() != ROLE) return null
        return Seen(((data[4].toInt() and 0xff) shl 8) or (data[5].toInt() and 0xff), data.copyOfRange(6, SIZE))
    }

    fun isFrom(tag: ByteArray, sight: ByteArray): Boolean =
        NearSession.sameBytes(print(sight, tag.copyOf(SALT)), tag.copyOfRange(SALT, SALT + PRINT))

    private fun print(sight: ByteArray, salt: ByteArray) = NearCrypto.hmac(sight, "cove-near-sight".toByteArray(), salt).copyOf(PRINT)

    /** [name] in as many whole letters as fit. */
    fun shortName(name: String): ByteArray {
        var n = name
        while (n.toByteArray().size > MAX_NAME) n = n.dropLast(if (n.last().isLowSurrogate()) 2 else 1)
        return n.toByteArray()
    }
}

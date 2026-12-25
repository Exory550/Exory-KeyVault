package com.exory.keyvault

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class KdbxTest {
    private val pw = "correct horse".toCharArray()
    private val xml = "<KeePassFile/>".toByteArray()

    private fun sealed(chacha: Boolean): ByteArray {
        val prm = KdfParams(true, Kdbx.rand(32), 1, 1024, 1)
        return Kdbx.seal(xml, listOf(byteArrayOf(1, 2, 3)), Kdbx.rand(64), prm, Kdbx.transform(pw, prm, argon2), chacha)
    }

    private fun roundTrip(chacha: Boolean) {
        val o = Kdbx.open(sealed(chacha), pw, argon2)!!
        assertArrayEquals(xml, o.xml)
        assertArrayEquals(byteArrayOf(1, 2, 3), o.binaries.single())
        assertEquals(chacha, o.chachaOuter)
    }

    @Test fun roundTripAes() = roundTrip(false)
    @Test fun roundTripChaCha() = roundTrip(true)

    @Test fun wrongPasswordReturnsNull() =
        assertNull(Kdbx.open(sealed(false), "wrong".toCharArray(), argon2))

    @Test fun tamperedBlockIsRejected() {
        val b = sealed(false)
        b[b.size - 60] = (b[b.size - 60].toInt() xor 1).toByte()
        assertThrows(KdbxError::class.java) { Kdbx.open(b, pw, argon2) }
    }

    @Test fun everyTruncationRaisesKdbxError() {
        val b = sealed(false)
        for (n in 0 until b.size) assertThrows(KdbxError::class.java, { Kdbx.open(b.copyOf(n), pw, argon2) }, "length $n")
    }

    @Test fun hugeAndNegativeFieldLengthsAreRejected() {
        for (len in listOf(0x7F, 0xFF)) {
            val b = sealed(false)
            for (i in 13..16) b[i] = 0xFF.toByte()
            b[16] = len.toByte()
            assertThrows(KdbxError::class.java) { Kdbx.open(b, pw, argon2) }
        }
    }

    @Test fun nonKdbxIsRejected() {
        val e = assertThrows(KdbxError::class.java) { Kdbx.open(ByteArray(200), pw, argon2) }
        assertEquals("notkdbx", e.code)
    }
}

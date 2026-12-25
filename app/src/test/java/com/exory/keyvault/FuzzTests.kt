package com.exory.keyvault

import com.code_intelligence.jazzer.api.FuzzedDataProvider
import com.code_intelligence.jazzer.junit.FuzzTest
import java.io.File
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.MessageDigest

/** Without JAZZER_FUZZ=1 these run once on seed inputs; with it they fuzz. */
class FuzzTests {
    private val pw = "fuzz".toCharArray()

    private fun openOnlyRaisesKdbxError(b: ByteArray) {
        try { Kdbx.open(b, pw, fastKdf) } catch (_: KdbxError) {}
    }

    @FuzzTest(maxDuration = "3m")
    fun openRaw(data: ByteArray) = openOnlyRaisesKdbxError(data)

    /** Adds a valid signature and header hash so the fuzzer reaches the header and KDF parsers. */
    @FuzzTest(maxDuration = "3m")
    fun openHeader(data: FuzzedDataProvider) {
        val fields = data.consumeBytes(2048)
        // Signature (8), minor version (2), major version (2), then the fuzzed fields.
        val fixed = Kdbx.hex("03D9A29A67FB4BB5") + byteArrayOf(0, 0, 4, 0) + fields
        var end = 12
        val bb = ByteBuffer.wrap(fixed).order(ByteOrder.LITTLE_ENDIAN)
        while (end + 5 <= fixed.size) {
            val id = fixed[end].toInt()
            val n = bb.getInt(end + 1)
            if (n < 0 || n > fixed.size - end - 5) return
            end += 5 + n
            if (id == 0) break
        }
        val hash = MessageDigest.getInstance("SHA-256").digest(fixed.copyOf(end))
        openOnlyRaisesKdbxError(fixed.copyOf(end) + hash + data.consumeRemainingAsBytes() + ByteArray(64))
    }

    /** Authenticated file with hostile XML: exercises the vault's XML handling. */
    @FuzzTest(maxDuration = "3m")
    fun unlockHostileXml(xml: ByteArray) {
        val prm = KdfParams(true, ByteArray(32), 1, 1024, 1)
        val file = File.createTempFile("fuzz", ".kdbx")
        try {
            file.writeBytes(Kdbx.seal(xml, emptyList(), ByteArray(64), prm, Kdbx.transform(pw, prm, fastKdf), false))
            val v = Vault(file, fastKdf)
            try {
                v.unlock(pw)
                v.entries
                v.groupTree
                v.icons
            } catch (_: Exception) {
                // The UI catches exceptions here; crashes, hangs and Errors are the findings.
            }
        } finally {
            file.delete()
        }
    }

    @FuzzTest(maxDuration = "2m")
    fun totpAndUrls(data: FuzzedDataProvider) {
        Totp.parse(data.consumeString(300))?.let { Totp.code(it, 0) }
        Match.host(data.consumeString(300))
        Totp.parse("otpauth://totp/x?" + data.consumeRemainingAsString())
    }
}

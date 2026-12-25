package com.exory.keyvault

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import java.io.File

class VaultTest {
    @TempDir lateinit var dir: File
    private fun pw() = "master".toCharArray()

    @Test fun entrySurvivesLockAndUnlock() {
        val v = Vault(File(dir, "vault.kdbx"), argon2)
        v.create(pw())
        v.upsert(Entry("", "Mail", "me", "s3cret<&>", "https://example.com", "note"),
            addFiles = listOf("a.txt" to "hello".toByteArray()))
        v.lock()
        assertFalse(v.unlock("nope".toCharArray()))
        assertTrue(v.unlock(pw()))
        val e = v.entries.single()
        assertEquals("s3cret<&>", e.pass)
        assertEquals("hello", String(v.attachmentData(e.attachments.single().ref)!!))
        assertFalse(String(v.exportBytes(), Charsets.ISO_8859_1).contains("s3cret"))
    }

    /** File written by pykeepass (independent implementation), password "interop-test". */
    @Test fun opensDatabaseFromAnotherImplementation() {
        val f = File(dir, "vault.kdbx")
        f.writeBytes(javaClass.getResourceAsStream("/pykeepass.kdbx")!!.readBytes())
        val v = Vault(f, argon2)
        assertTrue(v.unlock("interop-test".toCharArray()))
        val e = v.entries.single()
        assertEquals("Interop", e.title)
        assertEquals("pa55-from-pykeepass", e.pass)
    }

    @Test fun standardIconIsSaved() {
        val v = Vault(File(dir, "vault.kdbx"), argon2)
        v.create(pw())
        v.upsert(Entry("", "Bank", "me", "p", "", "", stdIcon = 37))
        v.lock()
        assertTrue(v.unlock(pw()))
        assertEquals(37, v.entries.single().stdIcon)
    }
}

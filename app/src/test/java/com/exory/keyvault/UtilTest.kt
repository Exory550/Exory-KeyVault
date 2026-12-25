package com.exory.keyvault

import org.junit.jupiter.api.Assertions.*
import org.junit.jupiter.api.Test

class UtilTest {
    /** RFC 6238 appendix B, T = 59 s, SHA-1, 8 digits. */
    @Test fun totpMatchesRfcVector() =
        assertEquals("94287082", Totp.code(TotpCfg("12345678901234567890".toByteArray(), 8, 30, "SHA1"), 59_000))

    @Test fun badPercentEncodingIsRejected() =
        assertNull(Totp.parse("otpauth://totp/x?secret=%zz"))

    private val firefox = "A78B62A5165B4494B2FEAD9E76A280D22D937FEE6251AECE599446B2EA319B04"

    @Test fun domainFromUnknownAppIsNotTrusted() =
        assertEquals("", Match.trustedDomain("com.evil.app", "bank.example", setOf(firefox)))

    @Test fun browserDomainNeedsTheRightCertificate() {
        assertEquals("bank.example", Match.trustedDomain("org.mozilla.firefox", "Bank.example", setOf(firefox)))
        assertEquals("", Match.trustedDomain("org.mozilla.firefox", "bank.example", setOf("00".repeat(32))))
        assertEquals("", Match.trustedDomain("org.mozilla.firefox", "bank.example", emptySet()))
    }

    @Test fun lookalikeDomainsDoNotMatch() {
        assertTrue(Match.webMatch("example.com", "login.example.com"))
        assertFalse(Match.webMatch("example.com", "evilexample.com"))
        assertFalse(Match.webMatch("example.com", "example.com.evil.net"))
    }
}

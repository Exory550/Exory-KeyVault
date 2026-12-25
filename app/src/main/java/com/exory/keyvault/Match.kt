package com.exory.keyvault

import java.net.URI

object Match {
    /**
     * Release signing certificates (SHA-256) of trusted browsers. Source: Google's privileged browser list,
     * as vendored in github.com/bitwarden/android (fido2_privileged_google.json), copied 2026-12-24.
     */
    private val BROWSERS = mapOf(
        "com.android.chrome" to setOf(
            "F0FD6C5B410F25CB25C3B53346C8972FAE30F8EE7411DF910480AD6B2D60DB83"
        ),
        "com.chrome.beta" to setOf(
            "DA633D34B69E63AE2103B49D53CE052FC5F7F3C53AAB94FDC2A208BDFD14249C",
            "3D7A1223019AA39D9EA0E3436AB7C0896BFB4FB679F4DE5FE7C23F326C8F994A"
        ),
        "com.chrome.dev" to setOf(
            "9044EE5FEE4BBC5E21DD44665431C4EB1F1F71A32716A0BC927BCBB39233CABF",
            "3D7A1223019AA39D9EA0E3436AB7C0896BFB4FB679F4DE5FE7C23F326C8F994A"
        ),
        "com.chrome.canary" to setOf(
            "2019DFA1FB23EFBF70C5BCD1443C5BEAB04F3F2FF4366E9AC1E3457639A24CFC"
        ),
        "org.chromium.chrome" to setOf(
            "C6ADB8B83C6D4C17D292AFDE56FD488A51D316FF8F2C11C5410223BFF8A7DBB3"
        ),
        "com.brave.browser" to setOf(
            "9C2DB70513515FDBFBBC585B3EDF3D7123D4DC67C94FFD306361C1D79BBF18AC"
        ),
        "com.brave.browser_beta" to setOf(
            "9C2DB70513515FDBFBBC585B3EDF3D7123D4DC67C94FFD306361C1D79BBF18AC"
        ),
        "com.brave.browser_nightly" to setOf(
            "9C2DB70513515FDBFBBC585B3EDF3D7123D4DC67C94FFD306361C1D79BBF18AC"
        ),
        "org.mozilla.firefox" to setOf(
            "A78B62A5165B4494B2FEAD9E76A280D22D937FEE6251AECE599446B2EA319B04"
        ),
        "org.mozilla.firefox_beta" to setOf(
            "A78B62A5165B4494B2FEAD9E76A280D22D937FEE6251AECE599446B2EA319B04"
        ),
        "org.mozilla.fenix" to setOf(
            "5004779088E7F988D5BC5CC5F8798FEBF4F8CD084A1B2A46EFD4C8EE4AEAF211"
        ),
        "org.mozilla.focus" to setOf(
            "6203A473BE36D64EE37F87FA500EDBC79EAB930610AB9B9FA4CA7D5C1F1B4FFC"
        ),
        "com.microsoft.emmx" to setOf(
            "01E1999710A82C2749B4D50C445DC85D670B6136089D0A766A73827C82A1EAC9"
        ),
        "com.opera.browser" to setOf(
            "5D6AFBF87F652AF04647ADA0DF634CF22370900B164B09D50BD23AA2CB5285B8"
        ),
        "com.opera.mini.native" to setOf(
            "57ACBC525F1B2EBD19196CD6F014397CC910FD18841E0AE850FEBC3E1E593FF2"
        ),
        "com.sec.android.app.sbrowser" to setOf(
            "34DF0E7A9F1CF1892E45C056B4973CD81CCF148A4050D11AEA4AC5A65F900A42"
        ),
        "com.vivaldi.browser" to setOf(
            "E8A78544655BA8C09817F732768F5689B1662EC4B2BC5A0BC0EC138D33CA3D1E"
        ),
        "com.duckduckgo.mobile.android" to setOf(
            "BB7BB31C573C46A1DA7FC5C528A6ACF432108456FEEC50810C7F33694EB3D2D4"
        ),
        "com.yandex.browser" to setOf(
            "ACA405DED8B25CB2E8C6DA69425D2B4307D087C1276FC06AD5942731CCC51DBA"
        )
    )

    fun isBrowser(pkg: String): Boolean = pkg in BROWSERS

    fun trustedDomain(pkg: String, domain: String, certs: Set<String>): String =
        if (BROWSERS[pkg]?.any { it in certs } == true) domain.trim().lowercase() else ""

    fun host(u: String): String? {
        val s = u.trim()
        if (s.isEmpty() || s.startsWith("androidapp://", true)) return null
        val withScheme = if (s.contains("://")) s else "https://$s"
        return try {
            URI(withScheme).host?.lowercase()?.removePrefix("www.")
        } catch (e: Exception) {
            null
        }
    }

    fun pkgOf(u: String): String? {
        val s = u.trim()
        return if (s.startsWith("androidapp://", true)) s.substring(13).trim().lowercase() else null
    }

    fun webMatch(entryHost: String, domain: String): Boolean {
        val d = domain.trim().lowercase().removePrefix("www.")
        return d.isNotEmpty() && entryHost.isNotEmpty() && (d == entryHost || d.endsWith(".$entryHost"))
    }

    fun matches(e: Entry, pkg: String, domain: String): Boolean {
        val urls = listOf(e.url) + e.extra
        if (domain.isNotEmpty()) {
            return urls.any { u -> host(u)?.let { webMatch(it, domain) } == true }
        }
        if (pkg.isNotEmpty()) {
            val p = pkg.lowercase()
            return urls.any { pkgOf(it) == p }
        }
        return false
    }
}

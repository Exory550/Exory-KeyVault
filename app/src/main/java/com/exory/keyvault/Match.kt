package com.exory.keyvault

import java.net.URI

object Match {
    private val BROWSERS = setOf(
        "com.android.chrome", "com.chrome.beta", "com.chrome.dev", "com.chrome.canary", "org.chromium.chrome",
        "com.brave.browser", "com.brave.browser_beta", "com.brave.browser_nightly",
        "org.mozilla.firefox", "org.mozilla.firefox_beta", "org.mozilla.fenix", "org.mozilla.focus",
        "com.microsoft.emmx", "com.opera.browser", "com.opera.mini.native",
        "com.sec.android.app.sbrowser", "com.vivaldi.browser", "com.duckduckgo.mobile.android",
        "com.kiwibrowser.browser", "com.yandex.browser"
    )

    fun trustedDomain(pkg: String, domain: String): String =
        if (pkg in BROWSERS) domain.trim().lowercase() else ""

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

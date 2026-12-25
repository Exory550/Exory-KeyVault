package com.exory.keyvault

import java.io.ByteArrayOutputStream
import java.net.URLDecoder
import java.net.URLEncoder
import javax.crypto.Mac
import javax.crypto.spec.SecretKeySpec

class TotpCfg(val secret: ByteArray, val digits: Int, val period: Int, val algo: String)

object Totp {
    private const val ALPHA = "ABCDEFGHIJKLMNOPQRSTUVWXYZ234567"

    fun base32(s: String): ByteArray? {
        val clean = s.uppercase().filter { it != ' ' && it != '-' && it != '=' }
        if (clean.isEmpty()) return null
        var buffer = 0
        var bits = 0
        val out = ByteArrayOutputStream()
        for (c in clean) {
            val v = ALPHA.indexOf(c)
            if (v < 0) return null
            buffer = (buffer shl 5) or v
            bits += 5
            if (bits >= 8) {
                bits -= 8
                out.write((buffer shr bits) and 0xFF)
                buffer = buffer and ((1 shl bits) - 1)
            }
        }
        val r = out.toByteArray()
        return if (r.isEmpty()) null else r
    }

    fun parse(input: String): TotpCfg? {
        val s = input.trim()
        if (s.isEmpty()) return null
        if (!s.startsWith("otpauth://", true)) {
            val k = base32(s) ?: return null
            return TotpCfg(k, 6, 30, "SHA1")
        }
        if (!s.substring(10).startsWith("totp", true)) return null
        val q = s.substringAfter('?', "")
        val p = HashMap<String, String>()
        for (kv in q.split('&')) {
            val i = kv.indexOf('=')
            if (i <= 0) continue
            val value = try {
                URLDecoder.decode(kv.substring(i + 1), "UTF-8")
            } catch (e: IllegalArgumentException) {
                return null
            }
            p[kv.substring(0, i).lowercase()] = value
        }
        val secret = p["secret"] ?: return null
        val key = base32(secret) ?: return null
        val digits = p["digits"]?.toIntOrNull() ?: 6
        val period = p["period"]?.toIntOrNull() ?: 30
        val algo = (p["algorithm"] ?: "SHA1").uppercase()
        if (digits !in 6..8 || period !in 5..300) return null
        if (algo != "SHA1" && algo != "SHA256" && algo != "SHA512") return null
        return TotpCfg(key, digits, period, algo)
    }

    fun uri(input: String, title: String): String? {
        val t = input.trim()
        if (parse(t) == null) return null
        if (t.startsWith("otpauth://", true)) return t
        val secret = t.uppercase().filter { it in ALPHA }
        val label = URLEncoder.encode(title, "UTF-8").replace("+", "%20")
        return "otpauth://totp/$label?secret=$secret&period=30&digits=6&algorithm=SHA1&issuer=$label"
    }

    fun code(c: TotpCfg, nowMs: Long): String {
        val counter = nowMs / 1000 / c.period
        val msg = ByteArray(8) { i -> (counter shr (56 - 8 * i)).toByte() }
        val alg = "Hmac" + c.algo
        val mac = Mac.getInstance(alg)
        mac.init(SecretKeySpec(c.secret, alg))
        val h = mac.doFinal(msg)
        val o = h[h.size - 1].toInt() and 0xF
        val bin = ((h[o].toInt() and 0x7F) shl 24) or ((h[o + 1].toInt() and 0xFF) shl 16) or
            ((h[o + 2].toInt() and 0xFF) shl 8) or (h[o + 3].toInt() and 0xFF)
        var mod = 1
        repeat(c.digits) { mod *= 10 }
        return (bin % mod).toString().padStart(c.digits, '0')
    }

    fun remaining(c: TotpCfg, nowMs: Long): Int = c.period - ((nowMs / 1000) % c.period).toInt()
}

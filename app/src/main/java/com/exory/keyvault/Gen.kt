package com.exory.keyvault

import java.security.SecureRandom

object Gen {
    private val rnd = SecureRandom()

    fun passphrase(words: List<String>, count: Int, sep: String, cap: Boolean, number: Boolean): String {
        val parts = MutableList(count) {
            val w = words[rnd.nextInt(words.size)]
            if (cap) w.replaceFirstChar { c -> c.uppercase() } else w
        }
        if (number) {
            val i = rnd.nextInt(count)
            parts[i] = parts[i] + rnd.nextInt(10)
        }
        return parts.joinToString(sep)
    }

    fun phraseBits(size: Int, count: Int, number: Boolean): Double {
        var b = count * Math.log(size.toDouble()) / Math.log(2.0)
        if (number) b += Math.log(count * 10.0) / Math.log(2.0)
        return b
    }
}

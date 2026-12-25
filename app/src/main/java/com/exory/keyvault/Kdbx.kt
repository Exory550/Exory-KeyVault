package com.exory.keyvault

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.security.GeneralSecurityException
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.IvParameterSpec
import javax.crypto.spec.SecretKeySpec

fun interface Argon2Fn {
    fun hash(argon2id: Boolean, password: ByteArray, salt: ByteArray, t: Int, mKiB: Int, p: Int): ByteArray
}

class KdbxError(val code: String, val arg: Int = 0) : IllegalStateException(code)

class KdfParams(val id: Boolean, val salt: ByteArray, val t: Int, val mKiB: Int, val p: Int)

class Opened(
    val xml: ByteArray, val binaries: List<ByteArray>, val innerKey: ByteArray,
    val prm: KdfParams, val chachaOuter: Boolean, val transformedKey: ByteArray
)

object Kdbx {
    private val SIG = hex("03D9A29A67FB4BB5")
    private val AES = hex("31C1F2E6BF714350BE5805216AFC5AFF")
    private val CHACHA = hex("D6038A2B8B6F4CB5A524339A31DBB59A")
    private val ARGON2D = hex("EF636DDF8C29444B91F7A9A403E30A0C")
    private val ARGON2ID = hex("9E298B1956DB4773B23DFC3EC6F0A1E6")
    private val rnd = SecureRandom()

    fun looksLikeKdbx(raw: ByteArray): Boolean = raw.size >= 12 && raw.copyOfRange(0, 8).contentEquals(SIG)

    fun hex(s: String) = ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    fun rand(n: Int) = ByteArray(n).also { rnd.nextBytes(it) }
    private fun sha256(vararg b: ByteArray) = MessageDigest.getInstance("SHA-256").also { m -> b.forEach { m.update(it) } }.digest()
    private fun sha512(vararg b: ByteArray) = MessageDigest.getInstance("SHA-512").also { m -> b.forEach { m.update(it) } }.digest()
    private fun hmac(key: ByteArray, vararg b: ByteArray) =
        Mac.getInstance("HmacSHA256").also { it.init(SecretKeySpec(key, "HmacSHA256")); b.forEach { x -> it.update(x) } }.doFinal()
    private fun le(n: Int, v: Long): ByteArray = ByteBuffer.allocate(n).order(ByteOrder.LITTLE_ENDIAN).also {
        when (n) { 2 -> it.putShort(v.toShort()); 4 -> it.putInt(v.toInt()); 8 -> it.putLong(v) }
    }.array()

    fun transform(pw: CharArray, prm: KdfParams, kdf: Argon2Fn): ByteArray {
        val pwBytes = String(pw).toByteArray()
        val composite = sha256(sha256(pwBytes))
        pwBytes.fill(0)
        return kdf.hash(prm.id, composite, prm.salt, prm.t, prm.mKiB, prm.p)
    }

    private fun keys(seed: ByteArray, tk: ByteArray) =
        Pair(sha256(seed, tk), sha512(seed, tk, byteArrayOf(1)))

    private fun blockKey(hmacKey: ByteArray, index: Long) = sha512(le(8, index), hmacKey)

    private fun crypt(enc: Boolean, chacha: Boolean, key: ByteArray, iv: ByteArray, data: ByteArray): ByteArray {
        if (chacha) return ChaCha20(key, iv).process(data)
        val c = Cipher.getInstance("AES/CBC/PKCS5Padding")
        c.init(if (enc) Cipher.ENCRYPT_MODE else Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), IvParameterSpec(iv))
        return c.doFinal(data)
    }

    private fun writeVariant(prm: KdfParams): ByteArray {
        val o = ByteArrayOutputStream()
        o.write(le(2, 0x0100))
        fun item(type: Int, name: String, v: ByteArray) {
            o.write(type); val n = name.toByteArray()
            o.write(le(4, n.size.toLong())); o.write(n); o.write(le(4, v.size.toLong())); o.write(v)
        }
        item(0x42, "\$UUID", if (prm.id) ARGON2ID else ARGON2D)
        item(0x42, "S", prm.salt)
        item(0x04, "P", le(4, prm.p.toLong()))
        item(0x05, "M", le(8, prm.mKiB.toLong() * 1024))
        item(0x05, "I", le(8, prm.t.toLong()))
        item(0x04, "V", le(4, 0x13))
        o.write(0)
        return o.toByteArray()
    }

    private fun readVariant(b: ByteArray): KdfParams {
        val bb = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        bb.short
        val m = HashMap<String, ByteArray>()
        while (true) {
            val type = bb.get().toInt() and 0xFF
            if (type == 0) break
            val name = take(bb, bb.int).toString(Charsets.UTF_8)
            m[name] = take(bb, bb.int)
        }
        val uuid = m["\$UUID"] ?: throw KdbxError("kdf")
        val isId = uuid.contentEquals(ARGON2ID)
        if (!isId && !uuid.contentEquals(ARGON2D)) throw KdbxError("kdf")
        fun u(k: String) = ByteBuffer.wrap(m[k]!!).order(ByteOrder.LITTLE_ENDIAN).let { if (m[k]!!.size == 8) it.long else it.int.toLong() }
        val mem = u("M") / 1024
        if (u("I") !in 1..100 || mem !in 8L..1048576L || u("P") !in 1..64) throw KdbxError("kdfparams")
        return KdfParams(isId, m["S"]!!, u("I").toInt(), mem.toInt(), u("P").toInt())
    }

    private fun take(bb: ByteBuffer, n: Int): ByteArray {
        if (n < 0 || n > bb.remaining()) throw KdbxError("truncated")
        return ByteArray(n).also { bb.get(it) }
    }

    /** Returns null for a wrong password; malformed input always raises KdbxError. */
    fun open(raw: ByteArray, pw: CharArray, kdf: Argon2Fn): Opened? = try {
        parse(raw, pw, kdf)
    } catch (e: KdbxError) {
        throw e
    } catch (e: RuntimeException) {
        throw KdbxError("truncated")
    } catch (e: IOException) {
        throw KdbxError("truncated")
    } catch (e: GeneralSecurityException) {
        throw KdbxError("truncated")
    }

    private fun parse(raw: ByteArray, pw: CharArray, kdf: Argon2Fn): Opened? {
        if (raw.size < 100 || !raw.copyOfRange(0, 8).contentEquals(SIG)) throw KdbxError("notkdbx")
        val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
        bb.position(8); bb.short
        val major = bb.short.toInt()
        if (major != 4) throw KdbxError("version", major)
        var cipher = ByteArray(0); var comp = 0; var seed = ByteArray(0); var iv = ByteArray(0); var kdfDict = ByteArray(0)
        while (true) {
            val id = bb.get().toInt() and 0xFF
            val data = take(bb, bb.int)
            when (id) { 2 -> cipher = data; 3 -> comp = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).int
                4 -> seed = data; 7 -> iv = data; 11 -> kdfDict = data }
            if (id == 0) break
        }
        val hdrLen = bb.position()
        val hdr = raw.copyOfRange(0, hdrLen)
        val hash = ByteArray(32).also { bb.get(it) }
        val hm = ByteArray(32).also { bb.get(it) }
        if (!hash.contentEquals(sha256(hdr))) throw KdbxError("header")
        val chacha = cipher.contentEquals(CHACHA)
        if (!chacha && !cipher.contentEquals(AES)) throw KdbxError("cipher")
        val prm = readVariant(kdfDict)
        val tk = transform(pw, prm, kdf)
        val (ck, hk) = keys(seed, tk)
        val hmKey = sha512(ByteArray(8) { 0xFF.toByte() }, hk)
        if (!hm.contentEquals(hmac(hmKey, hdr))) return null
        val ct = ByteArrayOutputStream()
        var idx = 0L
        while (true) {
            val bh = ByteArray(32).also { bb.get(it) }
            val size = bb.int
            if (size < 0 || size > bb.remaining()) throw KdbxError("truncated")
            val data = ByteArray(size).also { bb.get(it) }
            if (!bh.contentEquals(hmac(blockKey(hk, idx), le(8, idx), le(4, size.toLong()), data))) throw KdbxError("block")
            if (size == 0) break
            ct.write(data); idx++
        }
        var plain = crypt(false, chacha, ck, iv, ct.toByteArray())
        if (comp == 1) plain = GZIPInputStream(ByteArrayInputStream(plain)).readBytes()
        val pb = ByteBuffer.wrap(plain).order(ByteOrder.LITTLE_ENDIAN)
        var innerId = 0; var innerKey = ByteArray(0); val bins = ArrayList<ByteArray>()
        while (true) {
            val id = pb.get().toInt() and 0xFF
            val data = take(pb, pb.int)
            when (id) { 1 -> innerId = ByteBuffer.wrap(data).order(ByteOrder.LITTLE_ENDIAN).int
                2 -> innerKey = data; 3 -> bins.add(data) }
            if (id == 0) break
        }
        if (innerId != 3) throw KdbxError("inner")
        return Opened(plain.copyOfRange(pb.position(), plain.size), bins, innerKey, prm, chacha, tk)
    }

    fun seal(xml: ByteArray, bins: List<ByteArray>, innerKey: ByteArray, prm: KdfParams, tk: ByteArray, chacha: Boolean): ByteArray {
        val seed = rand(32); val iv = rand(if (chacha) 12 else 16)
        val h = ByteArrayOutputStream()
        h.write(SIG); h.write(le(2, 0)); h.write(le(2, 4))
        fun field(id: Int, d: ByteArray) { h.write(id); h.write(le(4, d.size.toLong())); h.write(d) }
        field(2, if (chacha) CHACHA else AES); field(3, le(4, 1)); field(4, seed); field(7, iv)
        field(11, writeVariant(prm)); field(0, byteArrayOf(13, 10, 13, 10))
        val hdr = h.toByteArray()
        val (ck, hk) = keys(seed, tk)
        val inner = ByteArrayOutputStream()
        fun ifield(id: Int, d: ByteArray) { inner.write(id); inner.write(le(4, d.size.toLong())); inner.write(d) }
        ifield(1, le(4, 3)); ifield(2, innerKey); bins.forEach { ifield(3, it) }; ifield(0, ByteArray(0))
        inner.write(xml)
        val gz = ByteArrayOutputStream().also { o -> GZIPOutputStream(o).use { it.write(inner.toByteArray()) } }.toByteArray()
        val ct = crypt(true, chacha, ck, iv, gz)
        val out = ByteArrayOutputStream()
        out.write(hdr); out.write(sha256(hdr))
        out.write(hmac(sha512(ByteArray(8) { 0xFF.toByte() }, hk), hdr))
        var idx = 0L; var off = 0
        while (true) {
            val n = minOf(1 shl 20, ct.size - off)
            val data = ct.copyOfRange(off, off + n)
            out.write(hmac(blockKey(hk, idx), le(8, idx), le(4, n.toLong()), data)); out.write(le(4, n.toLong())); out.write(data)
            if (n == 0) break
            off += n; idx++
        }
        return out.toByteArray()
    }
}

class ChaCha20(key: ByteArray, nonce: ByteArray) {
    private val st = IntArray(16)
    private val buf = ByteArray(64)
    private var pos = 64

    init {
        val k = ByteBuffer.wrap(key).order(ByteOrder.LITTLE_ENDIAN)
        val n = ByteBuffer.wrap(nonce).order(ByteOrder.LITTLE_ENDIAN)
        st[0] = 0x61707865; st[1] = 0x3320646e; st[2] = 0x79622d32; st[3] = 0x6b206574
        for (i in 0 until 8) st[4 + i] = k.getInt(i * 4)
        for (i in 0 until 3) st[13 + i] = n.getInt(i * 4)
    }

    private fun qr(x: IntArray, a: Int, b: Int, c: Int, d: Int) {
        x[a] += x[b]; x[d] = (x[d] xor x[a]).rotateLeft(16)
        x[c] += x[d]; x[b] = (x[b] xor x[c]).rotateLeft(12)
        x[a] += x[b]; x[d] = (x[d] xor x[a]).rotateLeft(8)
        x[c] += x[d]; x[b] = (x[b] xor x[c]).rotateLeft(7)
    }

    private fun block() {
        val x = st.copyOf()
        repeat(10) {
            qr(x, 0, 4, 8, 12); qr(x, 1, 5, 9, 13); qr(x, 2, 6, 10, 14); qr(x, 3, 7, 11, 15)
            qr(x, 0, 5, 10, 15); qr(x, 1, 6, 11, 12); qr(x, 2, 7, 8, 13); qr(x, 3, 4, 9, 14)
        }
        for (i in 0 until 16) {
            val v = x[i] + st[i]
            buf[i * 4] = v.toByte(); buf[i * 4 + 1] = (v ushr 8).toByte()
            buf[i * 4 + 2] = (v ushr 16).toByte(); buf[i * 4 + 3] = (v ushr 24).toByte()
        }
        st[12]++; pos = 0
    }

    fun process(data: ByteArray): ByteArray {
        val out = ByteArray(data.size)
        for (i in data.indices) { if (pos == 64) block(); out[i] = (data[i].toInt() xor buf[pos++].toInt()).toByte() }
        return out
    }
}


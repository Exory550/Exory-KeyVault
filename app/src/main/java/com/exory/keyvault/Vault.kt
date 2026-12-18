package com.exory.keyvault

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.util.Base64
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

data class Entry(
    val id: String, val title: String, val user: String,
    val pass: String, val url: String, val notes: String, val group: String = ""
)

class Vault(private val file: File, private val kdf: Argon2Fn) {
    private val rnd = SecureRandom()
    private var doc: Document? = null
    private var tk: ByteArray? = null
    private var prm: KdfParams? = null
    private var chacha = false
    private var bins: List<ByteArray> = emptyList()

    fun exists() = file.exists()
    fun importBytes(b: ByteArray) {
        if (file.exists()) file.copyTo(File(file.path + ".import-bak"), overwrite = true)
        file.writeBytes(b)
    }
    fun exportBytes(): ByteArray = file.readBytes()
    val isOpen get() = doc != null

    private fun b64(b: ByteArray) = Base64.getEncoder().encodeToString(b)
    private fun parse(xml: ByteArray): Document {
        val f = DocumentBuilderFactory.newInstance()
        try { f.setFeature("http://apache.org/xml/features/disallow-doctype-decl", true) } catch (_: Exception) {}
        return f.newDocumentBuilder().parse(ByteArrayInputStream(xml))
    }
    private fun serialize(d: Document): ByteArray {
        val t = TransformerFactory.newInstance().newTransformer()
        t.setOutputProperty(OutputKeys.ENCODING, "UTF-8")
        t.setOutputProperty(OutputKeys.STANDALONE, "yes")
        val o = ByteArrayOutputStream()
        t.transform(DOMSource(d), StreamResult(o))
        return o.toByteArray()
    }
    private fun innerStream(key64: ByteArray): ChaCha20 {
        val h = MessageDigest.getInstance("SHA-512").digest(key64)
        return ChaCha20(h.copyOfRange(0, 32), h.copyOfRange(32, 44))
    }
    private fun crypt(d: Document, key64: ByteArray, enc: Boolean) {
        val cc = innerStream(key64)
        val nl = d.getElementsByTagName("Value")
        for (i in 0 until nl.length) {
            val e = nl.item(i) as Element
            if (!e.getAttribute("Protected").equals("True", true)) continue
            val txt = e.textContent ?: ""
            if (txt.isEmpty()) continue
            e.textContent = if (enc) b64(cc.process(txt.toByteArray()))
            else String(cc.process(Base64.getDecoder().decode(txt.trim())))
        }
    }
    private fun child(e: Element, name: String): Element? {
        var n = e.firstChild
        while (n != null) { if (n is Element && n.tagName == name) return n; n = n.nextSibling }
        return null
    }
    private fun kdbTime(): String {
        val s = System.currentTimeMillis() / 1000 + 62135596800L
        return b64(ByteArray(8) { (s ushr (8 * it)).toByte() })
    }

    private fun recycleId(): String? =
        doc!!.getElementsByTagName("RecycleBinUUID").item(0)?.textContent

    private fun entryEls(): List<Element> {
        val rb = recycleId()
        val nl = doc!!.getElementsByTagName("Entry")
        return (0 until nl.length).map { nl.item(it) as Element }.filter {
            val g = it.parentNode as? Element
            g != null && g.tagName == "Group" && (rb == null || child(g, "UUID")?.textContent != rb)
        }
    }
    private fun getField(e: Element, key: String): String {
        var n = e.firstChild
        while (n != null) {
            if (n is Element && n.tagName == "String" && child(n, "Key")?.textContent == key)
                return child(n, "Value")?.textContent ?: ""
            n = n.nextSibling
        }
        return ""
    }
    private fun setField(e: Element, key: String, value: String, protect: Boolean = false) {
        var n = e.firstChild
        while (n != null) {
            if (n is Element && n.tagName == "String" && child(n, "Key")?.textContent == key) {
                val v = child(n, "Value") ?: doc!!.createElement("Value").also { n.appendChild(it) }
                v.textContent = value
                if (protect) v.setAttribute("Protected", "True")
                return
            }
            n = n.nextSibling
        }
        val s = doc!!.createElement("String")
        s.appendChild(doc!!.createElement("Key").also { it.textContent = key })
        s.appendChild(doc!!.createElement("Value").also {
            it.textContent = value; if (protect) it.setAttribute("Protected", "True")
        })
        val h = child(e, "History")
        if (h != null) e.insertBefore(s, h) else e.appendChild(s)
    }
    private fun toEntry(e: Element) = Entry(
        child(e, "UUID")?.textContent ?: "", getField(e, "Title"), getField(e, "UserName"),
        getField(e, "Password"), getField(e, "URL"), getField(e, "Notes"),
        (e.parentNode as? Element)?.let { child(it, "Name")?.textContent } ?: ""
    )

    val entries: List<Entry> get() = if (doc == null) emptyList() else entryEls().map { toEntry(it) }

    fun upsert(x: Entry) {
        val d = doc ?: return
        val found = entryEls().firstOrNull { child(it, "UUID")?.textContent == x.id }
        val e: Element
        if (found == null) {
            val now = kdbTime()
            e = d.createElement("Entry")
            e.appendChild(d.createElement("UUID").also { it.textContent = b64(Kdbx.rand(16)) })
            e.appendChild(d.createElement("IconID").also { it.textContent = "0" })
            val t = d.createElement("Times")
            for (k in listOf("CreationTime", "LastModificationTime", "LastAccessTime", "LocationChanged"))
                t.appendChild(d.createElement(k).also { it.textContent = now })
            t.appendChild(d.createElement("Expires").also { it.textContent = "False" })
            t.appendChild(d.createElement("UsageCount").also { it.textContent = "0" })
            e.appendChild(t)
            val root = d.getElementsByTagName("Root").item(0) as Element
            child(root, "Group")!!.appendChild(e)
        } else {
            e = found
            child(e, "Times")?.let { t -> child(t, "LastModificationTime")?.textContent = kdbTime() }
        }
        setField(e, "Title", x.title); setField(e, "UserName", x.user)
        setField(e, "Password", x.pass, protect = true)
        setField(e, "URL", x.url); setField(e, "Notes", x.notes)
        save()
    }

    fun remove(id: String) {
        entryEls().firstOrNull { child(it, "UUID")?.textContent == id }?.let { it.parentNode.removeChild(it) }
        save()
    }

    private fun template(): ByteArray {
        val now = kdbTime()
        fun times() = "<Times><CreationTime>$now</CreationTime><LastModificationTime>$now</LastModificationTime>" +
            "<LastAccessTime>$now</LastAccessTime><ExpiryTime>$now</ExpiryTime><Expires>False</Expires>" +
            "<UsageCount>0</UsageCount><LocationChanged>$now</LocationChanged></Times>"
        return ("<?xml version=\"1.0\" encoding=\"utf-8\" standalone=\"yes\"?><KeePassFile><Meta>" +
            "<Generator>Exory KeyVault</Generator><DatabaseName>Exory KeyVault</DatabaseName>" +
            "<DatabaseNameChanged>$now</DatabaseNameChanged><MemoryProtection><ProtectTitle>False</ProtectTitle>" +
            "<ProtectUserName>False</ProtectUserName><ProtectPassword>True</ProtectPassword>" +
            "<ProtectURL>False</ProtectURL><ProtectNotes>False</ProtectNotes></MemoryProtection></Meta>" +
            "<Root><Group><UUID>${b64(Kdbx.rand(16))}</UUID><Name>Database</Name><IconID>48</IconID>${times()}" +
            "<IsExpanded>True</IsExpanded></Group><DeletedObjects/></Root></KeePassFile>").toByteArray()
    }

    fun create(pw: CharArray) {
        val p = KdfParams(true, Kdbx.rand(32), 3, 65536, 2)
        prm = p; tk = Kdbx.transform(pw, p, kdf); chacha = false; bins = emptyList()
        doc = parse(template())
        save()
    }

    fun unlock(pw: CharArray): Boolean {
        val o = Kdbx.open(file.readBytes(), pw, kdf) ?: return false
        val d = parse(o.xml)
        crypt(d, o.innerKey, enc = false)
        doc = d; prm = o.prm; tk = o.transformedKey; chacha = o.chachaOuter; bins = o.binaries
        return true
    }

    fun lock() { doc = null; tk?.fill(0); tk = null }

    fun save() {
        val d = doc ?: return
        val copy = parse(serialize(d))
        val innerKey = Kdbx.rand(64)
        crypt(copy, innerKey, enc = true)
        val out = Kdbx.seal(serialize(copy), bins, innerKey, prm!!, tk!!, chacha)
        val tmp = File(file.path + ".tmp")
        tmp.writeBytes(out)
        if (file.exists()) file.copyTo(File(file.path + ".bak"), overwrite = true)
        tmp.renameTo(file)
    }

    fun changeMaster(pw: CharArray) {
        val o = prm ?: return
        val p = KdfParams(o.id, Kdbx.rand(32), o.t, o.mKiB, o.p)
        prm = p; tk = Kdbx.transform(pw, p, kdf)
        save()
    }

    fun generate(n: Int = 24, upper: Boolean = true, lower: Boolean = true,
                 digits: Boolean = true, symbols: Boolean = true): String {
        val sets = ArrayList<String>()
        if (upper) sets.add("ABCDEFGHIJKLMNOPQRSTUVWXYZ")
        if (lower) sets.add("abcdefghijklmnopqrstuvwxyz")
        if (digits) sets.add("0123456789")
        if (symbols) sets.add("!@#$%^&*-_=+?")
        if (sets.isEmpty()) sets.add("abcdefghijklmnopqrstuvwxyz")
        val all = sets.joinToString("")
        val c = CharArray(n) { all[rnd.nextInt(all.length)] }
        sets.forEachIndexed { i, s -> if (i < n) c[i] = s[rnd.nextInt(s.length)] }
        for (i in n - 1 downTo 1) { val j = rnd.nextInt(i + 1); val x = c[i]; c[i] = c[j]; c[j] = x }
        return String(c)
    }
}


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
    val id: String, val title: String, val user: String, val pass: String,
    val url: String, val notes: String, val group: String = "",
    val fav: Boolean = false, val modified: Long = 0L, val icon: String = "",
    val otp: String = "", val tags: List<String> = emptyList(),
    val extra: List<String> = emptyList()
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

    private fun el(name: String, text: String? = null): Element =
        doc!!.createElement(name).also { if (text != null) it.textContent = text }

    private fun kdbTime(): String {
        val s = System.currentTimeMillis() / 1000 + 62135596800L
        return b64(ByteArray(8) { (s ushr (8 * it)).toByte() })
    }

    private fun parseTime(s: String?): Long {
        if (s.isNullOrBlank()) return 0L
        return try {
            val b = Base64.getDecoder().decode(s.trim())
            if (b.size != 8) throw IllegalArgumentException()
            var v = 0L
            for (i in 7 downTo 0) v = (v shl 8) or (b[i].toLong() and 0xFF)
            (v - 62135596800L) * 1000
        } catch (_: Exception) {
            try { java.time.Instant.parse(s.trim()).toEpochMilli() } catch (_: Exception) { 0L }
        }
    }

    private fun times(): Element {
        val now = kdbTime()
        val t = el("Times")
        for (k in listOf("CreationTime", "LastModificationTime", "LastAccessTime", "LocationChanged"))
            t.appendChild(el(k, now))
        t.appendChild(el("Expires", "False"))
        t.appendChild(el("UsageCount", "0"))
        return t
    }

    private fun recycleId(): String? =
        doc!!.getElementsByTagName("RecycleBinUUID").item(0)?.textContent

    private fun rootGroupEl(): Element =
        child(doc!!.getElementsByTagName("Root").item(0) as Element, "Group")!!

    private fun groupEls(): List<Element> {
        val rb = recycleId()
        val nl = doc!!.getElementsByTagName("Group")
        return (0 until nl.length).map { nl.item(it) as Element }
            .filter { rb == null || child(it, "UUID")?.textContent != rb }
    }

    private fun groupEl(name: String): Element {
        groupEls().firstOrNull { child(it, "Name")?.textContent == name }?.let { return it }
        val g = el("Group")
        g.appendChild(el("UUID", b64(Kdbx.rand(16))))
        g.appendChild(el("Name", name))
        g.appendChild(el("IconID", "48"))
        g.appendChild(times())
        g.appendChild(el("IsExpanded", "True"))
        rootGroupEl().appendChild(g)
        return g
    }

    val groups: List<String>
        get() = if (doc == null) emptyList()
        else groupEls().mapNotNull { child(it, "Name")?.textContent }.distinct()

    val rootName: String
        get() = if (doc == null) "" else child(rootGroupEl(), "Name")?.textContent ?: ""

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
                val v = child(n, "Value") ?: el("Value").also { n.appendChild(it) }
                v.textContent = value
                if (protect) v.setAttribute("Protected", "True")
                return
            }
            n = n.nextSibling
        }
        val s = el("String")
        s.appendChild(el("Key", key))
        s.appendChild(el("Value", value).also { if (protect) it.setAttribute("Protected", "True") })
        val h = child(e, "History")
        if (h != null) e.insertBefore(s, h) else e.appendChild(s)
    }

    private fun tagList(e: Element): List<String> =
        (child(e, "Tags")?.textContent ?: "").split(';', ',').map { it.trim() }
            .filter { it.isNotEmpty() && !it.equals("favorit", true) }

    private fun isFav(e: Element): Boolean =
        (child(e, "Tags")?.textContent ?: "").split(';', ',').any { it.trim().equals("favorit", true) }

    private fun setTags(e: Element, fav: Boolean, tags: List<String>) {
        val cur = child(e, "Tags")
        val list = tags.map { it.trim() }.filter { it.isNotEmpty() && !it.equals("favorit", true) }
            .distinctBy { it.lowercase() }.toMutableList()
        if (fav) list.add("favorit")
        if (list.isEmpty()) {
            if (cur != null) e.removeChild(cur)
            return
        }
        val t = cur ?: el("Tags").also { n ->
            val ts = child(e, "Times")
            if (ts != null) e.insertBefore(n, ts) else e.appendChild(n)
        }
        t.textContent = list.joinToString(";")
    }

    private fun removeField(e: Element, key: String) {
        var n = e.firstChild
        while (n != null) {
            val next = n.nextSibling
            if (n is Element && n.tagName == "String" && child(n, "Key")?.textContent == key) e.removeChild(n)
            n = next
        }
    }

    private fun otpOf(e: Element): String {
        val o = getField(e, "otp")
        if (o.isNotBlank()) return o
        val seed = getField(e, "TOTP Seed")
        if (seed.isBlank()) return ""
        val st = getField(e, "TOTP Settings").split(';')
        val period = st.getOrNull(0)?.toIntOrNull() ?: 30
        val digits = st.getOrNull(1)?.toIntOrNull() ?: 6
        return "otpauth://totp/x?secret=" + seed.filter { !it.isWhitespace() } + "&period=" + period + "&digits=" + digits
    }

    private fun extraUrls(e: Element): List<String> {
        val out = ArrayList<String>()
        var n = e.firstChild
        while (n != null) {
            if (n is Element && n.tagName == "String") {
                val k = child(n, "Key")?.textContent ?: ""
                val v = child(n, "Value")?.textContent ?: ""
                if (v.isNotBlank() && (k.startsWith("KP2A_URL") || k == "AndroidApp")) {
                    out.add(if (k == "AndroidApp" && !v.contains("://")) "androidapp://" + v.trim() else v.trim())
                }
            }
            n = n.nextSibling
        }
        return out
    }

    fun linkApp(id: String, pkg: String) {
        val e = entryEls().firstOrNull { child(it, "UUID")?.textContent == id } ?: return
        val target = "androidapp://$pkg"
        if (extraUrls(e).any { it.equals(target, true) }) return
        var i = 1
        while (getField(e, "KP2A_URL_$i").isNotEmpty()) i++
        setField(e, "KP2A_URL_$i", target)
        save()
    }

    private fun maxHistory(): Int {
        val t = doc!!.getElementsByTagName("HistoryMaxItems").item(0)?.textContent?.trim()
        return t?.toIntOrNull() ?: 10
    }

    private fun snapshot(e: Element) {
        val copy = e.cloneNode(true) as Element
        child(copy, "History")?.let { copy.removeChild(it) }
        val h = child(e, "History") ?: el("History").also { e.appendChild(it) }
        h.appendChild(copy)
        val max = maxHistory()
        if (max < 0) return
        while (true) {
            var count = 0
            var first: Element? = null
            var n = h.firstChild
            while (n != null) {
                if (n is Element && n.tagName == "Entry") {
                    if (first == null) first = n
                    count++
                }
                n = n.nextSibling
            }
            if (count <= max || first == null) break
            h.removeChild(first)
        }
    }

    private fun toEntry(e: Element) = Entry(
        child(e, "UUID")?.textContent ?: "", getField(e, "Title"), getField(e, "UserName"),
        getField(e, "Password"), getField(e, "URL"), getField(e, "Notes"),
        (e.parentNode as? Element)?.let { child(it, "Name")?.textContent } ?: "",
        isFav(e),
        parseTime(child(e, "Times")?.let { child(it, "LastModificationTime")?.textContent }),
        child(e, "CustomIconUUID")?.textContent ?: "",
        otpOf(e), tagList(e), extraUrls(e)
    )

    val icons: Map<String, ByteArray>
        get() {
            val d = doc ?: return emptyMap()
            val nl = d.getElementsByTagName("Icon")
            val m = HashMap<String, ByteArray>()
            for (i in 0 until nl.length) {
                val e = nl.item(i) as Element
                val u = child(e, "UUID")?.textContent
                val data = child(e, "Data")?.textContent
                if (u != null && data != null) {
                    try { m[u] = Base64.getMimeDecoder().decode(data.trim()) } catch (_: Exception) {}
                }
            }
            return m
        }

    private fun customIconsEl(): Element {
        val meta = doc!!.getElementsByTagName("Meta").item(0) as Element
        return child(meta, "CustomIcons") ?: el("CustomIcons").also { meta.appendChild(it) }
    }

    private fun addIcon(png: ByteArray): String {
        val data = b64(png)
        val ci = customIconsEl()
        var n = ci.firstChild
        while (n != null) {
            if (n is Element && n.tagName == "Icon" && child(n, "Data")?.textContent?.trim() == data)
                return child(n, "UUID")!!.textContent
            n = n.nextSibling
        }
        val id = b64(Kdbx.rand(16))
        val ic = el("Icon")
        ic.appendChild(el("UUID", id))
        ic.appendChild(el("Data", data))
        ci.appendChild(ic)
        return id
    }

    private fun setIconRef(e: Element, id: String) {
        child(e, "CustomIconUUID")?.let { e.removeChild(it) }
        if (id.isBlank()) return
        val n = el("CustomIconUUID", id)
        val base = child(e, "IconID")
        if (base != null) e.insertBefore(n, base.nextSibling) else e.insertBefore(n, e.firstChild)
    }

    private fun dropIconIfUnused(id: String) {
        if (id.isBlank()) return
        val d = doc ?: return
        val refs = d.getElementsByTagName("CustomIconUUID")
        for (i in 0 until refs.length) if (refs.item(i).textContent == id) return
        val ci = d.getElementsByTagName("CustomIcons").item(0) as? Element ?: return
        var n = ci.firstChild
        while (n != null) {
            val next = n.nextSibling
            if (n is Element && n.tagName == "Icon" && child(n, "UUID")?.textContent == id) ci.removeChild(n)
            n = next
        }
    }

    val entries: List<Entry> get() = if (doc == null) emptyList() else entryEls().map { toEntry(it) }

    val allTags: List<String>
        get() = if (doc == null) emptyList()
        else entryEls().flatMap { tagList(it) }.distinctBy { it.lowercase() }.sortedBy { it.lowercase() }

    fun history(id: String): List<Entry> {
        if (doc == null) return emptyList()
        val e = entryEls().firstOrNull { child(it, "UUID")?.textContent == id } ?: return emptyList()
        val h = child(e, "History") ?: return emptyList()
        val out = ArrayList<Entry>()
        var n = h.firstChild
        while (n != null) {
            if (n is Element && n.tagName == "Entry") out.add(toEntry(n))
            n = n.nextSibling
        }
        return out.reversed()
    }

    fun upsert(x: Entry, newIcon: ByteArray? = null) {
        if (doc == null) return
        val found = entryEls().firstOrNull { child(it, "UUID")?.textContent == x.id }
        val e: Element
        if (found == null) {
            e = el("Entry")
            e.appendChild(el("UUID", b64(Kdbx.rand(16))))
            e.appendChild(el("IconID", "0"))
            e.appendChild(times())
        } else {
            e = found
            val changed = getField(e, "Title") != x.title || getField(e, "UserName") != x.user ||
                getField(e, "Password") != x.pass || getField(e, "URL") != x.url ||
                getField(e, "Notes") != x.notes || otpOf(e) != x.otp
            if (changed) snapshot(e)
            child(e, "Times")?.let { t -> child(t, "LastModificationTime")?.textContent = kdbTime() }
        }
        setField(e, "Title", x.title)
        setField(e, "UserName", x.user)
        setField(e, "Password", x.pass, protect = true)
        setField(e, "URL", x.url)
        setField(e, "Notes", x.notes)
        if (x.otp.isBlank()) {
            removeField(e, "otp")
            removeField(e, "TOTP Seed")
            removeField(e, "TOTP Settings")
        } else {
            setField(e, "otp", x.otp, protect = true)
        }
        setTags(e, x.fav, x.tags)
        val oldIcon = child(e, "CustomIconUUID")?.textContent ?: ""
        val iconId = if (newIcon != null) addIcon(newIcon) else x.icon
        setIconRef(e, iconId)
        val target = if (x.group.isBlank()) rootGroupEl() else groupEl(x.group)
        if (e.parentNode != target) target.appendChild(e)
        if (oldIcon != iconId) dropIconIfUnused(oldIcon)
        save()
    }

    fun toggleFav(id: String) {
        val e = entryEls().firstOrNull { child(it, "UUID")?.textContent == id } ?: return
        setTags(e, !isFav(e), tagList(e))
        save()
    }

    fun remove(id: String) {
        val e = entryEls().firstOrNull { child(it, "UUID")?.textContent == id } ?: return
        val icon = child(e, "CustomIconUUID")?.textContent ?: ""
        e.parentNode.removeChild(e)
        dropIconIfUnused(icon)
        save()
    }

    private fun template(): ByteArray {
        val now = kdbTime()
        val times = "<Times><CreationTime>$now</CreationTime><LastModificationTime>$now</LastModificationTime>" +
            "<LastAccessTime>$now</LastAccessTime><ExpiryTime>$now</ExpiryTime><Expires>False</Expires>" +
            "<UsageCount>0</UsageCount><LocationChanged>$now</LocationChanged></Times>"
        return ("<?xml version=\"1.0\" encoding=\"utf-8\" standalone=\"yes\"?><KeePassFile><Meta>" +
            "<Generator>Exory KeyVault</Generator><DatabaseName>Exory KeyVault</DatabaseName>" +
            "<DatabaseNameChanged>$now</DatabaseNameChanged><MemoryProtection><ProtectTitle>False</ProtectTitle>" +
            "<ProtectUserName>False</ProtectUserName><ProtectPassword>True</ProtectPassword>" +
            "<ProtectURL>False</ProtectURL><ProtectNotes>False</ProtectNotes></MemoryProtection></Meta>" +
            "<Root><Group><UUID>${b64(Kdbx.rand(16))}</UUID><Name>Database</Name><IconID>48</IconID>$times" +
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

    fun verify(pw: CharArray): Boolean {
        val p = prm ?: return false
        val k = tk ?: return false
        return MessageDigest.isEqual(Kdbx.transform(pw, p, kdf), k)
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
                 digits: Boolean = true, symbols: Boolean = true, avoidAmbiguous: Boolean = false): String {
        val amb = "Il1O0o|"
        fun clean(x: String) = if (avoidAmbiguous) x.filter { it !in amb } else x
        val sets = ArrayList<String>()
        if (upper) sets.add(clean("ABCDEFGHIJKLMNOPQRSTUVWXYZ"))
        if (lower) sets.add(clean("abcdefghijklmnopqrstuvwxyz"))
        if (digits) sets.add(clean("0123456789"))
        if (symbols) sets.add(clean("!@#$%^&*-_=+?"))
        if (sets.isEmpty()) sets.add("abcdefghijklmnopqrstuvwxyz")
        val all = sets.joinToString("")
        val c = CharArray(n) { all[rnd.nextInt(all.length)] }
        sets.forEachIndexed { i, s -> if (i < n) c[i] = s[rnd.nextInt(s.length)] }
        for (i in n - 1 downTo 1) { val j = rnd.nextInt(i + 1); val x = c[i]; c[i] = c[j]; c[j] = x }
        return String(c)
    }
}

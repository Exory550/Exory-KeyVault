package com.exory.keyvault

import org.w3c.dom.Document
import org.w3c.dom.Element
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.security.MessageDigest
import java.security.SecureRandom
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.Base64
import javax.xml.parsers.DocumentBuilderFactory
import javax.xml.transform.OutputKeys
import javax.xml.transform.TransformerFactory
import javax.xml.transform.dom.DOMSource
import javax.xml.transform.stream.StreamResult

class BackupInfo(val name: String, val time: Long, val size: Long)

class Attachment(val name: String, val ref: Int, val size: Int)

class GroupInfo(
    val id: String, val name: String, val parentId: String, val depth: Int,
    val path: String, val count: Int, val isRoot: Boolean
)

data class Entry(
    val id: String, val title: String, val user: String, val pass: String,
    val url: String, val notes: String, val group: String = "",
    val fav: Boolean = false, val modified: Long = 0L, val icon: String = "",
    val otp: String = "", val tags: List<String> = emptyList(),
    val extra: List<String> = emptyList(), val groupId: String = "",
    val attachments: List<Attachment> = emptyList(), val stdIcon: Int = 0
)

class Vault(private val file: File, private val kdf: Argon2Fn) {
    private val rnd = SecureRandom()
    private var doc: Document? = null
    private var tk: ByteArray? = null
    private var prm: KdfParams? = null
    private var chacha = false
    private var bins: MutableList<ByteArray> = ArrayList()

    /** Bumped on every save so a screen can tell that another screen changed the vault. */
    var revision = 0
        private set

    var backupKeep = 5
    var backupIntervalMs = 6L * 3600_000L

    fun exists() = file.exists()

    private fun backupDir() = File(file.parentFile, "backups")

    fun backups(): List<BackupInfo> =
        backupDir().listFiles { f -> Regex("vault-\\d{8}-\\d{6}\\.kdbx").matches(f.name) }
            ?.sortedByDescending { it.name }?.map { BackupInfo(it.name, it.lastModified(), it.length()) } ?: emptyList()

    private fun copyBackup(): Boolean {
        if (!file.exists()) return false
        val dir = backupDir()
        dir.mkdirs()
        val name = "vault-" + SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date()) + ".kdbx"
        file.copyTo(File(dir, name), overwrite = true)
        val keep = if (backupKeep <= 0) 10 else backupKeep
        backups().drop(keep).forEach { File(dir, it.name).delete() }
        return true
    }

    private fun maybeBackup() {
        if (backupKeep <= 0) return
        val newest = backups().firstOrNull()
        if (newest != null && System.currentTimeMillis() - newest.time < backupIntervalMs) return
        copyBackup()
    }

    fun backupNow(): Boolean = copyBackup()

    fun deleteBackup(name: String) {
        if (Regex("vault-\\d{8}-\\d{6}\\.kdbx").matches(name)) File(backupDir(), name).delete()
    }

    fun restoreBackup(name: String): Boolean {
        if (!Regex("vault-\\d{8}-\\d{6}\\.kdbx").matches(name)) return false
        val b = File(backupDir(), name)
        if (!b.exists()) return false
        if (file.exists()) file.copyTo(File(file.path + ".import-bak"), overwrite = true)
        b.copyTo(file, overwrite = true)
        lock()
        return true
    }
    fun importBytes(b: ByteArray) {
        if (file.exists()) {
            copyBackup()
            file.copyTo(File(file.path + ".import-bak"), overwrite = true)
        }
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

    private fun gid(g: Element): String = child(g, "UUID")?.textContent ?: ""

    private fun gname(g: Element): String = child(g, "Name")?.textContent ?: ""

    private fun subGroups(g: Element): List<Element> {
        val out = ArrayList<Element>()
        var n = g.firstChild
        while (n != null) {
            if (n is Element && n.tagName == "Group") out.add(n)
            n = n.nextSibling
        }
        return out
    }

    private fun allGroupEls(): List<Element> {
        val nl = doc!!.getElementsByTagName("Group")
        return (0 until nl.length).map { nl.item(it) as Element }
    }

    private fun groupById(id: String): Element? =
        if (id.isBlank()) null else allGroupEls().firstOrNull { gid(it) == id }

    private fun excludedIds(): Set<String> {
        val rb = recycleId() ?: return emptySet()
        val bin = groupById(rb) ?: return emptySet()
        val out = HashSet<String>()
        fun walk(g: Element) {
            out.add(gid(g))
            for (c in subGroups(g)) walk(c)
        }
        walk(bin)
        return out
    }

    private fun groupEls(): List<Element> {
        val ex = excludedIds()
        return allGroupEls().filter { gid(it) !in ex }
    }

    private fun createGroup(name: String, parent: Element): Element {
        val g = el("Group")
        g.appendChild(el("UUID", b64(Kdbx.rand(16))))
        g.appendChild(el("Name", name))
        g.appendChild(el("IconID", "48"))
        g.appendChild(times())
        g.appendChild(el("IsExpanded", "True"))
        parent.appendChild(g)
        return g
    }

    private fun groupEl(name: String): Element =
        groupEls().firstOrNull { gname(it) == name } ?: createGroup(name, rootGroupEl())

    private fun pathOf(g: Element): String {
        val root = rootGroupEl()
        val parts = ArrayList<String>()
        var cur: Element? = g
        while (cur != null && cur !== root && cur.tagName == "Group") {
            parts.add(gname(cur))
            cur = cur.parentNode as? Element
        }
        return parts.reversed().joinToString(" / ")
    }

    val groupTree: List<GroupInfo>
        get() {
            if (doc == null) return emptyList()
            val ex = excludedIds()
            val out = ArrayList<GroupInfo>()
            fun walk(g: Element, parentId: String, depth: Int) {
                val id = gid(g)
                if (id in ex) return
                var count = 0
                var n = g.firstChild
                while (n != null) {
                    if (n is Element && n.tagName == "Entry") count++
                    n = n.nextSibling
                }
                out.add(GroupInfo(id, gname(g), parentId, depth, if (depth == 0) "" else pathOf(g), count, depth == 0))
                for (c in subGroups(g)) walk(c, id, depth + 1)
            }
            walk(rootGroupEl(), "", 0)
            return out
        }

    fun addGroup(name: String, parentId: String): String {
        val parent = groupById(parentId) ?: rootGroupEl()
        val g = createGroup(name, parent)
        save()
        return gid(g)
    }

    fun renameGroup(id: String, name: String) {
        val g = groupById(id) ?: return
        child(g, "Name")?.textContent = name
        save()
    }

    fun moveGroup(id: String, newParentId: String): Boolean {
        val g = groupById(id) ?: return false
        val p = groupById(newParentId) ?: return false
        if (g === rootGroupEl() || g === p) return false
        var cur: Element? = p
        while (cur != null) {
            if (cur === g) return false
            cur = cur.parentNode as? Element
        }
        p.appendChild(g)
        save()
        return true
    }

    fun deleteGroup(id: String, keepContents: Boolean) {
        val g = groupById(id) ?: return
        if (g === rootGroupEl()) return
        val parent = g.parentNode as? Element ?: return
        if (keepContents) {
            val kids = ArrayList<org.w3c.dom.Node>()
            var n = g.firstChild
            while (n != null) {
                if (n is Element && (n.tagName == "Entry" || n.tagName == "Group")) kids.add(n)
                n = n.nextSibling
            }
            kids.forEach { parent.appendChild(it) }
            parent.removeChild(g)
            save()
        } else {
            val refs = g.getElementsByTagName("CustomIconUUID")
            val icons = (0 until refs.length).map { refs.item(it).textContent }.distinct()
            parent.removeChild(g)
            icons.forEach { dropIconIfUnused(it) }
            save()
        }
    }

    val groups: List<String>
        get() = if (doc == null) emptyList()
        else groupEls().mapNotNull { child(it, "Name")?.textContent }.distinct()

    val rootName: String
        get() = if (doc == null) "" else child(rootGroupEl(), "Name")?.textContent ?: ""

    private fun entryEls(): List<Element> {
        val ex = excludedIds()
        val nl = doc!!.getElementsByTagName("Entry")
        return (0 until nl.length).map { nl.item(it) as Element }.filter {
            val g = it.parentNode as? Element
            g != null && g.tagName == "Group" && gid(g) !in ex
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

    private fun attachmentsOf(e: Element): List<Attachment> {
        val out = ArrayList<Attachment>()
        var n = e.firstChild
        while (n != null) {
            if (n is Element && n.tagName == "Binary") {
                val key = child(n, "Key")?.textContent ?: ""
                val ref = child(n, "Value")?.getAttribute("Ref")?.toIntOrNull()
                if (ref != null && ref >= 0 && ref < bins.size) out.add(Attachment(key, ref, maxOf(bins[ref].size - 1, 0)))
            }
            n = n.nextSibling
        }
        return out
    }

    fun attachmentData(ref: Int): ByteArray? =
        if (doc == null || ref < 0 || ref >= bins.size) null else bins[ref].copyOfRange(1, bins[ref].size)

    private fun sameData(b: ByteArray, data: ByteArray): Boolean {
        if (b.size != data.size + 1) return false
        var i = 0
        while (i < data.size) {
            if (b[i + 1] != data[i]) return false
            i++
        }
        return true
    }

    private fun addBinary(data: ByteArray): Int {
        for (i in bins.indices) if (sameData(bins[i], data)) return i
        bins.add(byteArrayOf(1) + data)
        return bins.size - 1
    }

    private fun uniqueName(existing: List<String>, name: String): String {
        if (name !in existing) return name
        val dot = name.lastIndexOf('.')
        val base = if (dot > 0) name.substring(0, dot) else name
        val ext = if (dot > 0) name.substring(dot) else ""
        var i = 2
        while ("$base ($i)$ext" in existing) i++
        return "$base ($i)$ext"
    }

    private fun addAttach(e: Element, name: String, data: ByteArray) {
        val finalName = uniqueName(attachmentsOf(e).map { it.name }, name)
        val b = el("Binary")
        b.appendChild(el("Key", finalName))
        val v = el("Value")
        v.setAttribute("Ref", addBinary(data).toString())
        b.appendChild(v)
        val before = child(e, "AutoType") ?: child(e, "History")
        if (before != null) e.insertBefore(b, before) else e.appendChild(b)
    }

    private fun removeAttach(e: Element, name: String) {
        var n = e.firstChild
        while (n != null) {
            val next = n.nextSibling
            if (n is Element && n.tagName == "Binary" && child(n, "Key")?.textContent == name) e.removeChild(n)
            n = next
        }
    }

    private fun gcBinaries() {
        val d = doc ?: return
        val nl = d.getElementsByTagName("Binary")
        val used = HashSet<Int>()
        val refs = ArrayList<Element>()
        for (i in 0 until nl.length) {
            val b = nl.item(i) as Element
            val v = child(b, "Value") ?: continue
            val r = v.getAttribute("Ref").toIntOrNull() ?: continue
            used.add(r)
            refs.add(v)
        }
        if (bins.indices.all { it in used }) return
        val keep = bins.indices.filter { it in used }
        val map = HashMap<Int, Int>()
        keep.forEachIndexed { newI, oldI -> map[oldI] = newI }
        for (v in refs) {
            val m = map[v.getAttribute("Ref").toInt()]
            if (m != null) v.setAttribute("Ref", m.toString())
        }
        bins = keep.map { bins[it] }.toMutableList()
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
        (e.parentNode as? Element)?.takeIf { it.tagName == "Group" }?.let { pathOf(it) } ?: "",
        isFav(e),
        parseTime(child(e, "Times")?.let { child(it, "LastModificationTime")?.textContent }),
        child(e, "CustomIconUUID")?.textContent ?: "",
        otpOf(e), tagList(e), extraUrls(e),
        (e.parentNode as? Element)?.takeIf { it.tagName == "Group" }?.let { gid(it) } ?: "",
        attachmentsOf(e),
        child(e, "IconID")?.textContent?.toIntOrNull() ?: 0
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

    fun upsert(
        x: Entry, newIcon: ByteArray? = null,
        addFiles: List<Pair<String, ByteArray>> = emptyList(), removeFiles: Set<String> = emptySet()
    ): String {
        if (doc == null) return ""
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
        (child(e, "IconID") ?: el("IconID").also { e.appendChild(it) }).textContent = x.stdIcon.toString()
        val target = groupById(x.groupId) ?: if (x.group.isBlank()) rootGroupEl() else groupEl(x.group)
        if (e.parentNode != target) target.appendChild(e)
        if (oldIcon != iconId) dropIconIfUnused(oldIcon)
        removeFiles.forEach { removeAttach(e, it) }
        addFiles.forEach { addAttach(e, it.first, it.second) }
        save()
        return child(e, "UUID")?.textContent ?: ""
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
        prm = p; tk = Kdbx.transform(pw, p, kdf); chacha = false; bins = ArrayList()
        doc = parse(template())
        save()
    }

    fun unlock(pw: CharArray): Boolean {
        val o = Kdbx.open(file.readBytes(), pw, kdf) ?: return false
        val d = parse(o.xml)
        crypt(d, o.innerKey, enc = false)
        doc = d; prm = o.prm; tk = o.transformedKey; chacha = o.chachaOuter; bins = ArrayList(o.binaries)
        return true
    }

    fun verify(pw: CharArray): Boolean {
        val p = prm ?: return false
        val k = tk ?: return false
        return MessageDigest.isEqual(Kdbx.transform(pw, p, kdf), k)
    }

    fun lock() {
        doc = null
        tk?.fill(0)
        tk = null
        bins = ArrayList()
    }

    fun save() {
        revision++
        val d = doc ?: return
        gcBinaries()
        val copy = parse(serialize(d))
        val innerKey = Kdbx.rand(64)
        crypt(copy, innerKey, enc = true)
        val out = Kdbx.seal(serialize(copy), bins, innerKey, prm!!, tk!!, chacha)
        val tmp = File(file.path + ".tmp")
        tmp.writeBytes(out)
        if (file.exists()) {
            maybeBackup()
            file.copyTo(File(file.path + ".bak"), overwrite = true)
        }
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

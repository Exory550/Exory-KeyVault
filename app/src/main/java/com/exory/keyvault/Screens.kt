package com.exory.keyvault

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Slider
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

fun strengthBits(p: String): Double {
    if (p.isEmpty()) return 0.0
    var pool = 0
    if (p.any { it.isLowerCase() }) pool += 26
    if (p.any { it.isUpperCase() }) pool += 26
    if (p.any { it.isDigit() }) pool += 10
    if (p.any { !it.isLetterOrDigit() }) pool += 32
    if (pool == 0) pool = 10
    return p.length * (Math.log(pool.toDouble()) / Math.log(2.0))
}

@Composable
fun StrengthBar(p: String) {
    val bits = strengthBits(p)
    val frac = (bits / 100.0).coerceIn(0.0, 1.0).toFloat()
    val label: String
    val color: Color
    when {
        p.isEmpty() -> { label = "Kosong"; color = Color(0xFF9E9E9E) }
        bits < 40 -> { label = "Lemah"; color = Color(0xFFD32F2F) }
        bits < 60 -> { label = "Sedang"; color = Color(0xFFF57C00) }
        bits < 80 -> { label = "Kuat"; color = Color(0xFF388E3C) }
        else -> { label = "Sangat kuat"; color = Color(0xFF1B5E20) }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color(0x33808080))) {
            Box(Modifier.fillMaxWidth(frac).height(6.dp).clip(CircleShape).background(color))
        }
        Text("Kekuatan: $label (perkiraan)", style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun CheckRow(label: String, v: Boolean, on: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { on(!v) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = v, onCheckedChange = null)
        Spacer(Modifier.width(8.dp))
        Text(label)
    }
}

@Composable
fun Chip(label: String, on: Boolean, click: () -> Unit) {
    val bg = if (on) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
    Text(label,
        modifier = Modifier.clip(RoundedCornerShape(50)).background(bg).clickable(onClick = click)
            .padding(horizontal = 14.dp, vertical = 8.dp),
        style = MaterialTheme.typography.labelLarge)
}

@Composable
fun LockScreen(vault: Vault, st: Settings, onOk: () -> Unit) {
    val ctx = LocalContext.current
    var err by remember { mutableStateOf("") }
    var isNew by remember { mutableStateOf(!vault.exists()) }
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val kb = KeyboardOptions(keyboardType = KeyboardType.Password)
    val bioReady = !isNew && st.bio.isNotEmpty() && Bio.available(ctx)
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                if (bytes.size > 50_000_000) throw IllegalStateException()
                vault.importBytes(bytes)
                isNew = false
                err = ""
            } catch (e: Exception) {
                err = "Gagal mengimpor file."
            }
        }
    }

    fun bioUnlock() {
        err = ""
        try {
            val cipher = Bio.decryptCipher(st.bio)
            Bio.prompt(ctx as FragmentActivity, "Buka vault", cipher, { c ->
                scope.launch {
                    busy = true
                    val res = withContext(Dispatchers.Default) {
                        try {
                            val pwb = Bio.unpack(c, st.bio)
                            val ok = vault.unlock(String(pwb).toCharArray())
                            pwb.fill(0)
                            if (ok) null else "Master password berubah. Masuk manual lalu aktifkan ulang biometrik."
                        } catch (e: Exception) {
                            e.message ?: "Gagal membuka."
                        }
                    }
                    busy = false
                    if (res == null) onOk() else err = res
                }
            }, { m -> err = m })
        } catch (e: Exception) {
            st.changeBio("")
            Bio.remove()
            err = "Biometrik tidak berlaku lagi. Masuk dengan master password."
        }
    }

    LaunchedEffect(Unit) {
        if (bioReady) {
            delay(300)
            bioUnlock()
        }
    }

    Column(
        Modifier.fillMaxSize().systemBarsPadding().verticalScroll(rememberScrollState()).padding(24.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Text("🔐", style = MaterialTheme.typography.displayMedium)
        Text("Exory KeyVault", style = MaterialTheme.typography.headlineMedium)
        Text(if (isNew) "Buat vault baru" else "Masukkan master password", style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(pw, { pw = it }, label = { Text("Master password") },
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb,
            singleLine = true, modifier = Modifier.fillMaxWidth())
        if (isNew) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(pw2, { pw2 = it }, label = { Text("Ulangi (min 12 karakter)") },
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb,
                singleLine = true, modifier = Modifier.fillMaxWidth())
            StrengthBar(pw)
        }
        if (err.isNotEmpty()) Text(err, color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(16.dp))
        Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
            if (isNew && (pw.length < 12 || pw != pw2)) {
                err = "Tidak cocok atau kurang dari 12 karakter."
                return@Button
            }
            scope.launch {
                busy = true
                err = ""
                val res = withContext(Dispatchers.Default) {
                    try {
                        if (isNew) { vault.create(pw.toCharArray()); null }
                        else if (vault.unlock(pw.toCharArray())) null
                        else "Master password salah."
                    } catch (e: Exception) {
                        e.message ?: "Gagal membuka file."
                    }
                }
                busy = false
                if (res == null) onOk() else err = res
            }
        }) { Text(if (busy) "Memproses..." else if (isNew) "Buat vault" else "Buka") }
        if (bioReady) {
            OutlinedButton(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = { bioUnlock() }) {
                Text("🖐 Buka dengan biometrik")
            }
        }
        TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Impor file .kdbx (KDBX 4)") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(vault: Vault, st: Settings, onSettings: () -> Unit, onLock: () -> Unit) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var group by remember { mutableStateOf("") }
    var onlyFav by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Entry?>(null) }
    var editing by remember { mutableStateOf<Entry?>(null) }
    var adding by remember { mutableStateOf(false) }
    var showGen by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) ctx.contentResolver.openOutputStream(uri)?.use { it.write(vault.exportBytes()) }
    }
    val groups = remember(tick) { vault.groups }
    val items = remember(tick, query, group, onlyFav, st.sort) {
        val cmp: Comparator<Entry> =
            if (st.sort == 1) compareByDescending<Entry> { it.modified } else compareBy<Entry> { it.title.lowercase() }
        vault.entries.filter {
            (group.isEmpty() || it.group == group) && (!onlyFav || it.fav) &&
                (query.isEmpty() || it.title.contains(query, true) || it.user.contains(query, true) ||
                    it.url.contains(query, true))
        }.sortedWith(compareByDescending<Entry> { it.fav }.then(cmp))
    }
    Scaffold(
        topBar = {
            TopAppBar(title = { Text("Exory KeyVault") }, actions = {
                Box {
                    TextButton(onClick = { menu = true }) { Text("⋮", style = MaterialTheme.typography.titleLarge) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Generator password") }, onClick = { menu = false; showGen = true })
                        DropdownMenuItem(text = { Text("Pengaturan") }, onClick = { menu = false; onSettings() })
                        DropdownMenuItem(text = { Text("Ekspor .kdbx") }, onClick = { menu = false; saver.launch("keyvault.kdbx") })
                        DropdownMenuItem(text = { Text("Kunci") }, onClick = { menu = false; onLock() })
                    }
                }
            })
        },
        floatingActionButton = { FloatingActionButton(onClick = { adding = true }) { Text("+") } }
    ) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp)) {
            OutlinedTextField(query, { query = it }, label = { Text("Cari judul, user, atau URL") },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                trailingIcon = { if (query.isNotEmpty()) TextButton(onClick = { query = "" }) { Text("✕") } })
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Chip("Semua", group.isEmpty() && !onlyFav) { group = ""; onlyFav = false } }
                item { Chip("★ Favorit", onlyFav) { onlyFav = !onlyFav; group = "" } }
                items(groups) { g -> Chip(g, group == g) { group = if (group == g) "" else g; onlyFav = false } }
            }
            Text("${items.size} entri", style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(vertical = 8.dp))
            if (items.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("🗝", style = MaterialTheme.typography.displayMedium)
                    Text(if (query.isEmpty() && group.isEmpty() && !onlyFav) "Belum ada entri. Tekan + untuk menambah."
                         else "Tidak ada hasil.")
                }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 88.dp)) {
                items(items, key = { it.id }) { e ->
                    Card(Modifier.fillMaxWidth().clickable { selected = e }) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Box(Modifier.size(40.dp).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
                                contentAlignment = Alignment.Center) {
                                Text(e.title.take(1).uppercase(), style = MaterialTheme.typography.titleMedium)
                            }
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.title, style = MaterialTheme.typography.titleMedium)
                                Text(e.user, style = MaterialTheme.typography.bodySmall)
                                if (e.group.isNotBlank()) Text("📁 ${e.group}", style = MaterialTheme.typography.labelSmall)
                            }
                            TextButton(onClick = { vault.toggleFav(e.id); tick++ }) {
                                Text(if (e.fav) "★" else "☆", style = MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                }
            }
        }
    }
    selected?.let { e ->
        DetailDialog(e, st.clipSec, onClose = { selected = null },
            onEdit = { editing = e; selected = null },
            onDelete = { vault.remove(e.id); selected = null; tick++ })
    }
    if (adding || editing != null) {
        EditDialog(vault, editing, group, onDismiss = { adding = false; editing = null },
            onSave = { vault.upsert(it); adding = false; editing = null; tick++ })
    }
    if (showGen) GeneratorDialog(vault, st.clipSec) { showGen = false }
}

@Composable
fun DetailDialog(e: Entry, clipSec: Int, onClose: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    var show by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onClose, title = { Text((if (e.fav) "★ " else "") + e.title) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text("User: ${e.user}")
                Text("Pass: " + if (show) e.pass else "••••••••••")
                StrengthBar(e.pass)
                if (e.url.isNotBlank()) Text("URL: ${e.url}")
                if (e.notes.isNotBlank()) Text("Catatan: ${e.notes}")
                if (e.group.isNotBlank()) Text("Grup: ${e.group}")
                if (e.modified > 0) {
                    Text("Diubah: " + SimpleDateFormat("d MMM yyyy HH:mm", Locale.getDefault()).format(Date(e.modified)),
                        style = MaterialTheme.typography.bodySmall)
                }
                Row {
                    TextButton(onClick = { show = !show }) { Text(if (show) "Sembunyi" else "Tampil") }
                    TextButton(onClick = { copySecret(ctx, e.user, clipSec) }) { Text("Salin user") }
                    TextButton(onClick = { copySecret(ctx, e.pass, clipSec) }) { Text("Salin pass") }
                }
                if (e.url.startsWith("http")) {
                    TextButton(onClick = {
                        try {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(e.url)))
                        } catch (_: Exception) {}
                    }) { Text("Buka URL") }
                }
            }
        },
        confirmButton = { TextButton(onClick = onEdit) { Text("Edit") } },
        dismissButton = {
            Row {
                TextButton(onClick = { if (confirm) onDelete() else confirm = true }) {
                    Text(if (confirm) "Yakin hapus?" else "Hapus")
                }
                TextButton(onClick = onClose) { Text("Tutup") }
            }
        })
}

@Composable
fun EditDialog(vault: Vault, initial: Entry?, defaultGroup: String, onDismiss: () -> Unit, onSave: (Entry) -> Unit) {
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var user by remember { mutableStateOf(initial?.user ?: "") }
    var pass by remember { mutableStateOf(initial?.pass ?: "") }
    var url by remember { mutableStateOf(initial?.url ?: "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    var group by remember { mutableStateOf(initial?.group ?: defaultGroup) }
    var fav by remember { mutableStateOf(initial?.fav ?: false) }
    var newGroup by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var showPw by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Entri baru" else "Edit entri") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(title, { title = it }, label = { Text("Judul") }, singleLine = true)
                OutlinedTextField(user, { user = it }, label = { Text("Username/email") }, singleLine = true)
                OutlinedTextField(pass, { pass = it }, label = { Text("Password") }, singleLine = true,
                    visualTransformation = if (showPw) VisualTransformation.None else PasswordVisualTransformation(),
                    trailingIcon = { TextButton(onClick = { showPw = !showPw }) { Text(if (showPw) "🙈" else "👁") } })
                StrengthBar(pass)
                TextButton(onClick = { pass = vault.generate() }) { Text("Generate password") }
                OutlinedTextField(url, { url = it }, label = { Text("URL") }, singleLine = true)
                OutlinedTextField(notes, { notes = it }, label = { Text("Catatan") })
                Spacer(Modifier.height(8.dp))
                Box {
                    OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
                        Text("Grup: " + group.ifBlank { vault.rootName })
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        vault.groups.forEach { g ->
                            DropdownMenuItem(text = { Text(g) }, onClick = { group = g; menu = false })
                        }
                    }
                }
                OutlinedTextField(newGroup, { newGroup = it }, label = { Text("Atau buat grup baru") }, singleLine = true)
                CheckRow("Tandai favorit", fav) { fav = it }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                onSave(Entry(initial?.id ?: UUID.randomUUID().toString(),
                    title.trim(), user.trim(), pass, url.trim(), notes.trim(),
                    if (newGroup.isNotBlank()) newGroup.trim() else group, fav))
            }) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } })
}

@Composable
fun GeneratorDialog(vault: Vault, clipSec: Int, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var len by remember { mutableIntStateOf(20) }
    var up by remember { mutableStateOf(true) }
    var lo by remember { mutableStateOf(true) }
    var di by remember { mutableStateOf(true) }
    var sy by remember { mutableStateOf(true) }
    var out by remember { mutableStateOf("") }
    LaunchedEffect(len, up, lo, di, sy) { out = vault.generate(len, up, lo, di, sy) }
    AlertDialog(onDismissRequest = onClose, title = { Text("Generator password") },
        text = {
            Column {
                Text(out, style = MaterialTheme.typography.titleMedium)
                StrengthBar(out)
                Spacer(Modifier.height(8.dp))
                Text("Panjang: $len")
                Slider(value = len.toFloat(), onValueChange = { len = it.toInt() }, valueRange = 8f..64f)
                CheckRow("Huruf besar (A-Z)", up) { up = it }
                CheckRow("Huruf kecil (a-z)", lo) { lo = it }
                CheckRow("Angka (0-9)", di) { di = it }
                CheckRow("Simbol (!@#...)", sy) { sy = it }
            }
        },
        confirmButton = { TextButton(onClick = { copySecret(ctx, out, clipSec) }) { Text("Salin") } },
        dismissButton = {
            Row {
                TextButton(onClick = { out = vault.generate(len, up, lo, di, sy) }) { Text("Acak ulang") }
                TextButton(onClick = onClose) { Text("Tutup") }
            }
        })
}

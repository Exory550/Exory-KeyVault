package com.exory.keyvault

import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.UUID

class MainActivity : ComponentActivity() {
    private lateinit var vault: Vault
    private lateinit var settings: Settings
    private val unlocked = mutableStateOf(false)
    private var stoppedAt = 0L

    private fun applySecure() {
        if (settings.secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun lockNow() { vault.lock(); unlocked.value = false }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        settings = Settings(getSharedPreferences("kv", Context.MODE_PRIVATE))
        applySecure()
        vault = Vault(File(filesDir, "vault.kdbx"), argon2ktFn())
        setContent {
            val dark = when (settings.theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
            MaterialTheme(colorScheme = if (dark) darkColorScheme() else lightColorScheme()) {
                Surface(Modifier.fillMaxSize()) {
                    App(vault, unlocked, settings, { applySecure() }, { lockNow() })
                }
            }
        }
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = SystemClock.elapsedRealtime()
        if (settings.lockDelay == 0) lockNow()
    }

    override fun onStart() {
        super.onStart()
        if (unlocked.value && SystemClock.elapsedRealtime() - stoppedAt >= settings.lockDelay * 1000L) lockNow()
    }
}

fun copySecret(ctx: Context, text: String, clearSec: Int) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText("keyvault", text)
    if (Build.VERSION.SDK_INT >= 33) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    cm.setPrimaryClip(clip)
    if (clearSec > 0) {
        Handler(Looper.getMainLooper()).postDelayed({
            if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip()
        }, clearSec * 1000L)
    }
}

@Composable
fun App(vault: Vault, unlocked: MutableState<Boolean>, st: Settings,
        onSecureChanged: () -> Unit, onLock: () -> Unit) {
    if (!unlocked.value) {
        LockScreen(vault) { unlocked.value = true }
    } else {
        var screen by remember { mutableStateOf("list") }
        BackHandler(enabled = screen != "list") { screen = "list" }
        if (screen == "settings") {
            SettingsScreen(vault, st, onSecureChanged) { screen = "list" }
        } else {
            ListScreen(vault, st, { screen = "settings" }, onLock)
        }
    }
}

@Composable
fun LockScreen(vault: Vault, onOk: () -> Unit) {
    var err by remember { mutableStateOf("") }
    var isNew by remember { mutableStateOf(!vault.exists()) }
    val ctx = LocalContext.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                if (bytes.size > 50_000_000) throw IllegalStateException()
                vault.importBytes(bytes); isNew = false; err = ""
            } catch (e: Exception) { err = "Gagal mengimpor file." }
        }
    }
    var pw by remember { mutableStateOf("") }
    var pw2 by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val kb = KeyboardOptions(keyboardType = KeyboardType.Password)
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally) {
        Text("🔐", style = MaterialTheme.typography.displayMedium)
        Text("Exory KeyVault", style = MaterialTheme.typography.headlineMedium)
        Text(if (isNew) "Buat vault baru" else "Masukkan master password",
            style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(pw, { pw = it }, label = { Text("Master password") },
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb,
            singleLine = true, modifier = Modifier.fillMaxWidth())
        if (isNew) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(pw2, { pw2 = it }, label = { Text("Ulangi (min 12 karakter)") },
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb,
                singleLine = true, modifier = Modifier.fillMaxWidth())
        }
        if (err.isNotEmpty()) Text(err, color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(16.dp))
        Button(enabled = !busy, modifier = Modifier.fillMaxWidth(), onClick = {
            if (isNew && (pw.length < 12 || pw != pw2)) {
                err = "Tidak cocok atau kurang dari 12 karakter."
                return@Button
            }
            scope.launch {
                busy = true; err = ""
                val res = withContext(Dispatchers.Default) {
                    try {
                        if (isNew) { vault.create(pw.toCharArray()); null }
                        else if (vault.unlock(pw.toCharArray())) null
                        else "Master password salah."
                    } catch (e: Exception) { e.message ?: "Gagal membuka file." }
                }
                busy = false
                if (res == null) onOk() else err = res
            }
        }) { Text(if (busy) "Memproses..." else if (isNew) "Buat vault" else "Buka") }
        TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Impor file .kdbx (KDBX 4)") }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(vault: Vault, st: Settings, onSettings: () -> Unit, onLock: () -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Entry?>(null) }
    var editing by remember { mutableStateOf<Entry?>(null) }
    var adding by remember { mutableStateOf(false) }
    var showGen by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) ctx.contentResolver.openOutputStream(uri)?.use { it.write(vault.exportBytes()) }
    }
    val items = remember(tick, query) {
        vault.entries.filter {
            it.title.contains(query, true) || it.user.contains(query, true) || it.url.contains(query, true)
        }.sortedBy { it.title.lowercase() }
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
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Text("${items.size} entri", style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(vertical = 8.dp))
            if (items.isEmpty()) {
                Text(if (query.isEmpty()) "Belum ada entri. Tekan + untuk menambah." else "Tidak ada hasil.")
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
                            Column {
                                Text(e.title, style = MaterialTheme.typography.titleMedium)
                                Text(e.user, style = MaterialTheme.typography.bodySmall)
                                if (e.group.isNotBlank()) Text("📁 ${e.group}", style = MaterialTheme.typography.labelSmall)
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
        EditDialog(vault, editing, onDismiss = { adding = false; editing = null },
            onSave = { vault.upsert(it); adding = false; editing = null; tick++ })
    }
    if (showGen) GeneratorDialog(vault, st.clipSec) { showGen = false }
}

@Composable
fun DetailDialog(e: Entry, clipSec: Int, onClose: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    var show by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onClose, title = { Text(e.title) },
        text = {
            Column {
                Text("User: ${e.user}")
                Text("Pass: " + if (show) e.pass else "••••••••••")
                if (e.url.isNotBlank()) Text("URL: ${e.url}")
                if (e.notes.isNotBlank()) Text("Catatan: ${e.notes}")
                if (e.group.isNotBlank()) Text("Grup: ${e.group}")
                Row {
                    TextButton(onClick = { show = !show }) { Text(if (show) "Sembunyi" else "Tampil") }
                    TextButton(onClick = { copySecret(ctx, e.user, clipSec) }) { Text("Salin user") }
                    TextButton(onClick = { copySecret(ctx, e.pass, clipSec) }) { Text("Salin pass") }
                }
                Text(if (clipSec > 0) "Clipboard dibersihkan setelah $clipSec detik."
                     else "Clipboard tidak dibersihkan otomatis.",
                    style = MaterialTheme.typography.bodySmall)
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
fun EditDialog(vault: Vault, initial: Entry?, onDismiss: () -> Unit, onSave: (Entry) -> Unit) {
    var title by remember { mutableStateOf(initial?.title ?: "") }
    var user by remember { mutableStateOf(initial?.user ?: "") }
    var pass by remember { mutableStateOf(initial?.pass ?: "") }
    var url by remember { mutableStateOf(initial?.url ?: "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(if (initial == null) "Entri baru" else "Edit entri") },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                OutlinedTextField(title, { title = it }, label = { Text("Judul") }, singleLine = true)
                OutlinedTextField(user, { user = it }, label = { Text("Username/email") }, singleLine = true)
                OutlinedTextField(pass, { pass = it }, label = { Text("Password") }, singleLine = true)
                TextButton(onClick = { pass = vault.generate() }) { Text("Generate password") }
                OutlinedTextField(url, { url = it }, label = { Text("URL") }, singleLine = true)
                OutlinedTextField(notes, { notes = it }, label = { Text("Catatan") })
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank(), onClick = {
                onSave(Entry(initial?.id ?: UUID.randomUUID().toString(),
                    title.trim(), user.trim(), pass, url.trim(), notes.trim()))
            }) { Text("Simpan") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Batal") } })
}

@Composable
fun CheckRow(label: String, v: Boolean, on: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().clickable { on(!v) }, verticalAlignment = Alignment.CenterVertically) {
        Checkbox(checked = v, onCheckedChange = null); Spacer(Modifier.width(8.dp)); Text(label)
    }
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

@Composable
fun Section(t: String) {
    Text(t, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary,
        modifier = Modifier.padding(top = 20.dp, bottom = 4.dp))
}

@Composable
fun Choice(title: String, options: List<Pair<String, Int>>, value: Int, onSelect: (Int) -> Unit) {
    Text(title, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.padding(top = 8.dp))
    options.forEach { (label, v) ->
        Row(Modifier.fillMaxWidth().clickable { onSelect(v) }, verticalAlignment = Alignment.CenterVertically) {
            RadioButton(selected = value == v, onClick = { onSelect(v) }); Text(label)
        }
    }
}

@Composable
fun ChangeMasterDialog(vault: Vault, onDone: (String?) -> Unit) {
    var a by remember { mutableStateOf("") }
    var b by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    val kb = KeyboardOptions(keyboardType = KeyboardType.Password)
    AlertDialog(onDismissRequest = { if (!busy) onDone(null) }, title = { Text("Ganti master password") },
        text = {
            Column {
                OutlinedTextField(a, { a = it }, label = { Text("Master baru (min 12)") },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb, singleLine = true)
                OutlinedTextField(b, { b = it }, label = { Text("Ulangi") },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb, singleLine = true)
                if (err.isNotEmpty()) Text(err, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                if (a.length < 12 || a != b) {
                    err = "Tidak cocok atau kurang dari 12 karakter."
                } else {
                    scope.launch {
                        busy = true
                        withContext(Dispatchers.Default) { vault.changeMaster(a.toCharArray()) }
                        busy = false
                        onDone("Master password diganti.")
                    }
                }
            }) { Text(if (busy) "Memproses..." else "Ganti") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { onDone(null) }) { Text("Batal") } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vault: Vault, st: Settings, onSecureChanged: () -> Unit, onBack: () -> Unit) {
    var showMaster by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf("") }
    Scaffold(topBar = {
        TopAppBar(title = { Text("Pengaturan") },
            navigationIcon = { TextButton(onClick = onBack) { Text("←", style = MaterialTheme.typography.titleLarge) } })
    }) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp).verticalScroll(rememberScrollState())) {
            Section("Tampilan")
            Choice("Tema", listOf("Ikuti sistem" to 0, "Terang" to 1, "Gelap" to 2), st.theme) { st.setTheme(it) }

            Section("Keamanan")
            Choice("Kunci otomatis saat aplikasi ditinggalkan",
                listOf("Langsung" to 0, "Setelah 1 menit" to 60, "Setelah 5 menit" to 300, "Setelah 15 menit" to 900),
                st.lockDelay) { st.setLockDelay(it) }
            Choice("Hapus clipboard otomatis",
                listOf("15 detik" to 15, "30 detik" to 30, "60 detik" to 60, "Jangan hapus" to 0),
                st.clipSec) { st.setClipSec(it) }
            Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Blokir screenshot dan rekam layar")
                Switch(checked = st.secure, onCheckedChange = { st.setSecure(it); onSecureChanged() })
            }
            OutlinedButton(onClick = { showMaster = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text("Ganti master password")
            }
            if (info.isNotEmpty()) Text(info, color = MaterialTheme.colorScheme.primary)

            Section("Database")
            Text("Jumlah entri: ${vault.entries.size}")
            Text("Format: KDBX 4 (kompatibel KeePassDX/KeePassXC)")
            Text("Enkripsi: AES-256 · KDF: Argon2id 64 MB")
            Text("Lokasi: penyimpanan privat aplikasi (offline)")

            Section("Tentang")
            Text("Exory KeyVault 1.0")
            Text("Tanpa izin internet, tanpa akun, tanpa server.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(32.dp))
        }
    }
    if (showMaster) ChangeMasterDialog(vault) { msg -> showMaster = false; if (msg != null) info = msg }
}


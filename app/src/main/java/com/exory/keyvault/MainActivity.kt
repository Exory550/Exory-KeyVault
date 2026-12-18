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
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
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
    private val unlocked = mutableStateOf(false)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.setFlags(WindowManager.LayoutParams.FLAG_SECURE, WindowManager.LayoutParams.FLAG_SECURE)
        vault = Vault(File(filesDir, "vault.kdbx"), argon2ktFn())
        setContent { MaterialTheme { Surface(Modifier.fillMaxSize()) { App(vault, unlocked) } } }
    }

    override fun onStop() {
        super.onStop()
        vault.lock()
        unlocked.value = false
    }
}

fun copySecret(ctx: Context, text: String) {
    val cm = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
    val clip = ClipData.newPlainText("keyvault", text)
    if (Build.VERSION.SDK_INT >= 33) {
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
        }
    }
    cm.setPrimaryClip(clip)
    Handler(Looper.getMainLooper()).postDelayed({
        if (Build.VERSION.SDK_INT >= 28) cm.clearPrimaryClip()
    }, 30_000)
}

@Composable
fun App(vault: Vault, unlocked: MutableState<Boolean>) {
    if (!unlocked.value) LockScreen(vault) { unlocked.value = true }
    else ListScreen(vault) { vault.lock(); unlocked.value = false }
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
    Column(Modifier.fillMaxSize().padding(24.dp), verticalArrangement = Arrangement.Center) {
        Text(if (isNew) "Buat vault baru" else "Buka vault",
            style = MaterialTheme.typography.headlineSmall)
        Spacer(Modifier.height(16.dp))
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
        Button(enabled = !busy, onClick = {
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
        }) { Text(if (busy) "Memproses..." else if (isNew) "Buat" else "Buka") }
        TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text("Impor file .kdbx (KDBX 4)") }
    }
}

@Composable
fun ListScreen(vault: Vault, onLock: () -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var selected by remember { mutableStateOf<Entry?>(null) }
    var editing by remember { mutableStateOf<Entry?>(null) }
    var adding by remember { mutableStateOf(false) }
    val ctx = LocalContext.current
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) ctx.contentResolver.openOutputStream(uri)?.use { it.write(vault.exportBytes()) }
    }
    val items = remember(tick, query) {
        vault.entries.filter { it.title.contains(query, true) || it.user.contains(query, true) }
            .sortedBy { it.title.lowercase() }
    }
    Scaffold(floatingActionButton = {
        FloatingActionButton(onClick = { adding = true }) { Text("+") }
    }) { pad ->
        Column(Modifier.padding(pad).padding(16.dp)) {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                Text("Exory KeyVault", style = MaterialTheme.typography.titleLarge)
                Row {
                    TextButton(onClick = { saver.launch("keyvault.kdbx") }) { Text("Ekspor") }
                    TextButton(onClick = onLock) { Text("Kunci") }
                }
            }
            OutlinedTextField(query, { query = it }, label = { Text("Cari") },
                singleLine = true, modifier = Modifier.fillMaxWidth())
            Spacer(Modifier.height(8.dp))
            if (items.isEmpty()) Text("Belum ada entri. Tekan + untuk menambah.")
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                items(items, key = { it.id }) { e ->
                    Card(Modifier.fillMaxWidth().clickable { selected = e }) {
                        Column(Modifier.padding(12.dp)) {
                            Text(e.title, style = MaterialTheme.typography.titleMedium)
                            Text(e.user, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
        }
    }
    selected?.let { e ->
        DetailDialog(e, onClose = { selected = null },
            onEdit = { editing = e; selected = null },
            onDelete = { vault.remove(e.id); selected = null; tick++ })
    }
    if (adding || editing != null) {
        EditDialog(vault, editing, onDismiss = { adding = false; editing = null },
            onSave = { vault.upsert(it); adding = false; editing = null; tick++ })
    }
}

@Composable
fun DetailDialog(e: Entry, onClose: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val ctx = androidx.compose.ui.platform.LocalContext.current
    var show by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    AlertDialog(onDismissRequest = onClose, title = { Text(e.title) },
        text = {
            Column {
                Text("User: ${e.user}")
                Text("Pass: " + if (show) e.pass else "••••••••••")
                if (e.url.isNotBlank()) Text("URL: ${e.url}")
                if (e.notes.isNotBlank()) Text("Catatan: ${e.notes}")
                Row {
                    TextButton(onClick = { show = !show }) { Text(if (show) "Sembunyi" else "Tampil") }
                    TextButton(onClick = { copySecret(ctx, e.user) }) { Text("Salin user") }
                    TextButton(onClick = { copySecret(ctx, e.pass) }) { Text("Salin pass") }
                }
                Text("Clipboard dibersihkan setelah 30 detik.", style = MaterialTheme.typography.bodySmall)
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
            Column {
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

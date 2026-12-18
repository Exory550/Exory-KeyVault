package com.exory.keyvault

import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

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
            RadioButton(selected = value == v, onClick = { onSelect(v) })
            Text(label)
        }
    }
}

@Composable
fun SwitchRow(label: String, checked: Boolean, enabled: Boolean = true, onChange: (Boolean) -> Unit) {
    Row(Modifier.fillMaxWidth().padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween) {
        Text(label, Modifier.weight(1f))
        Switch(checked = checked, enabled = enabled, onCheckedChange = onChange)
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
                StrengthBar(a)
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
                        onDone("Master password diganti. Aktifkan ulang biometrik bila perlu.")
                    }
                }
            }) { Text(if (busy) "Memproses..." else "Ganti") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { onDone(null) }) { Text("Batal") } })
}

@Composable
fun BioEnableDialog(vault: Vault, st: Settings, onDone: (String?) -> Unit) {
    val ctx = LocalContext.current
    var pw by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = { if (!busy) onDone(null) }, title = { Text("Aktifkan biometrik") },
        text = {
            Column {
                Text("Master password akan disimpan terenkripsi di Android Keystore dan hanya bisa dibuka dengan biometrik.",
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(pw, { pw = it }, label = { Text("Master password") },
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), singleLine = true)
                if (err.isNotEmpty()) Text(err, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                scope.launch {
                    busy = true
                    err = ""
                    val ok = withContext(Dispatchers.Default) { vault.verify(pw.toCharArray()) }
                    if (!ok) {
                        busy = false
                        err = "Master password salah."
                        return@launch
                    }
                    try {
                        val cipher = Bio.encryptCipher()
                        Bio.prompt(ctx as FragmentActivity, "Aktifkan biometrik", cipher, { c ->
                            st.changeBio(Bio.pack(c, pw.toByteArray()))
                            busy = false
                            onDone("Biometrik diaktifkan.")
                        }, { m ->
                            busy = false
                            err = m
                        })
                    } catch (e: Exception) {
                        busy = false
                        err = "Biometrik tidak tersedia atau belum diatur di perangkat."
                    }
                }
            }) { Text(if (busy) "Menunggu..." else "Aktifkan") }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { onDone(null) }) { Text("Batal") } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vault: Vault, st: Settings, onSecureChanged: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var showMaster by remember { mutableStateOf(false) }
    var showBio by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf("") }
    val bioOk = Bio.available(ctx)
    Scaffold(topBar = {
        TopAppBar(title = { Text("Pengaturan") },
            navigationIcon = { TextButton(onClick = onBack) { Text("←", style = MaterialTheme.typography.titleLarge) } })
    }) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp).verticalScroll(rememberScrollState())) {
            Section("Tampilan")
            Choice("Tema", listOf("Ikuti sistem" to 0, "Terang" to 1, "Gelap" to 2), st.theme) { st.changeTheme(it) }
            if (Build.VERSION.SDK_INT >= 31) {
                SwitchRow("Warna dinamis (Material You)", st.dynamic) { st.changeDynamic(it) }
            }
            Choice("Urutan daftar", listOf("Nama A-Z" to 0, "Terakhir diubah" to 1), st.sort) { st.changeSort(it) }

            Section("Keamanan")
            SwitchRow(
                if (bioOk) "Buka dengan biometrik" else "Biometrik belum diatur di perangkat",
                st.bio.isNotEmpty(), enabled = bioOk
            ) { on ->
                if (on) showBio = true else { st.changeBio(""); Bio.remove() }
            }
            Choice("Kunci otomatis saat aplikasi ditinggalkan",
                listOf("Langsung" to 0, "Setelah 1 menit" to 60, "Setelah 5 menit" to 300, "Setelah 15 menit" to 900),
                st.lockDelay) { st.changeLockDelay(it) }
            Choice("Hapus clipboard otomatis",
                listOf("15 detik" to 15, "30 detik" to 30, "60 detik" to 60, "Jangan hapus" to 0),
                st.clipSec) { st.changeClipSec(it) }
            SwitchRow("Blokir screenshot dan rekam layar", st.secure) { st.changeSecure(it); onSecureChanged() }
            OutlinedButton(onClick = { showMaster = true }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text("Ganti master password")
            }
            if (info.isNotEmpty()) Text(info, color = MaterialTheme.colorScheme.primary)

            Section("Database")
            Text("Jumlah entri: ${vault.entries.size}")
            Text("Jumlah grup: ${vault.groups.size}")
            Text("Format: KDBX 4 (kompatibel KeePassDX/KeePassXC)")
            Text("Enkripsi: AES-256 · KDF: Argon2id 64 MB")
            Text("Lokasi: penyimpanan privat aplikasi (offline)")

            Section("Tentang")
            Text("Exory KeyVault 1.1")
            Text("Tanpa izin internet, tanpa akun, tanpa server.", style = MaterialTheme.typography.bodySmall)
            Spacer(Modifier.height(32.dp))
        }
    }
    if (showMaster) {
        ChangeMasterDialog(vault) { msg ->
            showMaster = false
            if (msg != null) {
                st.changeBio("")
                Bio.remove()
                info = msg
            }
        }
    }
    if (showBio) BioEnableDialog(vault, st) { msg -> showBio = false; if (msg != null) info = msg }
}

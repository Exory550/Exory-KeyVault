package com.exory.keyvault

import android.app.Activity
import android.content.Intent
import android.net.Uri
import android.text.format.Formatter
import android.view.autofill.AutofillManager
import android.os.Build
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    val ctx = LocalContext.current
    val kb = KeyboardOptions(keyboardType = KeyboardType.Password)
    AlertDialog(onDismissRequest = { if (!busy) onDone(null) }, title = { Text(stringResource(R.string.btn_change_master)) },
        text = {
            Column {
                OutlinedTextField(a, { a = it }, label = { Text(stringResource(R.string.cm_new)) },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb, singleLine = true)
                StrengthBar(a)
                OutlinedTextField(b, { b = it }, label = { Text(stringResource(R.string.cm_repeat)) },
                    visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb, singleLine = true)
                if (err.isNotEmpty()) Text(err, color = MaterialTheme.colorScheme.error)
            }
        },
        confirmButton = {
            TextButton(enabled = !busy, onClick = {
                if (a.length < 12 || a != b) {
                    err = ctx.getString(R.string.err_mismatch)
                } else {
                    scope.launch {
                        busy = true
                        withContext(Dispatchers.Default) { vault.changeMaster(a.toCharArray()) }
                        busy = false
                        onDone(ctx.getString(R.string.cm_done))
                    }
                }
            }) { Text(if (busy) stringResource(R.string.btn_processing) else stringResource(R.string.cm_change)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { onDone(null) }) { Text(stringResource(R.string.btn_cancel)) } })
}

@Composable
fun BioEnableDialog(vault: Vault, st: Settings, onDone: (String?) -> Unit) {
    val ctx = LocalContext.current
    var pw by remember { mutableStateOf("") }
    var err by remember { mutableStateOf("") }
    var busy by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    AlertDialog(onDismissRequest = { if (!busy) onDone(null) }, title = { Text(stringResource(R.string.be_title)) },
        text = {
            Column {
                Text(stringResource(R.string.be_desc),
                    style = MaterialTheme.typography.bodySmall)
                OutlinedTextField(pw, { pw = it }, label = { Text(stringResource(R.string.master_password)) },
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
                        err = ctx.getString(R.string.err_wrong_master)
                        return@launch
                    }
                    try {
                        val cipher = Bio.encryptCipher()
                        Bio.prompt(ctx as FragmentActivity, ctx.getString(R.string.be_title), ctx.getString(R.string.btn_cancel), cipher, { c ->
                            st.changeBio(Bio.pack(c, pw.toByteArray()))
                            busy = false
                            onDone(ctx.getString(R.string.be_done))
                        }, { m ->
                            busy = false
                            err = m
                        })
                    } catch (e: Exception) {
                        busy = false
                        err = ctx.getString(R.string.be_unavailable)
                    }
                }
            }) { Text(if (busy) stringResource(R.string.be_waiting) else stringResource(R.string.be_ok)) }
        },
        dismissButton = { TextButton(enabled = !busy, onClick = { onDone(null) }) { Text(stringResource(R.string.btn_cancel)) } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(vault: Vault, st: Settings, onSecureChanged: () -> Unit, onLock: () -> Unit, onBack: () -> Unit) {
    val ctx = LocalContext.current
    var showMaster by remember { mutableStateOf(false) }
    var showBio by remember { mutableStateOf(false) }
    var showBackups by remember { mutableStateOf(false) }
    var info by remember { mutableStateOf("") }
    val bioOk = Bio.available(ctx)
    val afm = remember { ctx.getSystemService(AutofillManager::class.java) }
    var afOn by remember { mutableStateOf(afm?.hasEnabledAutofillServices() == true) }
    val owner = LocalLifecycleOwner.current
    DisposableEffect(owner) {
        val ob = LifecycleEventObserver { _, ev ->
            if (ev == Lifecycle.Event.ON_RESUME) afOn = afm?.hasEnabledAutofillServices() == true
        }
        owner.lifecycle.addObserver(ob)
        onDispose { owner.lifecycle.removeObserver(ob) }
    }
    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.menu_settings)) },
            navigationIcon = { IconButton(onClick = onBack, modifier = Modifier.size(56.dp)) { Glyph(if (LocalLayoutDirection.current == LayoutDirection.Rtl) "→" else "←", stringResource(R.string.cd_back), 28.sp) } })
    }) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp).verticalScroll(rememberScrollState())) {
            Section(stringResource(R.string.sec_appearance))
            Choice(stringResource(R.string.theme_title), listOf(stringResource(R.string.theme_system) to 0, stringResource(R.string.theme_light) to 1, stringResource(R.string.theme_dark) to 2), st.theme) { st.changeTheme(it) }
            if (Build.VERSION.SDK_INT >= 31) {
                SwitchRow(stringResource(R.string.dynamic_color), st.dynamic) { st.changeDynamic(it) }
            }
            Choice(stringResource(R.string.lang_title),
                LANG_CODES.mapIndexed { i, c -> (if (c.isEmpty()) stringResource(R.string.theme_system) else LANG_NAMES[i]) to i },
                LANG_CODES.indexOf(st.lang).coerceAtLeast(0)) { i ->
                st.changeLang(LANG_CODES[i])
                (ctx as Activity).recreate()
            }
            Choice(stringResource(R.string.sort_title), listOf(stringResource(R.string.sort_az) to 0, stringResource(R.string.sort_recent) to 1), st.sort) { st.changeSort(it) }

            Section(stringResource(R.string.sec_security))
            SwitchRow(
                if (bioOk) stringResource(R.string.bio_switch) else stringResource(R.string.bio_unavailable),
                st.bio.isNotEmpty(), enabled = bioOk
            ) { on ->
                if (on) showBio = true else { st.changeBio(""); Bio.remove() }
            }
            Choice(stringResource(R.string.lock_title),
                listOf(stringResource(R.string.lock_now) to 0, stringResource(R.string.lock_1m) to 60, stringResource(R.string.lock_5m) to 300, stringResource(R.string.lock_15m) to 900),
                st.lockDelay) { st.changeLockDelay(it) }
            Choice(stringResource(R.string.clip_title),
                listOf(stringResource(R.string.clip_15) to 15, stringResource(R.string.clip_30) to 30, stringResource(R.string.clip_60) to 60, stringResource(R.string.clip_never) to 0),
                st.clipSec) { st.changeClipSec(it) }
            SwitchRow(stringResource(R.string.lock_screen_off), st.screenOff) { st.changeScreenOff(it) }
            SwitchRow(stringResource(R.string.secure_switch), st.secure) { st.changeSecure(it); onSecureChanged() }
            OutlinedButton(onClick = { showMaster = true }, modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) {
                Text(stringResource(R.string.btn_change_master))
            }
            if (info.isNotEmpty()) Text(info, color = MaterialTheme.colorScheme.primary)

            Section(stringResource(R.string.sec_backup))
            Text(stringResource(R.string.bk_hint), style = MaterialTheme.typography.bodySmall)
            Choice(stringResource(R.string.bk_keep),
                listOf(stringResource(R.string.bk_off) to 0, stringResource(R.string.bk_copies, 3) to 3,
                    stringResource(R.string.bk_copies, 5) to 5, stringResource(R.string.bk_copies, 10) to 10),
                st.backupKeep) { st.changeBackupKeep(it); vault.backupKeep = it }
            OutlinedButton(onClick = {
                info = ctx.getString(if (vault.backupNow()) R.string.bk_done else R.string.err_open)
            }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(stringResource(R.string.bk_now)) }
            OutlinedButton(onClick = { showBackups = true }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(stringResource(R.string.bk_view))
            }
            OutlinedButton(onClick = { shareBackup(ctx, null) }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) {
                Text(stringResource(R.string.bk_share))
            }
            Text(stringResource(R.string.bk_share_note), style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(top = 4.dp))

            Section(stringResource(R.string.af_title))
            Text(stringResource(R.string.af_hint), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(if (afOn) R.string.af_on else R.string.af_off), color = MaterialTheme.colorScheme.primary,
                modifier = Modifier.padding(top = 4.dp))
            OutlinedButton(onClick = {
                try {
                    ctx.startActivity(Intent(android.provider.Settings.ACTION_REQUEST_SET_AUTOFILL_SERVICE)
                        .setData(Uri.parse("package:" + ctx.packageName)))
                } catch (_: Exception) {}
            }, modifier = Modifier.fillMaxWidth().padding(top = 8.dp)) { Text(stringResource(R.string.af_enable)) }

            Section(stringResource(R.string.sec_database))
            Text(stringResource(R.string.entries_count, vault.entries.size))
            Text(stringResource(R.string.db_groups, vault.groupTree.size))
            Text(stringResource(R.string.db_format))
            Text(stringResource(R.string.db_crypto))
            Text(stringResource(R.string.db_location))

            Section(stringResource(R.string.sec_about))
            Text("Exory KeyVault " + appVersion(ctx))
            Text(stringResource(R.string.about_offline), style = MaterialTheme.typography.bodySmall)
            Text(stringResource(R.string.about_wordlist), style = MaterialTheme.typography.bodySmall)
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
    if (showBackups) {
        BackupsDialog(vault,
            onRestore = { name ->
                showBackups = false
                if (vault.restoreBackup(name)) {
                    st.changeBio("")
                    Bio.remove()
                    st.clearFails()
                    onLock()
                }
            },
            onClose = { showBackups = false })
    }
}

@Composable
fun BackupsDialog(vault: Vault, onRestore: (String) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    val list = remember(tick) { vault.backups() }
    var confirm by remember { mutableStateOf<BackupInfo?>(null) }
    AlertDialog(onDismissRequest = onClose, title = { Text(stringResource(R.string.bk_view)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (list.isEmpty()) Text(stringResource(R.string.bk_none))
                list.forEach { b ->
                    Column(Modifier.padding(vertical = 6.dp)) {
                        Text(SimpleDateFormat("d MMM yyyy HH:mm", Locale.getDefault()).format(Date(b.time)))
                        Text(Formatter.formatShortFileSize(ctx, b.size), style = MaterialTheme.typography.bodySmall)
                        Row {
                            TextButton(onClick = { confirm = b }) { Text(stringResource(R.string.bk_restore)) }
                            TextButton(onClick = { shareBackup(ctx, b.name) }) { Text(stringResource(R.string.btn_share)) }
                            TextButton(onClick = { vault.deleteBackup(b.name); tick++ }) { Text(stringResource(R.string.btn_delete)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.btn_close)) } })
    confirm?.let { b ->
        AlertDialog(onDismissRequest = { confirm = null },
            title = { Text(stringResource(R.string.bk_restore_title)) },
            text = { Text(stringResource(R.string.bk_restore_msg)) },
            confirmButton = { TextButton(onClick = { confirm = null; onRestore(b.name) }) { Text(stringResource(R.string.bk_restore)) } },
            dismissButton = { TextButton(onClick = { confirm = null }) { Text(stringResource(R.string.btn_cancel)) } })
    }
}

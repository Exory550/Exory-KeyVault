package com.exory.keyvault

import android.content.Context
import android.content.Intent
import android.text.format.Formatter
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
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
import androidx.compose.material3.Tab
import androidx.compose.material3.TabRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.Checkbox
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.IconButton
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
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.fragment.app.FragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.UUID

@Composable
fun StrengthBar(p: String, bitsOverride: Double? = null) {
    val bits = bitsOverride ?: strengthBits(p)
    val frac = (bits / 100.0).coerceIn(0.0, 1.0).toFloat()
    val label: String
    val color: Color
    when {
        p.isEmpty() -> { label = stringResource(R.string.str_empty); color = Color(0xFF9E9E9E) }
        bits < 40 -> { label = stringResource(R.string.str_weak); color = Color(0xFFD32F2F) }
        bits < 60 -> { label = stringResource(R.string.str_medium); color = Color(0xFFF57C00) }
        bits < 80 -> { label = stringResource(R.string.str_strong); color = Color(0xFF388E3C) }
        else -> { label = stringResource(R.string.str_very_strong); color = Color(0xFF1B5E20) }
    }
    Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(Color(0x33808080))) {
            Box(Modifier.fillMaxWidth(frac).height(6.dp).clip(CircleShape).background(color))
        }
        Text(stringResource(R.string.strength_label, label), style = MaterialTheme.typography.labelSmall)
    }
}

@Composable
fun Glyph(g: String, desc: String, size: TextUnit) {
    Text(g, fontSize = size, modifier = Modifier.clearAndSetSemantics { contentDescription = desc })
}

@Composable
fun EntryAvatar(title: String, bmp: ImageBitmap?, size: Dp = 40.dp, stdIcon: Int = 0) {
    if (bmp != null) {
        Image(bitmap = bmp, contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(size).clip(CircleShape))
    } else {
        Box(Modifier.size(size).background(MaterialTheme.colorScheme.primaryContainer, CircleShape),
            contentAlignment = Alignment.Center) {
            val emoji = StdIcons.emoji(stdIcon)
            if (emoji != null) Text(emoji, fontSize = (size.value * 0.5f).sp, modifier = Modifier.clearAndSetSemantics {})
            else Text(title.take(1).uppercase(), style = MaterialTheme.typography.titleMedium)
        }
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
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(st.lockedUntil) {
        while (System.currentTimeMillis() < st.lockedUntil) {
            now = System.currentTimeMillis()
            delay(500)
        }
        now = System.currentTimeMillis()
    }
    val remaining = ((st.lockedUntil - now + 999) / 1000).toInt().coerceAtLeast(0)
    val blocked = !isNew && remaining > 0
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            try {
                val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                if (bytes.size > 50_000_000) throw IllegalStateException()
                vault.importBytes(bytes)
                isNew = false
                err = ""
            } catch (e: Exception) {
                err = ctx.getString(R.string.err_import)
            }
        }
    }

    fun bioUnlock() {
        err = ""
        try {
            val cipher = Bio.decryptCipher(st.bio)
            Bio.prompt(ctx as FragmentActivity, ctx.getString(R.string.lock_prompt), ctx.getString(R.string.btn_cancel), cipher, { c ->
                scope.launch {
                    busy = true
                    val res = withContext(Dispatchers.Default) {
                        try {
                            val pwb = Bio.unpack(c, st.bio)
                            val ok = vault.unlock(String(pwb).toCharArray())
                            pwb.fill(0)
                            if (ok) null else ctx.getString(R.string.err_bio_changed)
                        } catch (e: Exception) {
                            errText(ctx, e)
                        }
                    }
                    busy = false
                    if (res == null) { st.clearFails(); onOk() } else err = res
                }
            }, { m -> err = m })
        } catch (e: Exception) {
            st.changeBio("")
            Bio.remove()
            err = ctx.getString(R.string.err_bio_invalid)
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
        Image(painterResource(R.drawable.ic_launcher_art), contentDescription = null, contentScale = ContentScale.Crop,
            modifier = Modifier.size(112.dp).clip(RoundedCornerShape(26.dp)))
        Text("Exory KeyVault", style = MaterialTheme.typography.headlineMedium)
        Text(if (isNew) stringResource(R.string.lock_create_vault) else stringResource(R.string.lock_enter_master), style = MaterialTheme.typography.bodyMedium)
        Spacer(Modifier.height(24.dp))
        OutlinedTextField(pw, { pw = it }, label = { Text(stringResource(R.string.master_password)) },
            visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb,
            singleLine = true, modifier = Modifier.fillMaxWidth())
        if (isNew) {
            Spacer(Modifier.height(8.dp))
            OutlinedTextField(pw2, { pw2 = it }, label = { Text(stringResource(R.string.repeat_min12)) },
                visualTransformation = PasswordVisualTransformation(), keyboardOptions = kb,
                singleLine = true, modifier = Modifier.fillMaxWidth())
            StrengthBar(pw)
        }
        if (err.isNotEmpty()) Text(err, color = MaterialTheme.colorScheme.error)
        Spacer(Modifier.height(16.dp))
        if (blocked) Text(stringResource(R.string.err_wait, remaining), color = MaterialTheme.colorScheme.error)
        Button(enabled = !busy && !blocked, modifier = Modifier.fillMaxWidth(), onClick = {
            if (isNew && (pw.length < 12 || pw != pw2)) {
                err = ctx.getString(R.string.err_mismatch)
                return@Button
            }
            scope.launch {
                busy = true
                err = ""
                val res = withContext(Dispatchers.Default) {
                    try {
                        if (isNew) { vault.create(pw.toCharArray()); null }
                        else if (vault.unlock(pw.toCharArray())) null
                        else "__wrong__"
                    } catch (e: Exception) {
                        errText(ctx, e)
                    }
                }
                busy = false
                if (res == "__wrong__") {
                    st.recordFail()
                    err = ctx.getString(R.string.err_wrong_master)
                } else if (res == null) {
                    st.clearFails()
                    onOk()
                } else {
                    err = res
                }
            }
        }) { Text(if (busy) stringResource(R.string.btn_processing) else if (isNew) stringResource(R.string.btn_create_vault) else stringResource(R.string.btn_open)) }
        if (bioReady) {
            OutlinedButton(enabled = !busy && !blocked, modifier = Modifier.fillMaxWidth(), onClick = { bioUnlock() }) {
                Text(stringResource(R.string.btn_bio_unlock))
            }
        }
        TextButton(onClick = { picker.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.btn_import)) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ListScreen(vault: Vault, st: Settings, onSettings: () -> Unit, onHealth: () -> Unit, onGroups: () -> Unit, onLock: () -> Unit) {
    val ctx = LocalContext.current
    var tick by remember { mutableIntStateOf(0) }
    var query by remember { mutableStateOf("") }
    var q by remember { mutableStateOf("") }
    LaunchedEffect(query) {
        delay(250)
        q = query
    }
    var filter by remember { mutableStateOf(Filter()) }
    val group = filter.group
    val onlyFav = filter.onlyFav
    val tag = filter.tag
    var historyFor by remember { mutableStateOf<Entry?>(null) }
    var selected by remember { mutableStateOf<Entry?>(null) }
    var editing by remember { mutableStateOf<Entry?>(null) }
    var adding by remember { mutableStateOf(false) }
    var showGen by remember { mutableStateOf(false) }
    var menu by remember { mutableStateOf(false) }
    var pendingImport by remember { mutableStateOf<Uri?>(null) }
    val snackbar = remember { SnackbarHostState() }
    val scope = rememberCoroutineScope()
    val importer = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) pendingImport = uri
    }
    val saver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        if (uri != null) ctx.contentResolver.openOutputStream(uri)?.use { it.write(vault.exportBytes()) }
    }
    val tree = remember(tick) { vault.groupTree }
    val subIds = remember(tree, group) { subtreeIds(tree, group) }
    val tags = remember(tick) { vault.allTags }
    val iconMap = remember(tick) { vault.icons }
    val bmpCache = remember(tick) { HashMap<String, ImageBitmap?>() }
    fun iconBmp(id: String): ImageBitmap? =
        if (id.isEmpty()) null else bmpCache.getOrPut(id) { iconMap[id]?.let { IconUtil.decode(it) } }
    val items = remember(tick, q, group, onlyFav, tag, st.sort) {
        val cmp: Comparator<Entry> =
            if (st.sort == 1) compareByDescending<Entry> { it.modified } else compareBy<Entry> { it.title.lowercase() }
        vault.entries.filter {
            (group.isEmpty() || it.groupId in subIds) && (!onlyFav || it.fav) &&
                (tag.isEmpty() || it.tags.any { x -> x.equals(tag, true) }) &&
                (q.isEmpty() || it.title.contains(q, true) || it.user.contains(q, true) ||
                    it.url.contains(q, true) || it.tags.any { x -> x.contains(q, true) })
        }.sortedWith(compareByDescending<Entry> { it.fav }.then(cmp))
    }
    Scaffold(
        snackbarHost = { SnackbarHost(snackbar) },
        topBar = {
            TopAppBar(title = { Text("Exory KeyVault") }, actions = {
                Box {
                    IconButton(onClick = { menu = true }, modifier = Modifier.size(56.dp)) { Glyph("⋮", stringResource(R.string.cd_menu), 32.sp) }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text(stringResource(R.string.menu_generator)) }, onClick = { menu = false; showGen = true })
                        DropdownMenuItem(text = { Text(stringResource(R.string.menu_settings)) }, onClick = { menu = false; onSettings() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.menu_health)) }, onClick = { menu = false; onHealth() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.menu_groups)) }, onClick = { menu = false; onGroups() })
                        DropdownMenuItem(text = { Text(stringResource(R.string.menu_export)) }, onClick = { menu = false; saver.launch("keyvault.kdbx") })
                        DropdownMenuItem(text = { Text(stringResource(R.string.menu_import)) }, onClick = { menu = false; importer.launch(arrayOf("*/*")) })
                        DropdownMenuItem(text = { Text(stringResource(R.string.menu_share)) }, onClick = { menu = false; shareBackup(ctx, null) })
                        DropdownMenuItem(text = { Text(stringResource(R.string.menu_lock)) }, onClick = { menu = false; onLock() })
                    }
                }
            })
        },
        floatingActionButton = {
            FloatingActionButton(onClick = { adding = true }, modifier = Modifier.size(72.dp)) { Glyph("+", stringResource(R.string.cd_add), 36.sp) }
        }
    ) { pad ->
        Column(Modifier.padding(pad).padding(horizontal = 16.dp)) {
            OutlinedTextField(query, { query = it }, label = { Text(stringResource(R.string.search_hint)) },
                singleLine = true, modifier = Modifier.fillMaxWidth(),
                trailingIcon = { if (query.isNotEmpty()) TextButton(onClick = { query = "" }) { Glyph("✕", stringResource(R.string.cd_clear), 14.sp) } })
            Spacer(Modifier.height(8.dp))
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                item { Chip(stringResource(R.string.chip_all), filter.isAll) { filter = Filter() } }
                item { Chip(stringResource(R.string.chip_fav), onlyFav) { filter = filter.toggleFav() } }
                items(tree.filter { !it.isRoot }) { g -> Chip(g.path, group == g.id) { filter = filter.toggleGroup(g.id) } }
                items(tags) { t -> Chip("#" + t, tag == t) { filter = filter.toggleTag(t) } }
            }
            Text(stringResource(R.string.entries_count, items.size), style = MaterialTheme.typography.bodySmall,
                modifier = Modifier.padding(vertical = 8.dp))
            if (items.isEmpty()) {
                Column(Modifier.fillMaxWidth().padding(top = 48.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                    Text("🗝", style = MaterialTheme.typography.displayMedium)
                    Text(if (q.isEmpty() && filter.isAll) stringResource(R.string.empty_none)
                         else stringResource(R.string.empty_results))
                }
            }
            LazyColumn(verticalArrangement = Arrangement.spacedBy(8.dp), contentPadding = PaddingValues(bottom = 88.dp)) {
                items(items, key = { it.id }) { e ->
                    Card(Modifier.fillMaxWidth().clickable { selected = e }) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            EntryAvatar(e.title, iconBmp(e.icon), 44.dp, e.stdIcon)
                            Spacer(Modifier.width(12.dp))
                            Column(Modifier.weight(1f)) {
                                Text(e.title, style = MaterialTheme.typography.titleMedium)
                                Text(e.user, style = MaterialTheme.typography.bodySmall)
                                if (e.group.isNotBlank()) Text("📁 ${e.group}", style = MaterialTheme.typography.labelSmall)
                                if (e.attachments.isNotEmpty()) Text("📎 ${e.attachments.size}", style = MaterialTheme.typography.labelSmall)
                                if (e.tags.isNotEmpty()) {
                                    Text(e.tags.joinToString(" ") { "#" + it }, style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary)
                                }
                            }
                            IconButton(onClick = { vault.toggleFav(e.id); tick++ }, modifier = Modifier.size(48.dp)) {
                                Glyph(if (e.fav) "★" else "☆", stringResource(R.string.cd_fav), 28.sp)
                            }
                        }
                    }
                }
            }
        }
    }
    selected?.let { e ->
        DetailDialog(e, st.clipSec, iconBmp(e.icon), vault.history(e.id).size, { historyFor = e }, { ref -> vault.attachmentData(ref) }, onClose = { selected = null },
            onEdit = { editing = e; selected = null },
            onDelete = {
                val icon = vault.icons[e.icon]
                val files = e.attachments.mapNotNull { a -> vault.attachmentData(a.ref)?.let { d -> a.name to d } }
                vault.remove(e.id)
                selected = null
                tick++
                scope.launch {
                    val r = snackbar.showSnackbar(
                        ctx.getString(R.string.snack_deleted), ctx.getString(R.string.btn_undo),
                        duration = SnackbarDuration.Long)
                    if (r == SnackbarResult.ActionPerformed) {
                        vault.upsert(e.copy(id = "", icon = if (icon != null) e.icon else ""), icon, files, emptySet())
                        tick++
                    }
                }
            })
    }
    if (adding || editing != null) {
        EditDialog(vault, editing, group, st.clipSec, onDismiss = { adding = false; editing = null },
            onSave = { en, ic, ch ->
                val sid = vault.upsert(en, ic, ch.add, ch.remove)
                if (ch.linkPkg.isNotEmpty()) vault.linkApp(sid, ch.linkPkg)
                adding = false
                editing = null
                tick++
            })
    }
    if (showGen) GeneratorDialog(vault, st.clipSec, null) { showGen = false }
    historyFor?.let { h ->
        HistoryDialog(vault.history(h.id), st.clipSec,
            onUse = { old -> vault.upsert(h.copy(pass = old.pass)); historyFor = null; selected = null; tick++ },
            onClose = { historyFor = null })
    }
    pendingImport?.let { uri ->
        AlertDialog(onDismissRequest = { pendingImport = null },
            title = { Text(stringResource(R.string.import_title)) },
            text = { Text(stringResource(R.string.import_msg)) },
            confirmButton = {
                TextButton(onClick = {
                    pendingImport = null
                    try {
                        val bytes = ctx.contentResolver.openInputStream(uri)!!.use { it.readBytes() }
                        if (bytes.size > 50_000_000) throw IllegalStateException()
                        vault.importBytes(bytes)
                        st.changeBio("")
                        Bio.remove()
                        st.clearFails()
                        onLock()
                    } catch (e: Exception) {
                        Toast.makeText(ctx, ctx.getString(R.string.err_import), Toast.LENGTH_LONG).show()
                    }
                }) { Text(stringResource(R.string.btn_replace)) }
            },
            dismissButton = { TextButton(onClick = { pendingImport = null }) { Text(stringResource(R.string.btn_cancel)) } })
    }
}

@Composable
fun DetailDialog(e: Entry, clipSec: Int, bmp: ImageBitmap?, histCount: Int, onHistory: () -> Unit, attachData: (Int) -> ByteArray?, onClose: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit) {
    val ctx = LocalContext.current
    var show by remember { mutableStateOf(false) }
    var confirm by remember { mutableStateOf(false) }
    var pendingBytes by remember { mutableStateOf<ByteArray?>(null) }
    val attSaver = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/octet-stream")) { uri ->
        val data = pendingBytes
        if (uri != null && data != null) ctx.contentResolver.openOutputStream(uri)?.use { it.write(data) }
        pendingBytes = null
    }
    AlertDialog(onDismissRequest = onClose, title = {
            Row(verticalAlignment = Alignment.CenterVertically) {
                EntryAvatar(e.title, bmp, 40.dp, e.stdIcon)
                Spacer(Modifier.width(12.dp))
                Text((if (e.fav) "★ " else "") + e.title)
            }
        },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Text(stringResource(R.string.lbl_user, e.user))
                Text(stringResource(R.string.lbl_pass, if (show) e.pass else "••••••••••"))
                StrengthBar(e.pass)
                if (e.otp.isNotBlank()) TotpRow(e.otp, clipSec)
                if (e.url.isNotBlank()) Text("URL: ${e.url}")
                if (e.notes.isNotBlank()) Text(stringResource(R.string.lbl_notes, e.notes))
                if (e.group.isNotBlank()) Text(stringResource(R.string.lbl_group, e.group))
                if (e.tags.isNotEmpty()) Text(stringResource(R.string.lbl_tags, e.tags.joinToString(", ")))
                if (e.modified > 0) {
                    Text(stringResource(R.string.lbl_modified, SimpleDateFormat("d MMM yyyy HH:mm", Locale.getDefault()).format(Date(e.modified))),
                        style = MaterialTheme.typography.bodySmall)
                }
                Row {
                    TextButton(onClick = { show = !show }) { Text(if (show) stringResource(R.string.btn_hide) else stringResource(R.string.btn_show)) }
                    TextButton(onClick = { copySecret(ctx, e.user, clipSec) }) { Text(stringResource(R.string.btn_copy_user)) }
                    TextButton(onClick = { copySecret(ctx, e.pass, clipSec) }) { Text(stringResource(R.string.btn_copy_pass)) }
                }
                if (e.attachments.isNotEmpty()) {
                    Text(stringResource(R.string.att_title), style = MaterialTheme.typography.labelLarge,
                        modifier = Modifier.padding(top = 8.dp))
                    e.attachments.forEach { a ->
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(a.name)
                                Text(Formatter.formatShortFileSize(ctx, a.size.toLong()), style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { pendingBytes = attachData(a.ref); attSaver.launch(a.name) }) {
                                Text(stringResource(R.string.att_save))
                            }
                        }
                    }
                    Text(stringResource(R.string.att_warn), style = MaterialTheme.typography.labelSmall)
                }
                if (histCount > 0) TextButton(onClick = onHistory) { Text(stringResource(R.string.btn_history)) }
                if (e.url.startsWith("http")) {
                    TextButton(onClick = {
                        try {
                            ctx.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(e.url)))
                        } catch (_: Exception) {}
                    }) { Text(stringResource(R.string.btn_open_url)) }
                }
            }
        },
        confirmButton = {
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                TextButton(onClick = onEdit) { Text(stringResource(R.string.btn_edit)) }
                TextButton(onClick = onClose) { Text(stringResource(R.string.btn_close)) }
                TextButton(onClick = { confirm = true }) {
                    Text(stringResource(R.string.btn_delete), color = MaterialTheme.colorScheme.error)
                }
            }
        })
    if (confirm) {
        AlertDialog(onDismissRequest = { confirm = false },
            title = { Text(stringResource(R.string.delete_entry_title)) },
            text = { Text(stringResource(R.string.delete_entry_msg, e.title)) },
            confirmButton = {
                TextButton(onClick = { confirm = false; onDelete() }) {
                    Text(stringResource(R.string.btn_delete), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = { TextButton(onClick = { confirm = false }) { Text(stringResource(R.string.btn_cancel)) } })
    }
}

class AttachChanges(val add: List<Pair<String, ByteArray>>, val remove: Set<String>, val linkPkg: String = "")

@Composable
fun AttachRow(name: String, size: String, onRemove: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(name)
            Text(size, style = MaterialTheme.typography.bodySmall)
        }
        IconButton(onClick = onRemove, modifier = Modifier.size(40.dp)) { Glyph("✕", stringResource(R.string.cd_remove), 18.sp) }
    }
}

@Composable
fun EditDialog(vault: Vault, initial: Entry?, defaultGroup: String, clipSec: Int,
               onDismiss: () -> Unit, onSave: (Entry, ByteArray?, AttachChanges) -> Unit,
               prefill: Entry? = null) {
    val ctx = LocalContext.current
    var title by remember { mutableStateOf((initial ?: prefill)?.title ?: "") }
    var user by remember { mutableStateOf(initial?.user ?: "") }
    var pass by remember { mutableStateOf(initial?.pass ?: "") }
    var url by remember { mutableStateOf((initial ?: prefill)?.url ?: "") }
    var notes by remember { mutableStateOf(initial?.notes ?: "") }
    val tree = remember { vault.groupTree }
    val rootId = tree.firstOrNull()?.id ?: ""
    var group by remember { mutableStateOf(initial?.groupId?.takeIf { it.isNotEmpty() } ?: defaultGroup.ifEmpty { rootId }) }
    var fav by remember { mutableStateOf(initial?.fav ?: false) }
    var newGroup by remember { mutableStateOf("") }
    var menu by remember { mutableStateOf(false) }
    var showPw by remember { mutableStateOf(false) }
    var showGen by remember { mutableStateOf(false) }
    var newIcon by remember { mutableStateOf<ByteArray?>(null) }
    var iconCleared by remember { mutableStateOf(false) }
    var iconErr by remember { mutableStateOf(false) }
    var showApps by remember { mutableStateOf(false) }
    var showIcons by remember { mutableStateOf(false) }
    var stdIcon by remember { mutableIntStateOf(initial?.stdIcon ?: 0) }
    var linkPkg by remember { mutableStateOf("") }
    var newFiles by remember { mutableStateOf<List<Pair<String, ByteArray>>>(emptyList()) }
    var removedFiles by remember { mutableStateOf<Set<String>>(emptySet()) }
    var fileErr by remember { mutableStateOf(false) }
    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val r = FileUtil.read(ctx, uri)
            if (r != null) {
                newFiles = newFiles + r
                fileErr = false
            } else {
                fileErr = true
            }
        }
    }
    val existingFiles = (initial?.attachments ?: emptyList()).filter { it.name !in removedFiles }
    var otp by remember { mutableStateOf(initial?.otp ?: "") }
    var tagsText by remember { mutableStateOf(initial?.tags?.joinToString(", ") ?: "") }
    val otpValid = otp.isBlank() || Totp.parse(otp) != null
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) {
            val b = IconUtil.fromUri(ctx, uri)
            if (b != null) {
                newIcon = b
                iconCleared = false
                iconErr = false
            } else {
                iconErr = true
            }
        }
    }
    val preview: ImageBitmap? = remember(newIcon, iconCleared) {
        val nb = newIcon
        if (nb != null) IconUtil.decode(nb)
        else if (iconCleared || initial == null || initial.icon.isEmpty()) null
        else vault.icons[initial.icon]?.let { IconUtil.decode(it) }
    }
    AlertDialog(onDismissRequest = onDismiss,
        title = { Text(stringResource(if (initial == null) R.string.title_new_entry else R.string.title_edit_entry)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    EntryAvatar(title.ifBlank { "?" }, preview, 56.dp, stdIcon)
                    Spacer(Modifier.width(12.dp))
                    Column {
                        TextButton(onClick = { showIcons = true }) {
                            Text(stringResource(R.string.btn_pick_icon))
                        }
                        if (preview != null || StdIcons.emoji(stdIcon) != null) {
                            TextButton(onClick = { newIcon = null; iconCleared = true; stdIcon = 0 }) {
                                Text(stringResource(R.string.btn_remove_icon))
                            }
                        }
                    }
                }
                if (iconErr) Text(stringResource(R.string.err_icon), color = MaterialTheme.colorScheme.error)
                OutlinedTextField(title, { title = it }, label = { Text(stringResource(R.string.f_title)) }, singleLine = true)
                OutlinedTextField(user, { user = it }, label = { Text(stringResource(R.string.f_user)) }, singleLine = true)
                OutlinedTextField(pass, { pass = it }, label = { Text(stringResource(R.string.f_password)) }, singleLine = true,
                    visualTransformation = if (showPw) VisualTransformation.None else PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrect = false),
                    trailingIcon = { TextButton(onClick = { showPw = !showPw }) { Glyph(if (showPw) "🙈" else "👁", stringResource(R.string.cd_show_pw), 16.sp) } })
                StrengthBar(pass)
                TextButton(onClick = { showGen = true }) { Text(stringResource(R.string.btn_generate)) }
                OutlinedTextField(url, { url = it }, label = { Text("URL") }, singleLine = true)
                OutlinedTextField(notes, { notes = it }, label = { Text(stringResource(R.string.f_notes)) })
                OutlinedTextField(otp, { otp = it }, label = { Text(stringResource(R.string.f_totp)) }, singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password, autoCorrect = false),
                    isError = !otpValid)
                if (!otpValid) Text(stringResource(R.string.err_totp), color = MaterialTheme.colorScheme.error)
                OutlinedTextField(tagsText, { tagsText = it }, label = { Text(stringResource(R.string.f_tags)) }, singleLine = true)
                Text(stringResource(R.string.att_title), style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(top = 12.dp))
                existingFiles.forEach { a ->
                    AttachRow(a.name, Formatter.formatShortFileSize(ctx, a.size.toLong())) { removedFiles = removedFiles + a.name }
                }
                newFiles.forEachIndexed { i, f ->
                    AttachRow(f.first, Formatter.formatShortFileSize(ctx, f.second.size.toLong())) {
                        newFiles = newFiles.filterIndexed { j, _ -> j != i }
                    }
                }
                if (fileErr) Text(stringResource(R.string.err_file, FileUtil.MAX_MB), color = MaterialTheme.colorScheme.error)
                TextButton(onClick = { filePicker.launch(arrayOf("*/*")) }) { Text(stringResource(R.string.btn_add_file)) }
                Spacer(Modifier.height(8.dp))
                Box {
                    OutlinedButton(onClick = { menu = true }, modifier = Modifier.fillMaxWidth()) {
                        val cur = tree.firstOrNull { it.id == group }
                        Text(stringResource(R.string.lbl_group, if (cur == null || cur.isRoot) vault.rootName else cur.path))
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        tree.forEach { g ->
                            DropdownMenuItem(
                                text = { Text("\u2003".repeat(g.depth) + (if (g.isRoot) vault.rootName else g.name)) },
                                onClick = { group = g.id; menu = false })
                        }
                    }
                }
                OutlinedTextField(newGroup, { newGroup = it }, label = { Text(stringResource(R.string.f_new_group)) }, singleLine = true)
                CheckRow(stringResource(R.string.chk_fav), fav) { fav = it }
            }
        },
        confirmButton = {
            TextButton(enabled = title.isNotBlank() && pass.isNotEmpty() && otpValid, onClick = {
                val gid = if (newGroup.isNotBlank()) vault.addGroup(newGroup.trim(), group) else group
                onSave(
                    Entry(initial?.id ?: UUID.randomUUID().toString(),
                        title.trim(), user.trim(), pass, url.trim(), notes.trim(),
                        "", fav,
                        icon = if (iconCleared) "" else (initial?.icon ?: ""),
                        otp = if (otp.isBlank()) "" else (Totp.uri(otp, title.trim()) ?: ""),
                        tags = tagsText.split(',', ';').map { it.trim() }.filter { it.isNotEmpty() }, groupId = gid,
                        stdIcon = stdIcon),
                    newIcon, AttachChanges(newFiles, removedFiles, linkPkg))
            }) { Text(stringResource(R.string.btn_save)) }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.btn_cancel)) } })
    if (showGen) GeneratorDialog(vault, clipSec, { pass = it }) { showGen = false }
    if (showIcons) {
        IconPickerDialog(stdIcon,
            onStandard = { id -> stdIcon = id; newIcon = null; iconCleared = true; iconErr = false; showIcons = false },
            onImage = { showIcons = false; picker.launch(arrayOf("image/*")) },
            onApp = { showIcons = false; showApps = true },
            onClose = { showIcons = false })
    }
    if (showApps) {
        AppIconPickerDialog(
            onPick = { data, label, pkg ->
                newIcon = data
                iconCleared = false
                iconErr = false
                linkPkg = pkg
                if (title.isBlank()) title = label
                showApps = false
            },
            onClose = { showApps = false })
    }
}

@Composable
fun GeneratorDialog(vault: Vault, clipSec: Int, onUse: ((String) -> Unit)?, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val words = remember {
        ctx.resources.openRawResource(R.raw.eff_wordlist).bufferedReader().use { it.readLines() }
            .map { it.trim() }.filter { it.isNotEmpty() }
    }
    var phrase by remember { mutableStateOf(false) }
    var len by remember { mutableIntStateOf(20) }
    var up by remember { mutableStateOf(true) }
    var lo by remember { mutableStateOf(true) }
    var di by remember { mutableStateOf(true) }
    var sy by remember { mutableStateOf(true) }
    var amb by remember { mutableStateOf(false) }
    var count by remember { mutableIntStateOf(5) }
    var sep by remember { mutableStateOf("-") }
    var cap by remember { mutableStateOf(false) }
    var num by remember { mutableStateOf(false) }
    var out by remember { mutableStateOf("") }
    fun regen() {
        out = if (phrase) Gen.passphrase(words, count, sep, cap, num) else vault.generate(len, up, lo, di, sy, amb)
    }
    LaunchedEffect(phrase, len, up, lo, di, sy, amb, count, sep, cap, num) { regen() }
    AlertDialog(onDismissRequest = onClose, title = { Text(stringResource(R.string.menu_generator)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    Chip(stringResource(R.string.gen_mode_chars), !phrase) { phrase = false }
                    Chip(stringResource(R.string.gen_mode_phrase), phrase) { phrase = true }
                }
                Spacer(Modifier.height(12.dp))
                Text(out, style = MaterialTheme.typography.titleMedium)
                StrengthBar(out, if (phrase) Gen.phraseBits(words.size, count, num) else null)
                Spacer(Modifier.height(8.dp))
                if (phrase) {
                    Text(stringResource(R.string.gen_words, count))
                    Slider(value = count.toFloat(), onValueChange = { count = it.toInt() },
                        valueRange = 3f..12f, steps = 8)
                    Text(stringResource(R.string.gen_sep))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("-", ".", "_", " ").forEach { sp ->
                            Chip(if (sp == " ") "␣" else sp, sep == sp) { sep = sp }
                        }
                    }
                    Spacer(Modifier.height(8.dp))
                    CheckRow(stringResource(R.string.gen_capitalize), cap) { cap = it }
                    CheckRow(stringResource(R.string.gen_add_number), num) { num = it }
                } else {
                    Text(stringResource(R.string.gen_length, len))
                    Slider(value = len.toFloat(), onValueChange = { len = it.toInt() },
                        valueRange = 8f..64f, steps = 55)
                    CheckRow(stringResource(R.string.gen_upper), up) { up = it }
                    CheckRow(stringResource(R.string.gen_lower), lo) { lo = it }
                    CheckRow(stringResource(R.string.gen_digits), di) { di = it }
                    CheckRow(stringResource(R.string.gen_symbols), sy) { sy = it }
                    CheckRow(stringResource(R.string.gen_no_ambiguous), amb) { amb = it }
                }
                Row {
                    TextButton(onClick = { regen() }) { Text(stringResource(R.string.btn_regen)) }
                    if (onUse != null) {
                        TextButton(onClick = { copySecret(ctx, out, clipSec) }) { Text(stringResource(R.string.btn_copy)) }
                    }
                }
            }
        },
        confirmButton = {
            if (onUse != null) {
                TextButton(onClick = { onUse(out); onClose() }) { Text(stringResource(R.string.btn_use)) }
            } else {
                TextButton(onClick = { copySecret(ctx, out, clipSec) }) { Text(stringResource(R.string.btn_copy)) }
            }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.btn_close)) } })
}

@Composable
fun TotpRow(otp: String, clipSec: Int) {
    val ctx = LocalContext.current
    val cfg = remember(otp) { Totp.parse(otp) }
    var now by remember { mutableStateOf(System.currentTimeMillis()) }
    LaunchedEffect(otp) {
        while (true) {
            now = System.currentTimeMillis()
            delay(1000)
        }
    }
    if (cfg != null) {
        val code = Totp.code(cfg, now)
        val left = Totp.remaining(cfg, now)
        Column(Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(code.chunked((code.length + 1) / 2).joinToString(" "),
                    style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
                Spacer(Modifier.width(12.dp))
                Text(stringResource(R.string.totp_expires, left), style = MaterialTheme.typography.bodySmall)
                TextButton(onClick = { copySecret(ctx, code, clipSec) }) { Text(stringResource(R.string.btn_copy)) }
            }
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(Color(0x33808080))) {
                Box(Modifier.fillMaxWidth(left.toFloat() / cfg.period).height(4.dp).clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary))
            }
        }
    }
}

@Composable
fun HistoryDialog(items: List<Entry>, clipSec: Int, onUse: (Entry) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    var shown by remember { mutableStateOf(-1) }
    AlertDialog(onDismissRequest = onClose, title = { Text(stringResource(R.string.btn_history)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState())) {
                if (items.isEmpty()) Text(stringResource(R.string.hist_empty))
                items.forEachIndexed { i, h ->
                    Column(Modifier.padding(vertical = 6.dp)) {
                        if (h.modified > 0) {
                            Text(SimpleDateFormat("d MMM yyyy HH:mm", Locale.getDefault()).format(Date(h.modified)),
                                style = MaterialTheme.typography.labelMedium)
                        }
                        Text(h.user)
                        Text(if (shown == i) h.pass else "••••••••••")
                        Row {
                            TextButton(onClick = { shown = if (shown == i) -1 else i }) {
                                Text(stringResource(if (shown == i) R.string.btn_hide else R.string.btn_show))
                            }
                            TextButton(onClick = { copySecret(ctx, h.pass, clipSec) }) { Text(stringResource(R.string.btn_copy)) }
                            TextButton(onClick = { onUse(h) }) { Text(stringResource(R.string.btn_restore)) }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.btn_close)) } })
}

@Composable
fun IconPickerDialog(current: Int, onStandard: (Int) -> Unit, onImage: () -> Unit, onApp: () -> Unit, onClose: () -> Unit) {
    var tab by remember { mutableIntStateOf(0) }
    AlertDialog(onDismissRequest = onClose, title = { Text(stringResource(R.string.icon_pick_title)) },
        text = {
            Column {
                TabRow(selectedTabIndex = tab) {
                    Tab(selected = tab == 0, onClick = { tab = 0 }, text = { Text(stringResource(R.string.tab_standard)) })
                    Tab(selected = tab == 1, onClick = { tab = 1 }, text = { Text(stringResource(R.string.tab_custom)) })
                }
                Spacer(Modifier.height(12.dp))
                if (tab == 0) {
                    LazyVerticalGrid(GridCells.Adaptive(52.dp), Modifier.height(280.dp),
                        horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        items(StdIcons.all, key = { it.first }) { (id, emoji) ->
                            val bg = if (id == current) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surfaceVariant
                            Box(Modifier.size(52.dp).clip(RoundedCornerShape(14.dp)).background(bg).clickable { onStandard(id) },
                                contentAlignment = Alignment.Center) {
                                Text(emoji, fontSize = 26.sp)
                            }
                        }
                    }
                } else {
                    Column(Modifier.fillMaxWidth().height(280.dp)) {
                        TextButton(onClick = onImage) { Text(stringResource(R.string.btn_pick_image)) }
                        TextButton(onClick = onApp) { Text(stringResource(R.string.btn_pick_app)) }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.btn_cancel)) } })
}

@Composable
fun AppIconPickerDialog(onPick: (ByteArray, String, String) -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val apps = remember { AppIcons.list(ctx) }
    var q by remember { mutableStateOf("") }
    val shown = remember(q) { apps.filter { q.isBlank() || it.label.contains(q, true) || it.pkg.contains(q, true) } }
    AlertDialog(onDismissRequest = onClose, title = { Text(stringResource(R.string.app_pick_title)) },
        text = {
            Column {
                OutlinedTextField(q, { q = it }, label = { Text(stringResource(R.string.app_search)) },
                    singleLine = true, modifier = Modifier.fillMaxWidth())
                Text(stringResource(R.string.app_link_note), style = MaterialTheme.typography.labelSmall,
                    modifier = Modifier.padding(vertical = 4.dp))
                LazyColumn(Modifier.height(320.dp)) {
                    items(shown, key = { it.pkg }) { a ->
                        val bmp = remember(a.pkg) { AppIcons.png(ctx, a.pkg, 72)?.let { IconUtil.decode(it) } }
                        Row(Modifier.fillMaxWidth().clickable {
                            val data = AppIcons.png(ctx, a.pkg)
                            if (data != null) onPick(data, a.label, a.pkg)
                        }.padding(vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                            EntryAvatar(a.label, bmp, 40.dp)
                            Spacer(Modifier.width(12.dp))
                            Column {
                                Text(a.label)
                                Text(a.pkg, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.btn_cancel)) } })
}

fun errText(ctx: Context, e: Exception): String {
    val k = e as? KdbxError ?: return ctx.getString(R.string.err_open)
    return when (k.code) {
        "notkdbx" -> ctx.getString(R.string.err_notkdbx)
        "version" -> ctx.getString(R.string.err_version, k.arg)
        "header" -> ctx.getString(R.string.err_header)
        "cipher" -> ctx.getString(R.string.err_cipher)
        "kdf" -> ctx.getString(R.string.err_kdf)
        "kdfparams" -> ctx.getString(R.string.err_kdfparams)
        "truncated" -> ctx.getString(R.string.err_truncated)
        "block" -> ctx.getString(R.string.err_block)
        "inner" -> ctx.getString(R.string.err_inner)
        else -> ctx.getString(R.string.err_open)
    }
}

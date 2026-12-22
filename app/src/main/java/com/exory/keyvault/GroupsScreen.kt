package com.exory.keyvault

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

fun subtreeIds(tree: List<GroupInfo>, id: String): Set<String> {
    if (id.isEmpty()) return emptySet()
    val out = HashSet<String>()
    out.add(id)
    var grew = true
    while (grew) {
        grew = false
        for (g in tree) {
            if (g.parentId in out && g.id !in out) {
                out.add(g.id)
                grew = true
            }
        }
    }
    return out
}

@Composable
fun GroupNameDialog(title: String, initial: String, onOk: (String) -> Unit, onClose: () -> Unit) {
    var v by remember { mutableStateOf(initial) }
    AlertDialog(onDismissRequest = onClose, title = { Text(title) },
        text = {
            OutlinedTextField(v, { v = it }, label = { Text(stringResource(R.string.gr_name)) }, singleLine = true)
        },
        confirmButton = {
            TextButton(enabled = v.isNotBlank(), onClick = { onOk(v.trim()) }) { Text(stringResource(R.string.btn_save)) }
        },
        dismissButton = { TextButton(onClick = onClose) { Text(stringResource(R.string.btn_cancel)) } })
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GroupsScreen(vault: Vault, onBack: () -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    val tree = remember(tick) { vault.groupTree }
    var actionFor by remember { mutableStateOf<GroupInfo?>(null) }
    var addUnder by remember { mutableStateOf<GroupInfo?>(null) }
    var renaming by remember { mutableStateOf<GroupInfo?>(null) }
    var moving by remember { mutableStateOf<GroupInfo?>(null) }
    var deleting by remember { mutableStateOf<GroupInfo?>(null) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    fun label(g: GroupInfo) = if (g.isRoot) vault.rootName else g.name
    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.gr_title)) },
            navigationIcon = {
                IconButton(onClick = onBack, modifier = Modifier.size(56.dp)) {
                    Glyph(if (rtl) "→" else "←", stringResource(R.string.cd_back), 28.sp)
                }
            },
            actions = {
                IconButton(onClick = { addUnder = tree.firstOrNull() }, modifier = Modifier.size(56.dp)) {
                    Glyph("+", stringResource(R.string.cd_add), 32.sp)
                }
            })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).padding(horizontal = 16.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
            item(key = "hint") {
                Text(stringResource(R.string.gr_hint), style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 8.dp))
            }
            items(tree, key = { it.id }) { g ->
                Row(Modifier.fillMaxWidth().clickable { actionFor = g }
                    .padding(start = (g.depth * 20).dp, top = 12.dp, bottom = 12.dp),
                    verticalAlignment = Alignment.CenterVertically) {
                    Text("📁 " + label(g), style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                    Text(g.count.toString(), style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary)
                }
            }
        }
    }
    actionFor?.let { g ->
        AlertDialog(onDismissRequest = { actionFor = null }, title = { Text("📁 " + label(g)) },
            text = {
                Column {
                    TextButton(onClick = { addUnder = g; actionFor = null }) { Text(stringResource(R.string.gr_add_sub)) }
                    TextButton(onClick = { renaming = g; actionFor = null }) { Text(stringResource(R.string.gr_rename)) }
                    if (!g.isRoot) {
                        TextButton(onClick = { moving = g; actionFor = null }) { Text(stringResource(R.string.gr_move)) }
                        TextButton(onClick = { deleting = g; actionFor = null }) { Text(stringResource(R.string.btn_delete)) }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { actionFor = null }) { Text(stringResource(R.string.btn_close)) } })
    }
    addUnder?.let { p ->
        GroupNameDialog(stringResource(R.string.gr_add_sub), "", onOk = { vault.addGroup(it, p.id); addUnder = null; tick++ },
            onClose = { addUnder = null })
    }
    renaming?.let { g ->
        GroupNameDialog(stringResource(R.string.gr_rename), g.name, onOk = { vault.renameGroup(g.id, it); renaming = null; tick++ },
            onClose = { renaming = null })
    }
    moving?.let { g ->
        val bad = subtreeIds(tree, g.id)
        val targets = tree.filter { it.id !in bad && it.id != g.parentId }
        AlertDialog(onDismissRequest = { moving = null }, title = { Text(stringResource(R.string.gr_move_title)) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    if (targets.isEmpty()) Text(stringResource(R.string.gr_none))
                    targets.forEach { t ->
                        TextButton(onClick = { vault.moveGroup(g.id, t.id); moving = null; tick++ }) {
                            Text("\u2003".repeat(t.depth) + "📁 " + label(t))
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { moving = null }) { Text(stringResource(R.string.btn_cancel)) } })
    }
    deleting?.let { g ->
        val ids = subtreeIds(tree, g.id)
        val total = tree.filter { it.id in ids }.sumOf { it.count }
        AlertDialog(onDismissRequest = { deleting = null }, title = { Text(stringResource(R.string.gr_delete_title)) },
            text = {
                Column {
                    Text(stringResource(R.string.gr_delete_msg, total))
                    Spacer(Modifier.height(8.dp))
                    TextButton(onClick = { vault.deleteGroup(g.id, true); deleting = null; tick++ }) {
                        Text(stringResource(R.string.gr_keep))
                    }
                    TextButton(onClick = { vault.deleteGroup(g.id, false); deleting = null; tick++ }) {
                        Text(stringResource(R.string.gr_delete_all), color = MaterialTheme.colorScheme.error)
                    }
                }
            },
            confirmButton = { TextButton(onClick = { deleting = null }) { Text(stringResource(R.string.btn_cancel)) } })
    }
}

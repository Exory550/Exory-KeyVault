package com.exory.keyvault

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Card
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun HealthEntryRow(e: Entry, trailing: String?, onClick: () -> Unit) {
    Row(Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text(e.title, style = MaterialTheme.typography.titleMedium)
            if (e.user.isNotBlank()) Text(e.user, style = MaterialTheme.typography.bodySmall)
        }
        if (trailing != null) Text(trailing, style = MaterialTheme.typography.labelMedium,
            color = MaterialTheme.colorScheme.error)
    }
}

@Composable
fun HealthHeader(title: String, count: Int) {
    Text("$title ($count)", style = MaterialTheme.typography.titleMedium,
        color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 12.dp))
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun HealthScreen(vault: Vault, st: Settings, onBack: () -> Unit) {
    var tick by remember { mutableIntStateOf(0) }
    var editing by remember { mutableStateOf<Entry?>(null) }
    val now = remember(tick) { System.currentTimeMillis() }
    val report = remember(tick) { Health.analyze(vault.entries, now) }
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    Scaffold(topBar = {
        TopAppBar(title = { Text(stringResource(R.string.hc_title)) },
            navigationIcon = {
                IconButton(onClick = onBack, modifier = Modifier.size(56.dp)) {
                    Glyph(if (rtl) "→" else "←", stringResource(R.string.cd_back), 28.sp)
                }
            })
    }) { pad ->
        LazyColumn(Modifier.padding(pad).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp), contentPadding = PaddingValues(bottom = 32.dp)) {
            item(key = "score") {
                val color = when {
                    report.score >= 80 -> Color(0xFF388E3C)
                    report.score >= 50 -> Color(0xFFF57C00)
                    else -> Color(0xFFD32F2F)
                }
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.padding(16.dp)) {
                        Text(stringResource(R.string.hc_score, report.score),
                            style = MaterialTheme.typography.headlineMedium, color = color)
                        Box(Modifier.padding(top = 8.dp).fillMaxWidth().height(8.dp).clip(CircleShape)
                            .background(Color(0x33808080))) {
                            Box(Modifier.fillMaxWidth(report.score / 100f).height(8.dp).clip(CircleShape).background(color))
                        }
                        if (report.clean) {
                            Text(stringResource(R.string.hc_ok), modifier = Modifier.padding(top = 8.dp))
                        }
                    }
                }
            }
            item(key = "note") {
                Text(stringResource(R.string.hc_note), style = MaterialTheme.typography.bodySmall,
                    modifier = Modifier.padding(vertical = 4.dp))
            }
            if (report.reused.isNotEmpty()) {
                item(key = "h-reused") { HealthHeader(stringResource(R.string.hc_reused), report.reused.sumOf { it.size }) }
                items(report.reused, key = { "r-" + it[0].id }) { g ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 12.dp, vertical = 4.dp)) {
                            Text(stringResource(R.string.hc_group_n, g.size), style = MaterialTheme.typography.labelMedium,
                                modifier = Modifier.padding(top = 8.dp))
                            g.forEach { e -> HealthEntryRow(e, null) { editing = e } }
                        }
                    }
                }
            }
            if (report.common.isNotEmpty()) {
                item(key = "h-common") { HealthHeader(stringResource(R.string.hc_common), report.common.size) }
                items(report.common, key = { "c-" + it.id }) { e ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 12.dp)) { HealthEntryRow(e, null) { editing = e } }
                    }
                }
            }
            if (report.weak.isNotEmpty()) {
                item(key = "h-weak") { HealthHeader(stringResource(R.string.hc_weak), report.weak.size) }
                items(report.weak, key = { "w-" + it.id }) { e ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 12.dp)) { HealthEntryRow(e, null) { editing = e } }
                    }
                }
            }
            if (report.empty.isNotEmpty()) {
                item(key = "h-empty") { HealthHeader(stringResource(R.string.hc_empty), report.empty.size) }
                items(report.empty, key = { "e-" + it.id }) { e ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 12.dp)) { HealthEntryRow(e, null) { editing = e } }
                    }
                }
            }
            if (report.old.isNotEmpty()) {
                item(key = "h-old") { HealthHeader(stringResource(R.string.hc_old), report.old.size) }
                items(report.old, key = { "o-" + it.id }) { e ->
                    Card(Modifier.fillMaxWidth()) {
                        Column(Modifier.padding(horizontal = 12.dp)) {
                            HealthEntryRow(e, stringResource(R.string.hc_age, ((now - e.modified) / 86_400_000L).toInt())) { editing = e }
                        }
                    }
                }
            }
        }
    }
    editing?.let { e ->
        EditDialog(vault, e, "", st.clipSec, onDismiss = { editing = null },
            onSave = { en, ic, ch ->
                val sid = vault.upsert(en, ic, ch.add, ch.remove)
                if (ch.linkPkg.isNotEmpty()) vault.linkApp(sid, ch.linkPkg)
                editing = null
                tick++
            })
    }
}

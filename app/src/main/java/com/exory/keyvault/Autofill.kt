package com.exory.keyvault

import android.app.PendingIntent
import android.graphics.BlendMode
import android.app.assist.AssistStructure
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.graphics.drawable.Icon
import android.os.Build
import android.os.Bundle
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.InlinePresentation
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.text.InputType
import android.view.View
import android.view.WindowManager
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import androidx.activity.enableEdgeToEdge
import androidx.autofill.inline.UiVersions
import androidx.autofill.inline.v1.InlineSuggestionUi
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Card
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.activity.compose.setContent
import androidx.core.content.IntentCompat
import androidx.fragment.app.FragmentActivity

class AfFields {
    var user: AutofillId? = null
    var pass: AutofillId? = null
    var candidate: AutofillId? = null
    var domain = ""
    var pkg = ""
}

object AutofillParser {
    fun parse(st: AssistStructure): AfFields {
        val f = AfFields()
        f.pkg = st.activityComponent?.packageName ?: ""
        for (i in 0 until st.windowNodeCount) walk(st.getWindowNodeAt(i).rootViewNode, f)
        return f
    }

    private fun walk(n: AssistStructure.ViewNode, f: AfFields) {
        if (f.domain.isEmpty()) {
            val d = n.webDomain
            if (!d.isNullOrEmpty()) f.domain = d
        }
        val id = n.autofillId
        if (id != null && n.autofillType == View.AUTOFILL_TYPE_TEXT) {
            val hints = (n.autofillHints ?: emptyArray()).map { it.lowercase() }
            if (isPassword(n, hints)) {
                if (f.pass == null) {
                    f.pass = id
                    if (f.user == null) f.user = f.candidate
                }
            } else if (hints.any { it == "username" || it == "emailaddress" || it == "email" || it == "phone" }) {
                if (f.user == null) f.user = id
            } else if ((n.inputType and InputType.TYPE_MASK_CLASS) == InputType.TYPE_CLASS_TEXT && f.pass == null) {
                f.candidate = id
            }
        }
        for (i in 0 until n.childCount) walk(n.getChildAt(i), f)
    }

    private fun isPassword(n: AssistStructure.ViewNode, hints: List<String>): Boolean {
        if (hints.any { it == "password" || it == "current-password" || it == "new-password" }) return true
        val t = n.inputType
        val cls = t and InputType.TYPE_MASK_CLASS
        val variation = t and InputType.TYPE_MASK_VARIATION
        if (cls == InputType.TYPE_CLASS_TEXT && (variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD)) return true
        if (cls == InputType.TYPE_CLASS_NUMBER && variation == InputType.TYPE_NUMBER_VARIATION_PASSWORD) return true
        val attrs = n.htmlInfo?.attributes
        if (attrs != null) {
            for (a in attrs) if (a.first == "type" && a.second.equals("password", true)) return true
        }
        return false
    }
}

class KeyVaultAutofillService : AutofillService() {
    private var counter = 0

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(Core.localized(base))
    }

    override fun onFillRequest(request: FillRequest, signal: CancellationSignal, callback: FillCallback) {
        val structure = request.fillContexts.lastOrNull()?.structure
        if (structure == null) {
            callback.onSuccess(null)
            return
        }
        val f = AutofillParser.parse(structure)
        if (f.pkg == packageName || (f.user == null && f.pass == null) || !Core.vault(this).exists()) {
            callback.onSuccess(null)
            return
        }
        val intent = Intent(this, AutofillAuthActivity::class.java)
        intent.putExtra("pkg", f.pkg)
        intent.putExtra("dom", Match.trustedDomain(f.pkg, f.domain, signingCerts(this, f.pkg)))
        f.user?.let { intent.putExtra("uid", it) }
        f.pass?.let { intent.putExtra("pid", it) }
        val flags = PendingIntent.FLAG_CANCEL_CURRENT or (if (Build.VERSION.SDK_INT >= 31) PendingIntent.FLAG_MUTABLE else 0)
        val sender = PendingIntent.getActivity(this, counter++, intent, flags).intentSender
        val target = intent.getStringExtra("dom").orEmpty().ifEmpty { appLabel(this, f.pkg) }
        val ds = Dataset.Builder(suggestion(this, "Exory KeyVault", target))
        f.user?.let { ds.setValue(it, null) }
        f.pass?.let { ds.setValue(it, null) }
        ds.setAuthentication(sender)
        if (Build.VERSION.SDK_INT >= 30) inline(request, target)?.let { ds.setInlinePresentation(it) }
        callback.onSuccess(FillResponse.Builder().addDataset(ds.build()).build())
    }

    /** Suggestion shown in the keyboard's suggestion strip (Android 11+, if the keyboard supports it). */
    @SuppressLint("RestrictedApi", "NewApi")
    private fun inline(request: FillRequest, subtitle: String): InlinePresentation? {
        val req = request.inlineSuggestionsRequest ?: return null
        val spec = req.inlinePresentationSpecs.firstOrNull() ?: return null
        if (req.maxSuggestionCount < 1) return null
        if (!UiVersions.getVersions(spec.style).contains(UiVersions.INLINE_UI_VERSION_1)) return null
        val open = PendingIntent.getActivity(this, 0, Intent(this, MainActivity::class.java), PendingIntent.FLAG_IMMUTABLE)
        val content = InlineSuggestionUi.newContentBuilder(open)
            .setTitle("Exory KeyVault")
            .setStartIcon(Icon.createWithResource(this, R.drawable.ic_af).setTintBlendMode(BlendMode.DST))
        if (subtitle.isNotEmpty()) content.setSubtitle(subtitle)
        return InlinePresentation(content.build().slice, spec, false)
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        callback.onSuccess()
    }
}

private fun suggestion(ctx: Context, title: String, subtitle: String): RemoteViews {
    val rv = RemoteViews(ctx.packageName, R.layout.autofill_item)
    rv.setTextViewText(R.id.autofill_text, title)
    rv.setTextViewText(R.id.autofill_sub, subtitle)
    rv.setViewVisibility(R.id.autofill_sub, if (subtitle.isEmpty()) View.GONE else View.VISIBLE)
    return rv
}

private fun appLabel(ctx: Context, pkg: String): String = try {
    ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(pkg, 0)).toString()
} catch (e: Exception) {
    ""
}

class AutofillAuthActivity : FragmentActivity() {
    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(Core.localized(base))
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val vault = Core.vault(this)
        val st = Core.settings(this)
        if (st.secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        val pkg = intent.getStringExtra("pkg") ?: ""
        val dom = intent.getStringExtra("dom") ?: ""
        val uid = IntentCompat.getParcelableExtra(intent, "uid", AutofillId::class.java)
        val pid = IntentCompat.getParcelableExtra(intent, "pid", AutofillId::class.java)
        Core.cancelScheduledLock()
        setContent {
            AppTheme(st) {
                Surface(Modifier.fillMaxSize()) {
                    AutofillAuthScreen(vault, st, pkg, dom,
                        onPick = { e, manual -> deliver(vault, e, manual, pkg, dom, uid, pid) },
                        onCancel = { setResult(RESULT_CANCELED); finish() })
                }
            }
        }
    }

    private var stopped = false

    override fun onStart() {
        super.onStart()
        Core.cancelScheduledLock()
        // The vault was locked while we were away: start again from the unlock screen.
        if (stopped && !Core.vault(this).isOpen) recreate()
        stopped = false
    }

    override fun onStop() {
        super.onStop()
        stopped = true
        val delay = Core.settings(this).lockDelay
        // While still open (e.g. choosing an icon or a file) allow a short grace period.
        Core.scheduleLock(if (isFinishing) delay else maxOf(delay, 60))
    }

    private fun deliver(vault: Vault, e: Entry, manual: Boolean, pkg: String, dom: String,
                        uid: AutofillId?, pid: AutofillId?) {
        if (manual && dom.isEmpty() && pkg.isNotEmpty()) vault.linkApp(e.id, pkg)
        val b = Dataset.Builder(suggestion(this, e.title, e.user))
        if (uid != null) b.setValue(uid, AutofillValue.forText(e.user))
        if (pid != null) b.setValue(pid, AutofillValue.forText(e.pass))
        val out = Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, b.build())
        setResult(RESULT_OK, out)
        finish()
    }
}

@Composable
fun AutofillAuthScreen(vault: Vault, st: Settings, pkg: String, dom: String,
                       onPick: (Entry, Boolean) -> Unit, onCancel: () -> Unit) {
    var open by remember { mutableStateOf(vault.isOpen) }
    if (!open) {
        LockScreen(vault, st) { open = true }
    } else {
        var adding by remember { mutableStateOf(false) }
        val ctx = LocalContext.current
        val all = remember { vault.entries.sortedBy { it.title.lowercase() } }
        val matched = remember { all.filter { Match.matches(it, pkg, dom) } }
        var showAll by remember { mutableStateOf(matched.isEmpty()) }
        val target = if (dom.isNotEmpty()) dom else pkg
        LaunchedEffect(Unit) { if (matched.size == 1) onPick(matched[0], false) }
        Column(Modifier.fillMaxSize().systemBarsPadding().padding(16.dp)) {
            Text(stringResource(R.string.af_choose), style = MaterialTheme.typography.titleLarge)
            Text(target, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary)
            if (matched.isEmpty()) {
                Spacer(Modifier.height(8.dp))
                Text(stringResource(R.string.af_no_match, target), color = MaterialTheme.colorScheme.error)
            }
            Spacer(Modifier.height(8.dp))
            LazyColumn(Modifier.weight(1f), verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                items(if (showAll) all else matched, key = { it.id }) { e ->
                    Card(Modifier.fillMaxWidth().clickable { onPick(e, matched.none { m -> m.id == e.id }) }) {
                        Column(Modifier.padding(12.dp)) {
                            Text(e.title, style = MaterialTheme.typography.titleMedium)
                            Text(e.user, style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }
            Button(onClick = { adding = true }, modifier = Modifier.fillMaxWidth()) {
                Text("+ " + stringResource(R.string.title_new_entry))
            }
            if (!showAll) TextButton(onClick = { showAll = true }) { Text(stringResource(R.string.af_show_all)) }
            TextButton(onClick = onCancel) { Text(stringResource(R.string.btn_cancel)) }
        }
        if (adding) {
            // Prefill the site or app. A browser we cannot verify gets no link at all.
            val app = if (dom.isEmpty() && !Match.isBrowser(pkg)) pkg else ""
            val prefill = remember {
                Entry("", dom.removePrefix("www.").ifEmpty { if (app.isEmpty()) "" else appLabel(ctx, app) }, "", "",
                    if (dom.isNotEmpty()) "https://$dom" else if (app.isNotEmpty()) "androidapp://$app" else "", "")
            }
            EditDialog(vault, null, "", st.clipSec, onDismiss = { adding = false },
                onSave = { en, ic, ch ->
                    val sid = vault.upsert(en, ic, ch.add, ch.remove)
                    if (ch.linkPkg.isNotEmpty()) vault.linkApp(sid, ch.linkPkg)
                    adding = false
                    vault.entries.firstOrNull { it.id == sid }?.let { onPick(it, false) }
                }, prefill = prefill)
        }
    }
}

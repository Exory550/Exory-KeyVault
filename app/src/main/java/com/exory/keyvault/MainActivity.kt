package com.exory.keyvault

import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock
import android.view.WindowManager
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.MutableState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity

class MainActivity : FragmentActivity() {
    private lateinit var vault: Vault
    private lateinit var settings: Settings
    private val unlocked = mutableStateOf(false)
    private var stoppedAt = 0L
    private val screenOffReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (settings.screenOff) lockNow()
        }
    }

    override fun attachBaseContext(base: Context) {
        super.attachBaseContext(Core.localized(base))
    }

    private fun applySecure() {
        if (settings.secure) window.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SECURE)
    }

    private fun lockNow() {
        Core.cancelScheduledLock()
        vault.lock()
        unlocked.value = false
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        settings = Core.settings(this)
        vault = Core.vault(this)
        stoppedAt = SystemClock.elapsedRealtime()
        unlocked.value = vault.isOpen
        Core.cancelScheduledLock()
        applySecure()
        ContextCompat.registerReceiver(this, screenOffReceiver, IntentFilter(Intent.ACTION_SCREEN_OFF), ContextCompat.RECEIVER_NOT_EXPORTED)
        setContent {
            AppTheme(settings) {
                Surface(Modifier.fillMaxSize()) {
                    App(vault, unlocked, settings, { applySecure() }, { lockNow() })
                }
            }
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        unregisterReceiver(screenOffReceiver)
    }

    override fun onStop() {
        super.onStop()
        stoppedAt = SystemClock.elapsedRealtime()
        if (settings.lockDelay == 0) lockNow() else Core.scheduleLock(settings.lockDelay)
    }

    override fun onStart() {
        super.onStart()
        Core.cancelScheduledLock()
        if (unlocked.value && (!vault.isOpen || SystemClock.elapsedRealtime() - stoppedAt >= settings.lockDelay * 1000L)) lockNow()
    }
}

@Composable
fun AppTheme(st: Settings, content: @Composable () -> Unit) {
    val ctx = LocalContext.current
    val dark = when (st.theme) {
        1 -> false
        2 -> true
        else -> isSystemInDarkTheme()
    }
    val scheme = if (st.dynamic && Build.VERSION.SDK_INT >= 31) {
        if (dark) dynamicDarkColorScheme(ctx) else dynamicLightColorScheme(ctx)
    } else {
        if (dark) darkColorScheme() else lightColorScheme()
    }
    MaterialTheme(colorScheme = scheme, content = content)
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
    Toast.makeText(ctx, ctx.getString(R.string.copied), Toast.LENGTH_SHORT).show()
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
        LockScreen(vault, st) { unlocked.value = true }
    } else {
        var screen by remember { mutableStateOf("list") }
        BackHandler(enabled = screen != "list") { screen = "list" }
        if (screen == "settings") {
            SettingsScreen(vault, st, onSecureChanged, onLock) { screen = "list" }
        } else if (screen == "health") {
            HealthScreen(vault, st) { screen = "list" }
        } else if (screen == "groups") {
            GroupsScreen(vault) { screen = "list" }
        } else {
            ListScreen(vault, st, { screen = "settings" }, { screen = "health" }, { screen = "groups" }, onLock)
        }
    }
}

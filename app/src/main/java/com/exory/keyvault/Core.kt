package com.exory.keyvault

import android.content.Context
import android.content.res.Configuration
import android.os.Handler
import android.os.Looper
import java.io.File
import java.util.Locale

fun appVersion(ctx: Context): String = try {
    ctx.packageManager.getPackageInfo(ctx.packageName, 0).versionName ?: ""
} catch (e: Exception) {
    ""
}

object Core {
    private var v: Vault? = null
    private var s: Settings? = null
    private val handler = Handler(Looper.getMainLooper())
    private val lockRunnable = Runnable { v?.lock() }

    @Synchronized
    fun vault(ctx: Context): Vault {
        val c = ctx.applicationContext
        return v ?: Vault(File(c.filesDir, "vault.kdbx"), argon2ktFn()).also {
            it.backupKeep = settings(c).backupKeep
            v = it
        }
    }

    @Synchronized
    fun settings(ctx: Context): Settings {
        val c = ctx.applicationContext
        return s ?: Settings(c.getSharedPreferences("kv", Context.MODE_PRIVATE)).also { s = it }
    }

    fun scheduleLock(sec: Int) {
        handler.removeCallbacks(lockRunnable)
        if (sec <= 0) v?.lock() else handler.postDelayed(lockRunnable, sec * 1000L)
    }

    fun cancelScheduledLock() {
        handler.removeCallbacks(lockRunnable)
    }

    fun localized(base: Context): Context {
        val lang = base.getSharedPreferences("kv", Context.MODE_PRIVATE).getString("lang", "") ?: ""
        if (lang.isEmpty()) return base
        val locale = Locale(lang)
        Locale.setDefault(locale)
        val cfg = Configuration(base.resources.configuration)
        cfg.setLocale(locale)
        cfg.setLayoutDirection(locale)
        return base.createConfigurationContext(cfg)
    }
}

package com.exory.keyvault

import android.content.SharedPreferences
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

class Settings(private val sp: SharedPreferences) {
    var theme by mutableIntStateOf(sp.getInt("theme", 0)); private set
    var lockDelay by mutableIntStateOf(sp.getInt("lock", 60)); private set
    var clipSec by mutableIntStateOf(sp.getInt("clip", 30)); private set
    var secure by mutableStateOf(sp.getBoolean("secure", true)); private set

    @JvmName("applyTheme") fun setTheme(v: Int) { theme = v; sp.edit().putInt("theme", v).apply() }
    @JvmName("applyLockDelay") fun setLockDelay(v: Int) { lockDelay = v; sp.edit().putInt("lock", v).apply() }
    @JvmName("applyClipSec") fun setClipSec(v: Int) { clipSec = v; sp.edit().putInt("clip", v).apply() }
    @JvmName("applySecure") fun setSecure(v: Boolean) { secure = v; sp.edit().putBoolean("secure", v).apply() }
}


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
    var dynamic by mutableStateOf(sp.getBoolean("dynamic", true)); private set
    var sort by mutableIntStateOf(sp.getInt("sort", 0)); private set
    var lang by mutableStateOf(sp.getString("lang", "") ?: ""); private set
    var screenOff by mutableStateOf(sp.getBoolean("screenoff", true)); private set
    var fails by mutableIntStateOf(sp.getInt("fails", 0)); private set
    var lockedUntil by mutableStateOf(sp.getLong("until", 0L)); private set
    var backupKeep by mutableIntStateOf(sp.getInt("bkkeep", 5)); private set
    var bio by mutableStateOf(sp.getString("bio", "") ?: ""); private set

    fun changeTheme(v: Int) { theme = v; sp.edit().putInt("theme", v).apply() }
    fun changeLockDelay(v: Int) { lockDelay = v; sp.edit().putInt("lock", v).apply() }
    fun changeClipSec(v: Int) { clipSec = v; sp.edit().putInt("clip", v).apply() }
    fun changeSecure(v: Boolean) { secure = v; sp.edit().putBoolean("secure", v).apply() }
    fun changeDynamic(v: Boolean) { dynamic = v; sp.edit().putBoolean("dynamic", v).apply() }
    fun changeSort(v: Int) { sort = v; sp.edit().putInt("sort", v).apply() }
    fun changeLang(v: String) { lang = v; sp.edit().putString("lang", v).apply() }
    fun changeScreenOff(v: Boolean) { screenOff = v; sp.edit().putBoolean("screenoff", v).apply() }
    fun recordFail() {
        val n = fails + 1
        fails = n
        val wait = if (n < 3) 0L else minOf(5000L shl minOf(n - 3, 10), 900_000L)
        lockedUntil = if (wait > 0) System.currentTimeMillis() + wait else 0L
        sp.edit().putInt("fails", n).putLong("until", lockedUntil).apply()
    }
    fun clearFails() {
        fails = 0
        lockedUntil = 0L
        sp.edit().putInt("fails", 0).putLong("until", 0L).apply()
    }
    fun changeBackupKeep(v: Int) { backupKeep = v; sp.edit().putInt("bkkeep", v).apply() }
    fun changeBio(v: String) { bio = v; sp.edit().putString("bio", v).apply() }
}

val LANG_CODES = listOf("", "in", "en", "es", "fr", "de", "pt", "ar", "zh")
val LANG_NAMES = listOf("", "Bahasa Indonesia", "English", "Español", "Français", "Deutsch", "Português", "العربية", "中文 (简体)")

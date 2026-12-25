package com.exory.keyvault

/**
 * Standard icons, stored as the KDBX IconID so other KeePass apps show a matching icon.
 * Drawn with the system emoji font. ID 0 is the default of every new entry and means "no icon".
 */
object StdIcons {
    val all: List<Pair<Int, String>> = listOf(
        1 to "🌐", 19 to "✉️", 3 to "☁️", 37 to "🏦", 66 to "💰", 12 to "📶",
        58 to "🔑", 13 to "🗝️", 22 to "📄", 7 to "📝", 9 to "👤", 5 to "💬",
        18 to "🖥️", 23 to "📱", 30 to "⌨️", 11 to "📷", 27 to "💾", 34 to "⚙️",
        47 to "📦", 56 to "📚", 60 to "🏠", 61 to "⭐", 67 to "📜", 59 to "🔧"
    )

    fun emoji(id: Int): String? = all.firstOrNull { it.first == id }?.second
}

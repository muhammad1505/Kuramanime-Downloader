package com.kuramanime.downloader.data.preferences

enum class ThemeMode {
    SYSTEM,
    DARK,
    LIGHT;

    companion object {
        fun fromStorage(rawValue: String?): ThemeMode =
            entries.firstOrNull { it.name == rawValue } ?: SYSTEM
    }
}

fun ThemeMode.resolveDark(systemDark: Boolean): Boolean = when (this) {
    ThemeMode.SYSTEM -> systemDark
    ThemeMode.DARK -> true
    ThemeMode.LIGHT -> false
}

package app.anizero.mac

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** What the user has chosen in the settings of macOS. */
object MacAppearance {
    /** Dark mode of the system, read again each time the window gets the focus. */
    var isDark by mutableStateOf(readDark())
        private set

    /** Null for "multicolor". */
    var accentColor by mutableStateOf(readAccent())
        private set

    fun refresh() {
        isDark = readDark()
        accentColor = readAccent()
    }

    private fun readDark() = MacDirs.isMac && read("AppleInterfaceStyle") == "Dark"

    private fun readAccent(): Int? = if (!MacDirs.isMac) {
        null
    } else {
        when (read("AppleAccentColor")) {
            "-1" -> 0xFF8E8E93
            "0" -> 0xFFFF5257
            "1" -> 0xFFF7821B
            "2" -> 0xFFFFC600
            "3" -> 0xFF62BA46
            "4" -> 0xFF007AFF
            "5" -> 0xFFA550A7
            "6" -> 0xFFF74F9E
            else -> 0xFF007AFF
        }.toInt()
    }

    private fun read(key: String): String? = runCatching {
        ProcessBuilder("/usr/bin/defaults", "read", "-g", key).redirectErrorStream(false).start().run {
            inputStream.bufferedReader().readText().trim().takeIf { waitFor() == 0 }
        }
    }.getOrNull()
}

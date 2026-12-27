package app.anizero.mac

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runInterruptible

/** A small program in Swift for what Java can't do: web pages and Touch ID. */
object MacHelper {
    private const val NAME = "anizero-helper"

    val isAvailable: Boolean get() = MacDirs.isMac && MacTools.find(NAME) != null

    fun command(vararg arguments: String): List<String> = listOf(MacTools.tool(NAME)) + arguments

    /** Asks for Touch ID, an Apple Watch or the password of the Mac. */
    suspend fun authenticate(reason: String): Boolean = runInterruptible(Dispatchers.IO) {
        val process = ProcessBuilder(command("authenticate", reason)).redirectErrorStream(true).start()
        try {
            process.waitFor() == 0
        } finally {
            process.destroy()
        }
    }
}

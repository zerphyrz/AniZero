package app.anizero.mac

import java.util.Locale
import kotlin.math.abs

object MacTime {
    /** Like "5 minutes ago", in the language of the app. */
    fun relative(time: Long, now: Long): String {
        // Without the part that is less than a minute
        val minutes = (time - now) / 60_000
        if (MacDirs.isMac) {
            return ObjC.pool {
                val formatter = ObjC.pointer(ObjC.new("NSRelativeDateTimeFormatter"), "autorelease")
                val language = ObjC.string(Locale.getDefault().toLanguageTag())
                ObjC.send(
                    formatter,
                    "setLocale:",
                    ObjC.pointer(ObjC.cls("NSLocale"), "localeWithLocaleIdentifier:", language),
                )
                ObjC.text(ObjC.pointer(formatter, "localizedStringFromTimeInterval:", minutes * 60.0))
            }
        }
        val (count, name) = when (val size = abs(minutes)) {
            in 0..<60 -> size to "minute"
            in 60..<1440 -> size / 60 to "hour"
            else -> size / 1440 to "day"
        }
        val text = "$count $name" + if (count == 1L) "" else "s"
        return if (minutes <= 0) "$text ago" else "in $text"
    }
}

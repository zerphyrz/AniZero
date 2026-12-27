package app.anizero.mac

import android.content.res.AssetManager
import android.content.res.Configuration
import android.graphics.BitmapFactory
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.util.DisplayMetrics
import java.io.InputStream

/**
 * The pictures and texts of the Android app, by the number they have in its R class. The build
 * writes the list, see app/build.gradle.kts.
 */
object MacResources {
    private const val LIST = "anizero-resources.txt"

    /** number, name, and the file or the text. */
    private val entries: Map<Int, Pair<String, String>> by lazy {
        val stream = loader.getResourceAsStream(LIST) ?: return@lazy emptyMap()
        stream.bufferedReader().useLines { lines ->
            lines.associate { line ->
                val (id, name, value) = line.split('\t', limit = 3)
                id.toInt() to (name to value)
            }
        }
    }

    private val loader get() = MacResources::class.java.classLoader

    val displayMetrics = DisplayMetrics().apply {
        density = 1f
        scaledDensity = 1f
        densityDpi = 160
        widthPixels = 1280
        heightPixels = 800
        xdpi = 160f
        ydpi = 160f
    }

    val configuration = Configuration().apply {
        setToDefaults()
        orientation = Configuration.ORIENTATION_LANDSCAPE
        smallestScreenWidthDp = 800
        screenWidthDp = 1280
        screenHeightDp = 800
    }

    val assets = AssetManager(loader)

    fun name(id: Int) = entries[id]?.first ?: throw missing(id)
    fun id(name: String) = entries.entries.firstOrNull { it.value.first == name }?.key ?: 0
    fun file(id: Int) = entries[id]?.second ?: throw missing(id)

    /** Set by the app, which has the translations. */
    var plurals: (name: String, count: Int) -> String = { name, _ -> name }

    fun plural(id: Int, count: Int) = plurals(name(id), count)

    /** Like [plurals]. */
    var texts: (name: String) -> String = { it }

    fun string(id: Int) = file(id).ifEmpty { texts(name(id)) }
    fun color(id: Int) = java.lang.Long.decode(file(id)).toInt()

    fun open(id: Int): InputStream = loader.getResourceAsStream(file(id)) ?: throw missing(id)

    fun drawable(id: Int): Drawable? {
        if (file(id).endsWith(".xml")) return null
        return BitmapDrawable(null, open(id).use(BitmapFactory::decodeStream))
    }

    private fun missing(id: Int) = android.content.res.Resources.NotFoundException("Resource $id")
}

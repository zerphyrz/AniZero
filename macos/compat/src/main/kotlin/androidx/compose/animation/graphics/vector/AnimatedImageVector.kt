package androidx.compose.animation.graphics.vector

import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.loadXmlImageVector
import androidx.compose.ui.unit.Density
import app.anizero.mac.MacResources
import org.w3c.dom.Element
import org.xml.sax.InputSource
import java.io.StringReader
import java.util.concurrent.ConcurrentHashMap
import javax.xml.parsers.DocumentBuilderFactory

/** Android's animated pictures: each target of the file changes some values of a part of the picture. */
class AnimatedImageVector private constructor(id: Int) {
    private class Change(
        val part: Element,
        val property: String,
        val start: Int,
        val end: Int,
        val value: (Float) -> String,
    )

    private val picture: Element
    private val changes = mutableListOf<Change>()
    val totalDuration: Int

    init {
        val root = read(id)
        val reference = root.getAttribute("android:drawable")
        picture = if (reference.isEmpty()) {
            root.getElementsByTagName("vector").item(0) as Element
        } else {
            read(MacResources.id(reference.substringAfterLast('/')))
        }
        val parts = (listOf(picture) + picture.children(deep = true)).associateBy { it.getAttribute("android:name") }
        root.children("target").forEach { target ->
            val part = parts[target.getAttribute("android:name")] ?: return@forEach
            target.children("objectAnimator", deep = true).forEach { add(part, it) }
        }
        totalDuration = changes.maxOfOrNull { it.end } ?: 0
    }

    private fun add(part: Element, animator: Element) {
        fun text(name: String) = animator.getAttribute("android:$name")
        val start = text("startOffset").toIntOrNull() ?: 0
        val end = start + (text("duration").toIntOrNull() ?: 300)
        val path = text("pathData")
        if (path.isNotEmpty()) {
            // Along a path: from its first point to its last one
            val points = NUMBER.findAll(path).map { it.value.toFloat() }.toList()
            if (points.size < 4) return
            val relative = path.trim().dropWhile { it.isLetter() || it.isWhitespace() }.firstOrNull { it.isLetter() }
                ?.isLowerCase() == true
            listOf(text("propertyXName"), text("propertyYName")).forEachIndexed { axis, property ->
                if (property.isEmpty()) return@forEachIndexed
                val from = points[axis]
                val last = points[points.size - 2 + axis]
                val to = if (relative) from + last else last
                changes += Change(part, property, start, end) { (from + (to - from) * it).toString() }
            }
            return
        }
        val from = text("valueFrom")
        val to = text("valueTo")
        val property = text("propertyName")
        if (from.isEmpty() || to.isEmpty() || '#' in from) return
        val target = NUMBER.findAll(to).map { it.value.toFloat() }.toList()
        changes += Change(part, property, start, end) { fraction ->
            var index = 0
            NUMBER.replace(from) {
                val number = it.value.toFloat()
                (number + ((target.getOrNull(index++) ?: number) - number) * fraction).toString()
            }
        }
    }

    private val frames = ConcurrentHashMap<Int, ImageVector>()

    /** The picture after [time] milliseconds. */
    @Synchronized
    fun at(time: Int): ImageVector = frames[time] ?: draw(time).also {
        if (time == 0 || time == totalDuration) frames[time] = it
    }

    private fun draw(time: Int): ImageVector {
        changes.groupBy { it.part to it.property }.values.forEach { steps ->
            val step = steps.sortedBy { it.start }.let { all -> all.lastOrNull { it.start <= time } ?: all.first() }
            val fraction = ((time - step.start) / (step.end - step.start).toFloat()).coerceIn(0f, 1f)
            // fast_out_slow_in
            step.part.setAttribute("android:${step.property}", step.value(EASING.transform(fraction)))
        }
        val text = buildString { write(picture, isRoot = true) }
        return loadXmlImageVector(InputSource(StringReader(text)), Density(1f))
    }

    companion object {
        private val EASING = androidx.compose.animation.core.FastOutSlowInEasing
        private val NUMBER = Regex("""-?\d*\.?\d+(?:[eE]-?\d+)?""")
        private val all = ConcurrentHashMap<Int, AnimatedImageVector>()

        fun of(id: Int) = all.getOrPut(id) { AnimatedImageVector(id) }

        private fun read(id: Int): Element = MacResources.open(id).use {
            DocumentBuilderFactory.newInstance().newDocumentBuilder().parse(it).documentElement
        }

        private fun StringBuilder.write(element: Element, isRoot: Boolean) {
            append('<').append(element.tagName)
            // They are declared further up when the picture is inside of the animation
            if (isRoot) NAMESPACES.forEach { (name, value) -> append(" xmlns:$name=\"$value\"") }
            val attributes = element.attributes
            for (i in 0..<attributes.length) {
                val attribute = attributes.item(i)
                if (attribute.nodeName.startsWith("xmlns")) continue
                append(' ').append(attribute.nodeName).append("=\"").append(attribute.nodeValue.escaped()).append('"')
            }
            append('>')
            element.children().forEach { write(it, isRoot = false) }
            append("</").append(element.tagName).append('>')
        }

        private fun String.escaped() = replace("&", "&amp;").replace("<", "&lt;").replace("\"", "&quot;")

        private val NAMESPACES = mapOf(
            "android" to "http://schemas.android.com/apk/res/android",
            "aapt" to "http://schemas.android.com/aapt",
            "tools" to "http://schemas.android.com/tools",
        )

        private fun Element.children(name: String? = null, deep: Boolean = false): List<Element> {
            val nodes = if (deep) getElementsByTagName(name ?: "*") else childNodes
            return (0..<nodes.length).mapNotNull { nodes.item(it) as? Element }
                .filter { name == null || it.tagName == name }
        }
    }
}

package app.anizero.mac

import com.sun.jna.Function
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.Structure

/** Calls into macOS itself. Only to be used on a Mac. */
object ObjC {
    private val runtime = NativeLibrary.getInstance("objc")

    // Their classes are only known once they are loaded
    @Suppress("unused")
    private val frameworks = listOf("Foundation", "AppKit", "QuartzCore").map(NativeLibrary::getInstance)

    private val message: Function = runtime.getFunction("objc_msgSend")
    private val selectors = java.util.concurrent.ConcurrentHashMap<String, Pointer>()

    @Structure.FieldOrder("x", "y", "width", "height")
    open class Rect(
        @JvmField var x: Double = 0.0,
        @JvmField var y: Double = 0.0,
        @JvmField var width: Double = 0.0,
        @JvmField var height: Double = 0.0,
    ) : Structure(), Structure.ByValue

    fun cls(name: String): Pointer = runtime.getFunction("objc_getClass").invokePointer(arrayOf(name))
        ?: error("macOS has no $name")

    private fun selector(name: String) = selectors.getOrPut(name) {
        runtime.getFunction("sel_registerName").invokePointer(arrayOf(name))
    }

    // Objective-C has booleans of one byte
    private fun arguments(target: Pointer, name: String, args: Array<out Any?>) =
        arrayOf(
            target,
            selector(name),
            *args.map {
                if (it is Boolean) (if (it) 1 else 0).toByte() else it
            }.toTypedArray(),
        )

    fun send(target: Pointer, name: String, vararg args: Any?) = message.invokeVoid(arguments(target, name, args))

    fun pointer(target: Pointer, name: String, vararg args: Any?): Pointer =
        pointerOrNull(target, name, *args) ?: error("$name gave nothing")

    fun pointerOrNull(target: Pointer, name: String, vararg args: Any?): Pointer? =
        message.invokePointer(arguments(target, name, args))

    fun int(target: Pointer, name: String, vararg args: Any?): Int = message.invokeInt(arguments(target, name, args))

    fun responds(target: Pointer, name: String): Boolean =
        int(target, "respondsToSelector:", selector(name)) and 0xff != 0

    /** Depending on the version of Skiko it gives the window or the view in it. */
    fun window(windowOrView: Pointer): Pointer =
        if (responds(windowOrView, "contentView")) windowOrView else pointer(windowOrView, "window")

    fun new(name: String): Pointer = pointer(cls(name), "new")

    /** Lives until the end of the pool. */
    fun string(text: String): Pointer =
        pointer(
            cls("NSString"),
            "stringWithUTF8String:",
            com.sun.jna.Memory(text.toByteArray().size + 1L).apply {
                setString(0, text, "UTF-8")
            },
        )

    fun text(string: Pointer): String = pointer(string, "UTF8String").getString(0, "UTF-8")

    fun onMain(target: Pointer, name: String, argument: Pointer?) {
        send(target, "performSelectorOnMainThread:withObject:waitUntilDone:", selector(name), argument, false)
    }

    fun <T> pool(block: () -> T): T {
        val pool = runtime.getFunction("objc_autoreleasePoolPush").invokePointer(emptyArray())
        try {
            return block()
        } finally {
            runtime.getFunction("objc_autoreleasePoolPop").invokeVoid(arrayOf(pool))
        }
    }
}

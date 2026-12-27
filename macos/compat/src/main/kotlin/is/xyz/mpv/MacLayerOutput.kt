package `is`.xyz.mpv

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.boundsInWindow
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import app.anizero.mac.ObjC
import com.sun.jna.Callback
import com.sun.jna.Function
import com.sun.jna.Memory
import com.sun.jna.NativeLibrary
import com.sun.jna.Pointer
import com.sun.jna.ptr.IntByReference
import com.sun.jna.ptr.PointerByReference

/** Tells the player where the functions of a library are. */
internal class FunctionFinder(private val library: NativeLibrary) : Callback {
    @Suppress("unused")
    fun invoke(data: Pointer?, name: String): Pointer? =
        runCatching { library.getGlobalVariableAddress(name) }.getOrNull()
}

/**
 * The graphics chip decodes and draws the video into a surface that macOS shows below the window's own
 * content. Nothing is copied through the processor, which is what keeps the battery use low.
 */
internal class MacLayerOutput(private val window: Long) : VideoOutput("mpv video") {
    private val gl = NativeLibrary.getInstance("OpenGL")
    private val surfaces = NativeLibrary.getInstance("IOSurface")

    private val address = FunctionFinder(gl)

    private lateinit var cgl: Pointer
    private lateinit var layer: Pointer
    private var buffers = emptyList<Buffer>()
    private var next = 0

    private class Buffer(val surface: Pointer, val texture: Int, val framebuffer: Int, val width: Int, val height: Int)

    private fun call(name: String, vararg args: Any?) = gl.getFunction(name).invokeInt(args)

    private fun checked(name: String, vararg args: Any?) {
        val error = call(name, *args)
        check(error == 0) { "$name failed: $error" }
    }

    override fun open(): Pointer {
        val attributes = RenderParams.ints(
            PROFILE,
            CORE_PROFILE,
            ACCELERATED,
            ALLOW_OFFLINE,
            AUTOMATIC_GRAPHICS_SWITCHING,
            0,
        )
        // A virtual machine has no graphics chip
        val anyKind = RenderParams.ints(PROFILE, CORE_PROFILE, 0)
        val format = PointerByReference()
        val count = IntByReference()
        if (call("CGLChoosePixelFormat", attributes, format, count) != 0 || format.value == null) {
            checked("CGLChoosePixelFormat", anyKind, format, count)
        }
        val created = PointerByReference()
        checked("CGLCreateContext", format.value, null, created)
        call("CGLDestroyPixelFormat", format.value)
        cgl = created.value
        checked("CGLSetCurrentContext", cgl)

        ObjC.pool {
            layer = ObjC.new("CALayer")
            ObjC.send(layer, "setOpaque:", true)
            ObjC.send(layer, "setZPosition:", -1.0)
            ObjC.send(layer, "setContentsGravity:", ObjC.string("resize"))
            ObjC.send(layer, "setAutoresizingMask:", WIDTH_AND_HEIGHT)
            ObjC.send(
                layer,
                "setBackgroundColor:",
                ObjC.pointer(
                    ObjC.cls("NSColor").let {
                        ObjC.pointer(it, "blackColor")
                    },
                    "CGColor",
                ),
            )
            val content = ObjC.pointer(ObjC.window(Pointer(window)), "contentView")
            val root = ObjC.pointer(content, "layer")
            ObjC.onMain(root, "addSublayer:", layer)
        }

        val init = Memory(16).apply {
            setPointer(0, com.sun.jna.CallbackReference.getFunctionPointer(address))
            setPointer(8, null)
        }
        return createContext(
            RenderParams(
                RenderParams.API_TYPE to RenderParams.text("opengl"),
                RenderParams.OPENGL_INIT_PARAMS to init,
            ),
        )
    }

    private fun buffer(width: Int, height: Int): Buffer {
        if (buffers.firstOrNull()?.let { it.width != width || it.height != height } != false) {
            free()
            buffers = List(3) { create(width, height) }
        }
        return buffers[next++ % buffers.size]
    }

    private fun create(width: Int, height: Int): Buffer {
        val surface = ObjC.pool {
            val properties = ObjC.pointer(ObjC.cls("NSMutableDictionary"), "dictionary")
            fun put(key: String, value: Int) = ObjC.send(
                properties,
                "setObject:forKey:",
                ObjC.pointer(ObjC.cls("NSNumber"), "numberWithInt:", value),
                ObjC.string(key),
            )
            put("IOSurfaceWidth", width)
            put("IOSurfaceHeight", height)
            put("IOSurfaceBytesPerElement", 4)
            put("IOSurfacePixelFormat", BGRA)
            surfaces.getFunction("IOSurfaceCreate").invokePointer(arrayOf(properties))
                ?: error("No memory for the video")
        }
        val id = IntByReference()
        call("glGenTextures", 1, id)
        val texture = id.value
        call("glBindTexture", GL_TEXTURE_RECTANGLE, texture)
        checked(
            "CGLTexImageIOSurface2D",
            cgl, GL_TEXTURE_RECTANGLE, GL_RGBA, width, height, GL_BGRA, GL_UNSIGNED_INT_8_8_8_8_REV, surface, 0,
        )
        call("glBindTexture", GL_TEXTURE_RECTANGLE, 0)
        call("glGenFramebuffers", 1, id)
        val framebuffer = id.value
        call("glBindFramebuffer", GL_FRAMEBUFFER, framebuffer)
        call("glFramebufferTexture2D", GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_RECTANGLE, texture, 0)
        call("glBindFramebuffer", GL_FRAMEBUFFER, 0)
        return Buffer(surface, texture, framebuffer, width, height)
    }

    private fun free() {
        buffers.forEach {
            call("glDeleteFramebuffers", 1, IntByReference(it.framebuffer))
            call("glDeleteTextures", 1, IntByReference(it.texture))
            Function.getFunction("CoreFoundation", "CFRelease").invokeVoid(arrayOf(it.surface))
        }
        buffers = emptyList()
    }

    private var placed: ObjC.Rect? = null

    @Volatile
    private var place: ObjC.Rect? = null

    override fun render(width: Int, height: Int) {
        val target = buffer(width, height)
        lib.mpv_render_context_render(
            context!!,
            RenderParams(
                RenderParams.OPENGL_FBO to RenderParams.ints(target.framebuffer, width, height, GL_RGBA8),
                RenderParams.FLIP_Y to RenderParams.ints(0),
            ).pointer,
        )
        call("glFlush")
        ObjC.pool {
            transaction {
                val rect = place
                if (rect != null && rect !== placed) {
                    ObjC.send(layer, "setFrame:", rect)
                    placed = rect
                }
                ObjC.send(layer, "setContents:", target.surface)
            }
        }
        if (!showing) showing = true
    }

    private inline fun transaction(block: () -> Unit) {
        val transaction = ObjC.cls("CATransaction")
        ObjC.send(transaction, "begin")
        ObjC.send(transaction, "setDisableActions:", true)
        block()
        ObjC.send(transaction, "commit")
        // This thread has no event loop that would do it
        ObjC.send(transaction, "flush")
    }

    override fun released() {
        ObjC.pool {
            transaction { ObjC.send(layer, "setContents:", null) }
            ObjC.onMain(layer, "removeFromSuperlayer", null)
            ObjC.onMain(layer, "release", null)
        }
        free()
        call("CGLSetCurrentContext", null as Pointer?)
        call("CGLDestroyContext", cgl)
    }

    private var showing by mutableStateOf(false)

    /** A hole in the window, through which the video is seen. */
    @Composable
    override fun Content(modifier: Modifier) {
        val density = LocalDensity.current.density
        Canvas(
            modifier.onGloballyPositioned {
                val bounds = it.boundsInWindow()
                place = ObjC.Rect(
                    0.0,
                    0.0,
                    (bounds.width / density).toDouble(),
                    (bounds.height / density).toDouble(),
                )
            },
        ) {
            if (showing) {
                drawRect(
                    Color.Transparent,
                    size = size,
                    blendMode = BlendMode.Clear,
                )
            } else {
                drawRect(Color.Black)
            }
        }
    }

    private companion object {
        const val PROFILE = 99
        const val CORE_PROFILE = 0x3200
        const val ACCELERATED = 73
        const val ALLOW_OFFLINE = 96
        const val AUTOMATIC_GRAPHICS_SWITCHING = 101
        const val WIDTH_AND_HEIGHT = 2 or 16
        const val BGRA = 0x42475241
        const val GL_TEXTURE_RECTANGLE = 0x84F5
        const val GL_RGBA = 0x1908
        const val GL_RGBA8 = 0x8058
        const val GL_BGRA = 0x80E1
        const val GL_UNSIGNED_INT_8_8_8_8_REV = 0x8367
        const val GL_FRAMEBUFFER = 0x8D40
        const val GL_COLOR_ATTACHMENT0 = 0x8CE0
    }
}

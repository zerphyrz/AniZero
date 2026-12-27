package `is`.xyz.mpv

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import com.sun.jna.Memory
import com.sun.jna.Pointer
import com.sun.jna.ptr.PointerByReference
import org.jetbrains.skia.Bitmap
import org.jetbrains.skia.ColorAlphaType
import org.jetbrains.skia.ColorType
import org.jetbrains.skia.ImageInfo
import org.jetbrains.skia.Rect
import java.util.concurrent.locks.LockSupport

/** Draws the video on its own thread, and only when there is a new picture. */
internal abstract class VideoOutput(name: String) {
    protected val lib = Mpv.lib

    @Volatile
    protected var context: Pointer? = null

    @Volatile
    private var width = 0

    @Volatile
    private var height = 0

    @Volatile
    private var resized = false

    @Volatile
    private var closed = false

    @Volatile
    private var signalled = false

    // Kept here, because the library only knows its address
    private val onUpdate = LibMpv.Update { signal() }

    private val started = java.util.concurrent.CompletableFuture<Unit>()

    private val thread = Thread(::loop, name).apply { isDaemon = true }

    fun start() {
        thread.start()
        try {
            started.get()
        } catch (e: java.util.concurrent.ExecutionException) {
            throw e.cause ?: e
        }
    }

    fun resize(width: Int, height: Int) {
        if (width == this.width && height == this.height) return
        this.width = width
        this.height = height
        resized = true
        signal()
    }

    fun close() {
        closed = true
        signal()
        thread.join()
    }

    private fun signal() {
        signalled = true
        LockSupport.unpark(thread)
    }

    private fun loop() {
        try {
            context = open()
            lib.mpv_render_context_set_update_callback(context!!, onUpdate, null)
            started.complete(Unit)
        } catch (e: Throwable) {
            started.completeExceptionally(e)
            return
        }
        while (!closed) {
            if (!signalled) LockSupport.park(this)
            if (!signalled) continue
            signalled = false
            val frame = lib.mpv_render_context_update(context!!) and 1L != 0L
            val resize = resized
            resized = false
            if ((frame || resize) && width > 0 && height > 0 && !closed) {
                render(width, height)
                lib.mpv_render_context_report_swap(context!!)
            }
        }
        lib.mpv_render_context_set_update_callback(context!!, null, null)
        lib.mpv_render_context_free(context!!)
        context = null
        released()
    }

    protected abstract fun open(): Pointer
    protected abstract fun render(width: Int, height: Int)
    protected open fun released() = Unit

    protected fun createContext(params: RenderParams): Pointer {
        val result = PointerByReference()
        val code = lib.mpv_render_context_create(result, Mpv.handle!!, params.pointer)
        check(code >= 0) { "The video could not be shown: ${lib.mpv_error_string(code)}" }
        return result.value
    }

    /** What the window shows where the video is. */
    @Composable
    abstract fun Content(modifier: Modifier)
}

/** Works everywhere, but the processor does the work. */
internal class SoftwareOutput : VideoOutput("mpv video") {
    private var frame by mutableStateOf<Bitmap?>(null)
    private var memory: Memory? = null

    override fun open() = createContext(RenderParams(RenderParams.API_TYPE to RenderParams.text("sw")))

    override fun render(width: Int, height: Int) {
        val stride = (width * 4 + 63) / 64 * 64
        val size = stride.toLong() * height
        val target = memory?.takeIf { it.size() == size + 64 } ?: Memory(size + 64).also { memory = it }
        val aligned = target.align(64)
        lib.mpv_render_context_render(
            context!!,
            RenderParams(
                RenderParams.SW_SIZE to RenderParams.ints(width, height),
                RenderParams.SW_FORMAT to RenderParams.text("bgr0"),
                RenderParams.SW_STRIDE to RenderParams.size(stride.toLong()),
                RenderParams.SW_POINTER to aligned,
            ).pointer,
        )
        val info = ImageInfo(width, height, ColorType.BGRA_8888, ColorAlphaType.OPAQUE)
        frame = Bitmap().apply {
            installPixels(info, aligned.getByteArray(0, size.toInt()), stride)
            setImmutable()
        }
    }

    @Composable
    override fun Content(modifier: Modifier) {
        Canvas(modifier) {
            val bitmap = frame ?: return@Canvas
            drawIntoCanvas {
                org.jetbrains.skia.Image.makeFromBitmap(bitmap).use { image ->
                    it.nativeCanvas.drawImageRect(image, Rect.makeWH(size.width, size.height))
                }
            }
        }
    }
}

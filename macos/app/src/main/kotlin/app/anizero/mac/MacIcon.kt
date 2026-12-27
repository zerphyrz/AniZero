package app.anizero.mac

import android.util.Log
import java.awt.RenderingHints
import java.awt.Taskbar
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import java.io.File
import kotlin.math.min

/** The icon in the Dock and the Finder. */
object MacIcon {
    private const val SIZE = 1024

    /** Icons on a Mac have a margin and round corners, which aren't added by the system. */
    private const val CONTENT = 824
    private const val CORNER = 370.0

    fun square(image: BufferedImage): BufferedImage {
        val side = min(image.width, image.height)
        val cropped = image.getSubimage((image.width - side) / 2, (image.height - side) / 2, side, side)
        val icon = BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB)
        val margin = (SIZE - CONTENT) / 2
        icon.createGraphics().run {
            setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_BICUBIC)
            val shape = RoundRectangle2D.Double(
                margin.toDouble(),
                margin.toDouble(),
                CONTENT.toDouble(),
                CONTENT.toDouble(),
                CORNER,
                CORNER,
            )
            // Drawn with it instead of cut out by it, which would leave steps at the round corners
            paint = java.awt.TexturePaint(
                BufferedImage(CONTENT, CONTENT, BufferedImage.TYPE_INT_ARGB).also { scaled ->
                    scaled.createGraphics().also {
                        it.setRenderingHints(renderingHints)
                        it.drawImage(cropped, 0, 0, CONTENT, CONTENT, null)
                        it.dispose()
                    }
                },
                shape.bounds2D,
            )
            fill(shape)
            dispose()
        }
        return icon
    }

    /** @param file null for the one of the app */
    fun use(file: File?) {
        try {
            if (Taskbar.isTaskbarSupported() && Taskbar.getTaskbar().isSupported(Taskbar.Feature.ICON_IMAGE)) {
                Taskbar.getTaskbar().iconImage = file?.let { MacImages.decode(it.readBytes()) }
            }
            useInFinder(file)
        } catch (e: Exception) {
            Log.w("AniZero", "Failed to change the icon", e)
        }
    }

    private fun useInFinder(file: File?) {
        if (!MacDirs.isMac) return
        val program = ProcessHandle.current().info().command().orElse(null) ?: return
        val app = generateSequence(File(program)) { it.parentFile }.find { it.name.endsWith(".app") } ?: return
        ObjC.pool {
            val image = file?.let {
                ObjC.pointer(
                    ObjC.pointer(ObjC.cls("NSImage"), "alloc"),
                    "initWithContentsOfFile:",
                    ObjC.string(it.path),
                )
            }
            val workspace = ObjC.pointer(ObjC.cls("NSWorkspace"), "sharedWorkspace")
            ObjC.int(workspace, "setIcon:forFile:options:", image, ObjC.string(app.path), 0L)
        }
    }
}

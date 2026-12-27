package app.anizero.mac

import android.util.Log
import java.lang.reflect.Proxy
import javax.swing.JComponent

/** The gesture with two fingers that makes things larger. Java only has it on a Mac, so it's found by name. */
object MacGestures {
    fun listen(component: JComponent, onZoom: (factor: Float) -> Unit) {
        if (!MacDirs.isMac) return
        try {
            val listener = Class.forName("com.apple.eawt.event.MagnificationListener")
            val proxy = Proxy.newProxyInstance(listener.classLoader, arrayOf(listener)) { proxy, method, arguments ->
                when (method.name) {
                    "magnify" -> {
                        val change = arguments[0].javaClass.getMethod("getMagnification").invoke(arguments[0]) as Double
                        onZoom((1 + change).toFloat())
                        null
                    }
                    "equals" -> proxy === arguments[0]
                    "hashCode" -> System.identityHashCode(proxy)
                    else -> null
                }
            }
            Class.forName("com.apple.eawt.event.GestureUtilities")
                .getMethod(
                    "addGestureListenerTo",
                    JComponent::class.java,
                    Class.forName("com.apple.eawt.event.GestureListener"),
                )
                .invoke(null, component, proxy)
        } catch (e: Exception) {
            Log.w("AniZero", "The trackpad can't be used to zoom", e)
        }
    }
}

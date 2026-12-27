package androidx.compose.ui.tooling.preview

/* Previews are for the editor and never part of the app. */

@Repeatable
annotation class Preview(
    val name: String = "",
    val group: String = "",
    val widthDp: Int = -1,
    val heightDp: Int = -1,
    val locale: String = "",
    val showBackground: Boolean = false,
    val backgroundColor: Long = 0,
    val uiMode: Int = 0,
    val device: String = "",
    val showSystemUi: Boolean = false,
    val fontScale: Float = 1f,
)

annotation class PreviewLightDark

annotation class PreviewParameter(val provider: kotlin.reflect.KClass<out PreviewParameterProvider<*>>, val limit: Int = 0)

interface PreviewParameterProvider<T> {
    val values: Sequence<T>
    val count: Int get() = values.count()
}

object Devices {
    const val TABLET = ""
    const val DESKTOP = ""
    const val PHONE = ""
    const val DEFAULT = ""
    const val PIXEL_7 = ""
}

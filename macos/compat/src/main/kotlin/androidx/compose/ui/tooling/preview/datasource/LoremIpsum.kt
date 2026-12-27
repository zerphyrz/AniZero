package androidx.compose.ui.tooling.preview.datasource

import androidx.compose.ui.tooling.preview.PreviewParameterProvider

class LoremIpsum(private val words: Int = 10) : PreviewParameterProvider<String> {
    override val values get() = sequenceOf(List(words) { "lorem" }.joinToString(" "))
}

package eu.kanade.presentation.more.settings.widget

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.dp
import eu.kanade.domain.ui.model.AppTheme
import eu.kanade.presentation.theme.TachiyomiTheme
import tachiyomi.i18n.MR
import tachiyomi.i18n.aniyomi.AYMR
import tachiyomi.presentation.core.components.BaseSliderItem
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource
import kotlin.math.roundToInt

/**
 * Lets the user pick the color that [AppTheme.CUSTOM] is generated from.
 */
@Composable
fun CustomThemeColorDialog(
    initialColor: Int,
    amoled: Boolean,
    onDismissRequest: () -> Unit,
    onConfirm: (Int) -> Unit,
) {
    val initialHsv = FloatArray(3).also { android.graphics.Color.colorToHSV(initialColor, it) }
    // Hue and saturation are kept on their own as they'd get lost on black and gray
    var hue by rememberSaveable { mutableIntStateOf(initialHsv[0].roundToInt()) }
    var saturation by rememberSaveable { mutableIntStateOf((initialHsv[1] * 100).roundToInt()) }
    var brightness by rememberSaveable { mutableIntStateOf((initialHsv[2] * 100).roundToInt()) }
    var color by rememberSaveable { mutableIntStateOf(initialColor) }
    var hex by rememberSaveable { mutableStateOf(initialColor.toHexColor()) }

    fun onSliderChange() {
        color = android.graphics.Color.HSVToColor(
            floatArrayOf(hue.toFloat(), saturation / 100f, brightness / 100f),
        )
        hex = color.toHexColor()
    }

    fun selectColor(newColor: Int) {
        val hsv = FloatArray(3).also { android.graphics.Color.colorToHSV(newColor, it) }
        hue = hsv[0].roundToInt()
        saturation = (hsv[1] * 100).roundToInt()
        brightness = (hsv[2] * 100).roundToInt()
        color = newColor
    }

    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(AYMR.strings.pref_custom_theme_color)) },
        text = {
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(modifier = Modifier.width(114.dp)) {
                    TachiyomiTheme(
                        appTheme = AppTheme.CUSTOM,
                        amoled = amoled,
                        customColor = color,
                    ) {
                        AppThemePreviewItem(selected = true, onClick = {})
                    }
                }

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                    verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
                ) {
                    PresetColors.forEach { preset ->
                        Box(
                            modifier = Modifier
                                .size(36.dp)
                                .clip(CircleShape)
                                .background(Color(preset))
                                .border(
                                    width = if (preset == color) 3.dp else 1.dp,
                                    color = if (preset == color) {
                                        MaterialTheme.colorScheme.onSurface
                                    } else {
                                        MaterialTheme.colorScheme.outlineVariant
                                    },
                                    shape = CircleShape,
                                )
                                .clickable {
                                    selectColor(preset)
                                    hex = preset.toHexColor()
                                },
                        )
                    }
                }

                OutlinedTextField(
                    modifier = Modifier.fillMaxWidth(),
                    value = hex,
                    onValueChange = { input ->
                        hex = input.take(MAX_HEX_LENGTH)
                        hex.parseHexColor()?.let(::selectColor)
                    },
                    label = { Text(text = stringResource(AYMR.strings.custom_theme_color_hex)) },
                    isError = hex.parseHexColor() == null,
                    singleLine = true,
                )

                BaseSliderItem(
                    value = hue,
                    valueRange = 0..360,
                    steps = 0,
                    label = stringResource(AYMR.strings.custom_theme_color_hue),
                    onChange = {
                        hue = it
                        onSliderChange()
                    },
                )
                BaseSliderItem(
                    value = saturation,
                    valueRange = 0..100,
                    steps = 0,
                    label = stringResource(AYMR.strings.custom_theme_color_saturation),
                    onChange = {
                        saturation = it
                        onSliderChange()
                    },
                )
                BaseSliderItem(
                    value = brightness,
                    valueRange = 0..100,
                    steps = 0,
                    label = stringResource(AYMR.strings.custom_theme_color_brightness),
                    onChange = {
                        brightness = it
                        onSliderChange()
                    },
                )
            }
        },
        confirmButton = {
            TextButton(
                enabled = hex.parseHexColor() != null,
                onClick = { onConfirm(color) },
            ) {
                Text(text = stringResource(MR.strings.action_apply))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(MR.strings.action_cancel))
            }
        },
    )
}

fun Int.toHexColor(): String = "#%06X".format(this and 0xFFFFFF)

private fun String.parseHexColor(): Int? {
    val digits = trim().removePrefix("#")
    if (digits.length != 6 || digits.any { !it.isLetterOrDigit() }) return null
    return digits.toIntOrNull(16)?.let { Color(0xFF000000 or it.toLong()).toArgb() }
}

private const val MAX_HEX_LENGTH = 7

private val PresetColors = listOf(
    0xFF7C5CFF,
    0xFF3F51B5,
    0xFF2196F3,
    0xFF00BCD4,
    0xFF009688,
    0xFF4CAF50,
    0xFFCDDC39,
    0xFFFFC107,
    0xFFFF5722,
    0xFFF44336,
    0xFFFF5C8A,
    0xFF9C27B0,
)
    .map { it.toInt() }

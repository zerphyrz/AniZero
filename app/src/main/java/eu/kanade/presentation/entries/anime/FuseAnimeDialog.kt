package eu.kanade.presentation.entries.anime

import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import dev.icerock.moko.resources.StringResource
import tachiyomi.i18n.MR
import tachiyomi.i18n.aniyomi.AYMR
import tachiyomi.presentation.core.i18n.stringResource

@Composable
fun FuseAnimeDialog(
    count: Int,
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit,
) {
    FuseDialog(
        title = AYMR.strings.action_fuse,
        text = stringResource(AYMR.strings.fuse_confirm, count),
        onDismissRequest = onDismissRequest,
        onConfirm = onConfirm,
    )
}

@Composable
fun UnfuseAnimeDialog(
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit,
) {
    FuseDialog(
        title = AYMR.strings.action_unfuse,
        text = stringResource(AYMR.strings.unfuse_confirm),
        onDismissRequest = onDismissRequest,
        onConfirm = onConfirm,
    )
}

@Composable
private fun FuseDialog(
    title: StringResource,
    text: String,
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(title)) },
        text = { Text(text = text) },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismissRequest()
                    onConfirm()
                },
            ) {
                Text(text = stringResource(title))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(MR.strings.action_cancel))
            }
        },
    )
}

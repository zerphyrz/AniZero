package eu.kanade.presentation.entries.components

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import eu.kanade.domain.custominfo.UpdateInfoOptions
import eu.kanade.domain.custominfo.UpdateInfoResult
import eu.kanade.presentation.util.formattedMessage
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.i18n.stringResource
import tachiyomi.core.common.util.lang.withIOContext
import tachiyomi.core.common.util.system.logcat
import tachiyomi.i18n.MR
import tachiyomi.i18n.aniyomi.AYMR
import tachiyomi.presentation.core.components.LabeledCheckbox
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

/**
 * Asks what to copy from an entry of another source.
 *
 * @param onUpdate copies the chosen info.
 * @param onUpdated called when [onUpdate] is done.
 */
@Composable
fun UpdateInfoDialog(
    isManga: Boolean,
    onDismissRequest: () -> Unit,
    onClickTitle: () -> Unit,
    onUpdate: suspend (UpdateInfoOptions) -> UpdateInfoResult,
    onUpdated: () -> Unit,
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var title by rememberSaveable { mutableStateOf(true) }
    var items by rememberSaveable { mutableStateOf(true) }
    var categories by rememberSaveable { mutableStateOf(true) }
    var cover by rememberSaveable { mutableStateOf(true) }
    var description by rememberSaveable { mutableStateOf(true) }
    val options = UpdateInfoOptions(title, items, categories, cover, description)

    var isUpdating by remember { mutableStateOf(false) }

    AlertDialog(
        // Closing it would stop the update
        onDismissRequest = { if (!isUpdating) onDismissRequest() },
        title = {
            Text(text = stringResource(MR.strings.migration_dialog_what_to_include))
        },
        text = {
            if (isUpdating) {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    CircularProgressIndicator()
                    Text(text = stringResource(AYMR.strings.update_info_in_progress))
                }
                return@AlertDialog
            }
            Column(
                modifier = Modifier.verticalScroll(rememberScrollState()),
            ) {
                LabeledCheckbox(
                    label = stringResource(MR.strings.title),
                    checked = title,
                    onCheckedChange = { title = it },
                )
                LabeledCheckbox(
                    label = stringResource(
                        if (isManga) AYMR.strings.update_info_chapter_names else AYMR.strings.update_info_episode_names,
                    ),
                    checked = items,
                    onCheckedChange = { items = it },
                )
                LabeledCheckbox(
                    label = stringResource(AYMR.strings.update_info_categories),
                    checked = categories,
                    onCheckedChange = { categories = it },
                )
                LabeledCheckbox(
                    label = stringResource(AYMR.strings.update_info_cover),
                    checked = cover,
                    onCheckedChange = { cover = it },
                )
                LabeledCheckbox(
                    label = stringResource(AYMR.strings.update_info_description),
                    checked = description,
                    onCheckedChange = { description = it },
                )
                Text(
                    text = stringResource(AYMR.strings.update_info_hint),
                    modifier = Modifier.padding(top = MaterialTheme.padding.small),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        },
        confirmButton = {
            if (isUpdating) return@AlertDialog
            Row(horizontalArrangement = Arrangement.spacedBy(MaterialTheme.padding.extraSmall)) {
                TextButton(
                    onClick = {
                        onDismissRequest()
                        onClickTitle()
                    },
                ) {
                    Text(
                        text = stringResource(
                            if (isManga) AYMR.strings.action_show_manga else AYMR.strings.action_show_anime,
                        ),
                    )
                }

                Spacer(modifier = Modifier.weight(1f))

                TextButton(
                    enabled = !options.isEmpty,
                    onClick = {
                        isUpdating = true
                        scope.launch {
                            try {
                                val result = withIOContext { onUpdate(options) }
                                val message = when {
                                    result.coverError != null -> context.stringResource(
                                        AYMR.strings.update_info_cover_failed,
                                        with(context) { result.coverError.formattedMessage },
                                    )
                                    options.items && result.totalItems > 0 -> context.stringResource(
                                        if (isManga) {
                                            AYMR.strings.update_info_done_chapters
                                        } else {
                                            AYMR.strings.update_info_done_episodes
                                        },
                                        result.matchedItems,
                                        result.totalItems,
                                    )
                                    else -> context.stringResource(AYMR.strings.update_info_done)
                                }
                                context.toast(message)
                                onDismissRequest()
                                onUpdated()
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                logcat(LogPriority.ERROR, e) { "Failed to update the info" }
                                isUpdating = false
                                context.toast(with(context) { e.formattedMessage })
                            }
                        }
                    },
                ) {
                    Text(text = stringResource(AYMR.strings.action_update_info))
                }
            }
        },
    )
}

@Composable
fun ResetInfoDialog(
    onDismissRequest: () -> Unit,
    onConfirm: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = onDismissRequest,
        title = { Text(text = stringResource(AYMR.strings.action_reset_info)) },
        text = { Text(text = stringResource(AYMR.strings.reset_info_confirm)) },
        confirmButton = {
            TextButton(
                onClick = {
                    onDismissRequest()
                    onConfirm()
                },
            ) {
                Text(text = stringResource(MR.strings.action_ok))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismissRequest) {
                Text(text = stringResource(MR.strings.action_cancel))
            }
        },
    )
}

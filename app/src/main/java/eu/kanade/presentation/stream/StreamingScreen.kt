package eu.kanade.presentation.stream

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Apps
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Lan
import androidx.compose.material.icons.outlined.LightMode
import androidx.compose.material.icons.outlined.PowerSettingsNew
import androidx.compose.material.icons.outlined.WifiTethering
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.more.settings.widget.PreferenceGroupHeader
import eu.kanade.presentation.more.settings.widget.SwitchPreferenceWidget
import eu.kanade.presentation.more.settings.widget.TextPreferenceWidget
import eu.kanade.tachiyomi.data.stream.FoundStreamDevice
import eu.kanade.tachiyomi.data.stream.StreamDevice
import eu.kanade.tachiyomi.data.stream.StreamHotspot
import eu.kanade.tachiyomi.data.stream.StreamShareService
import eu.kanade.tachiyomi.ui.stream.StreamingScreenModel
import eu.kanade.tachiyomi.ui.stream.StreamingScreenModel.Dialog
import eu.kanade.tachiyomi.util.system.DedicatedDevice
import tachiyomi.i18n.MR
import tachiyomi.i18n.aniyomi.AYMR
import tachiyomi.presentation.core.components.ScrollbarLazyColumn
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.components.material.padding
import tachiyomi.presentation.core.i18n.stringResource

private const val PIN_LENGTH = 4

@Composable
fun StreamingScreen(
    state: StreamingScreenModel.State,
    share: StreamShareService.State,
    navigateUp: (() -> Unit)?,
    onShareChange: (Boolean) -> Unit,
    onNewPin: () -> Unit,
    onAddFolder: () -> Unit,
    onRemoveFolder: (String) -> Unit,
    onHotspotChange: (Boolean) -> Unit,
    onOpenHotspotSettings: () -> Unit,
    onAlwaysOnChange: (Boolean) -> Unit,
    onStayAwakeChange: (Boolean) -> Unit,
    onHomeChange: (Boolean) -> Unit,
    onShowApps: () -> Unit,
    onOpenDevice: (StreamDevice) -> Unit,
    onAddDevice: (FoundStreamDevice) -> Unit,
    onForgetDevice: (StreamDevice) -> Unit,
    onEnterAddress: () -> Unit,
) {
    Scaffold(
        topBar = {
            AppBar(
                title = stringResource(AYMR.strings.label_streaming),
                navigateUp = navigateUp,
                scrollBehavior = it,
            )
        },
    ) { contentPadding ->
        ScrollbarLazyColumn(contentPadding = contentPadding) {
            item(key = "watch") { PreferenceGroupHeader(stringResource(AYMR.strings.stream_watch)) }
            val found = state.found.orEmpty()
            items(state.known, key = { "known-${it.id}" }) { device ->
                val isAvailable = found.any { it.info.id == device.id }
                TextPreferenceWidget(
                    title = device.name,
                    subtitle = when {
                        isAvailable -> stringResource(AYMR.strings.stream_device_available)
                        state.found == null -> stringResource(AYMR.strings.stream_searching)
                        else -> stringResource(AYMR.strings.stream_device_offline)
                    },
                    icon = Icons.Outlined.Devices,
                    iconTint = if (isAvailable) {
                        MaterialTheme.colorScheme.primary
                    } else {
                        MaterialTheme.colorScheme.outline
                    },
                    widget = {
                        IconButton(onClick = { onForgetDevice(device) }) {
                            Icon(Icons.Outlined.Close, stringResource(AYMR.strings.stream_forget_device))
                        }
                    },
                    onPreferenceClick = { onOpenDevice(device) },
                )
            }
            val new = found.filter { device -> state.known.none { it.id == device.info.id } }
            items(new, key = { "new-${it.info.id}" }) { device ->
                TextPreferenceWidget(
                    title = device.info.name,
                    subtitle = stringResource(AYMR.strings.stream_device_pair),
                    icon = Icons.Outlined.Devices,
                    onPreferenceClick = { onAddDevice(device) },
                )
            }
            if (found.isEmpty()) {
                // The other device is the one that looks while this one shares
                val isHardToFind = state.isHardToFind && !share.isOn
                item(key = "searching") {
                    TextPreferenceWidget(
                        title = stringResource(
                            if (isHardToFind) AYMR.strings.stream_not_found else AYMR.strings.stream_searching,
                        ),
                        subtitle = stringResource(
                            if (isHardToFind) {
                                AYMR.strings.stream_not_found_summary
                            } else {
                                AYMR.strings.stream_searching_summary
                            },
                        ),
                        icon = Icons.Outlined.Cast,
                    )
                }
            }
            item(key = "address") {
                TextPreferenceWidget(
                    title = stringResource(AYMR.strings.stream_enter_address),
                    icon = Icons.Outlined.Lan,
                    onPreferenceClick = onEnterAddress,
                )
            }

            item(key = "divider") { HorizontalDivider(Modifier.padding(vertical = MaterialTheme.padding.small)) }

            item(key = "share") {
                SwitchPreferenceWidget(
                    title = stringResource(AYMR.strings.stream_share),
                    subtitle = if (share.hasFailed && !share.isOn) {
                        stringResource(AYMR.strings.stream_share_failed)
                    } else {
                        stringResource(AYMR.strings.stream_share_summary)
                    },
                    icon = Icons.Outlined.Cast,
                    checked = share.isOn,
                    onCheckedChanged = onShareChange,
                )
            }
            if (share.isOn) {
                item(key = "status") { ShareStatus(share, onNewPin) }
            }

            item(key = "folders") { PreferenceGroupHeader(stringResource(AYMR.strings.stream_folders)) }
            items(state.folders, key = { it.uri }) { folder ->
                TextPreferenceWidget(
                    title = folder.path,
                    icon = Icons.Outlined.Folder,
                    widget = {
                        IconButton(onClick = { onRemoveFolder(folder.uri) }) {
                            Icon(Icons.Outlined.Close, stringResource(AYMR.strings.stream_remove_folder))
                        }
                    },
                )
            }
            item(key = "add-folder") {
                TextPreferenceWidget(
                    title = stringResource(AYMR.strings.stream_add_folder),
                    subtitle = stringResource(AYMR.strings.stream_folders_default),
                    icon = Icons.Outlined.Add,
                    onPreferenceClick = onAddFolder,
                )
            }

            item(key = "hotspot") {
                val isOn = share.hotspot is StreamHotspot.State.On || share.hotspot is StreamHotspot.State.Starting
                SwitchPreferenceWidget(
                    title = stringResource(AYMR.strings.stream_hotspot),
                    subtitle = when (share.hotspot) {
                        StreamHotspot.State.Starting -> stringResource(AYMR.strings.stream_hotspot_starting)
                        StreamHotspot.State.Failed -> stringResource(AYMR.strings.stream_hotspot_failed)
                        else -> stringResource(AYMR.strings.stream_hotspot_summary)
                    },
                    icon = Icons.Outlined.WifiTethering,
                    checked = isOn,
                    onCheckedChanged = onHotspotChange,
                )
            }
            when (val hotspot = share.hotspot) {
                is StreamHotspot.State.On -> item(key = "hotspot-code") { HotspotCode(hotspot) }
                StreamHotspot.State.Failed -> item(key = "hotspot-settings") {
                    TextButton(
                        onClick = onOpenHotspotSettings,
                        modifier = Modifier.padding(horizontal = MaterialTheme.padding.small),
                    ) {
                        Text(stringResource(AYMR.strings.stream_hotspot_settings))
                    }
                }
                else -> {}
            }

            item(key = "dedicated") { PreferenceGroupHeader(stringResource(AYMR.strings.stream_dedicated)) }
            item(key = "always-on") {
                SwitchPreferenceWidget(
                    title = stringResource(AYMR.strings.stream_always_on),
                    subtitle = stringResource(AYMR.strings.stream_always_on_summary),
                    icon = Icons.Outlined.PowerSettingsNew,
                    checked = state.isAlwaysOn,
                    onCheckedChanged = onAlwaysOnChange,
                )
            }
            if (state.isAlwaysOn) {
                item(key = "stay-awake") {
                    SwitchPreferenceWidget(
                        title = stringResource(AYMR.strings.stream_stay_awake),
                        subtitle = stringResource(AYMR.strings.stream_stay_awake_summary),
                        icon = Icons.Outlined.LightMode,
                        checked = state.isStayingAwake,
                        onCheckedChanged = onStayAwakeChange,
                    )
                }
            }
            item(key = "home") {
                SwitchPreferenceWidget(
                    title = stringResource(AYMR.strings.stream_home),
                    subtitle = stringResource(AYMR.strings.stream_home_summary),
                    icon = Icons.Outlined.Home,
                    checked = state.canBeHome,
                    onCheckedChanged = onHomeChange,
                )
            }
            if (state.canBeHome) {
                item(key = "apps") {
                    TextPreferenceWidget(
                        title = stringResource(AYMR.strings.stream_open_app),
                        icon = Icons.Outlined.Apps,
                        onPreferenceClick = onShowApps,
                    )
                }
            }
        }
    }
}

@Composable
private fun ShareStatus(share: StreamShareService.State, onNewPin: () -> Unit) {
    val library = share.library
    Column(
        modifier = Modifier
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small)
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.large)
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
            .padding(MaterialTheme.padding.medium),
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(AYMR.strings.stream_pin), style = MaterialTheme.typography.labelLarge)
                SelectionContainer {
                    Text(
                        text = share.pin,
                        style = MaterialTheme.typography.displaySmall,
                        color = MaterialTheme.colorScheme.primary,
                    )
                }
            }
            TextButton(onClick = onNewPin) { Text(stringResource(AYMR.strings.stream_new_pin)) }
        }
        Text(
            text = when {
                library.isScanning && library.animes == 0 ->
                    stringResource(AYMR.strings.stream_scanning, library.animes)
                library.animes == 0 -> stringResource(AYMR.strings.stream_nothing_shared)
                else -> stringResource(AYMR.strings.stream_shared_count, library.animes, library.episodes)
            },
            style = MaterialTheme.typography.bodyMedium,
        )
        if (share.addresses.isEmpty()) {
            Text(stringResource(AYMR.strings.stream_no_network), style = MaterialTheme.typography.bodyMedium)
        } else {
            Text(stringResource(AYMR.strings.stream_browser), style = MaterialTheme.typography.bodyMedium)
            SelectionContainer {
                Text(share.addresses.joinToString("\n"), style = MaterialTheme.typography.titleMedium)
            }
        }
    }
}

@Composable
private fun HotspotCode(hotspot: StreamHotspot.State.On) {
    Column(
        modifier = Modifier
            .padding(horizontal = MaterialTheme.padding.medium, vertical = MaterialTheme.padding.small)
            .fillMaxWidth(),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.medium),
    ) {
        val code = remember(hotspot) { StreamHotspot.qrCode(StreamHotspot.qrText(hotspot.name, hotspot.password)) }
        // Always dark on light, many cameras don't see it otherwise
        Canvas(
            modifier = Modifier
                .widthIn(max = 220.dp)
                .fillMaxWidth()
                .aspectRatio(1f)
                .background(Color.White, RoundedCornerShape(12.dp))
                .padding(16.dp),
        ) {
            val module = size.width / code.width
            for (y in 0..<code.height) {
                for (x in 0..<code.width) {
                    // A bit larger, so there are no lines between them
                    if (code[x, y]) {
                        drawRect(Color.Black, Offset(x * module, y * module), Size(module + 0.5f, module + 0.5f))
                    }
                }
            }
        }
        Text(stringResource(AYMR.strings.stream_hotspot_scan), style = MaterialTheme.typography.bodyMedium)
        SelectionContainer {
            Column(Modifier.fillMaxWidth()) {
                Text("${stringResource(AYMR.strings.stream_hotspot_name)}: ${hotspot.name}")
                Text("${stringResource(AYMR.strings.stream_hotspot_password)}: ${hotspot.password}")
            }
        }
    }
}

@Composable
fun StreamingDialogs(
    dialog: Dialog?,
    onDismiss: () -> Unit,
    onAddress: (String) -> Unit,
    onPin: (FoundStreamDevice, String) -> Unit,
    onForget: (StreamDevice) -> Unit,
    onNewPin: () -> Unit,
    onOpenApp: (DedicatedDevice.App) -> Unit,
) {
    when (dialog) {
        is Dialog.Address -> InputDialog(
            title = stringResource(AYMR.strings.stream_enter_address),
            label = stringResource(AYMR.strings.stream_enter_address_hint),
            keyboardType = KeyboardType.Uri,
            isBusy = dialog.isBusy,
            error = dialog.error?.let { stringResource(it) },
            onDismiss = onDismiss,
            onConfirm = onAddress,
        )
        is Dialog.Pin -> InputDialog(
            title = dialog.device.info.name,
            label = stringResource(AYMR.strings.stream_enter_pin),
            keyboardType = KeyboardType.NumberPassword,
            maxLength = PIN_LENGTH,
            isBusy = dialog.isBusy,
            error = dialog.error?.let { stringResource(it) },
            onDismiss = onDismiss,
            onConfirm = { onPin(dialog.device, it) },
        )
        is Dialog.Forget -> ConfirmDialog(
            title = stringResource(AYMR.strings.stream_forget_device),
            text = stringResource(AYMR.strings.stream_forget_confirm, dialog.device.name),
            onDismiss = onDismiss,
            onConfirm = { onForget(dialog.device) },
        )
        Dialog.NewPin -> ConfirmDialog(
            title = stringResource(AYMR.strings.stream_new_pin),
            text = stringResource(AYMR.strings.stream_new_pin_confirm),
            onDismiss = onDismiss,
            onConfirm = onNewPin,
        )
        is Dialog.Apps -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(stringResource(AYMR.strings.stream_open_app)) },
            text = {
                ScrollbarLazyColumn {
                    items(dialog.apps, key = { it.component.flattenToString() }) { app ->
                        TextPreferenceWidget(
                            title = app.name,
                            onPreferenceClick = {
                                onOpenApp(app)
                                onDismiss()
                            },
                        )
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = onDismiss) { Text(stringResource(MR.strings.action_cancel)) }
            },
        )
        null -> {}
    }
}

@Composable
private fun ConfirmDialog(title: String, text: String, onDismiss: () -> Unit, onConfirm: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = { Text(text) },
        confirmButton = {
            TextButton(
                onClick = {
                    onConfirm()
                    onDismiss()
                },
            ) {
                Text(stringResource(MR.strings.action_ok))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(MR.strings.action_cancel)) } },
    )
}

@Composable
private fun InputDialog(
    title: String,
    label: String,
    keyboardType: KeyboardType,
    isBusy: Boolean,
    error: String?,
    onDismiss: () -> Unit,
    onConfirm: (String) -> Unit,
    maxLength: Int = 100,
) {
    var input by remember { mutableStateOf("") }
    val focusRequester = remember { FocusRequester() }
    val canConfirm = !isBusy && input.isNotBlank() && (maxLength != PIN_LENGTH || input.length == maxLength)
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(title) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(MaterialTheme.padding.small)) {
                Text(label)
                OutlinedTextField(
                    value = input,
                    onValueChange = { input = it.take(maxLength) },
                    modifier = Modifier
                        .fillMaxWidth()
                        .focusRequester(focusRequester),
                    // Not disabled, it would lose the focus
                    readOnly = isBusy,
                    isError = error != null,
                    supportingText = error?.let { { Text(it) } },
                    singleLine = true,
                    keyboardOptions = KeyboardOptions(keyboardType = keyboardType, imeAction = ImeAction.Go),
                    keyboardActions = KeyboardActions(onGo = { if (canConfirm) onConfirm(input) }),
                )
            }
        },
        confirmButton = {
            TextButton(onClick = { onConfirm(input) }, enabled = canConfirm) {
                Text(stringResource(AYMR.strings.stream_connect))
            }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(MR.strings.action_cancel)) } },
    )
    LaunchedEffect(Unit) { focusRequester.requestFocus() }
    LaunchedEffect(isBusy) {
        // A wrong PIN is entered again, not corrected
        if (!isBusy && error != null && maxLength == PIN_LENGTH) input = ""
    }
}

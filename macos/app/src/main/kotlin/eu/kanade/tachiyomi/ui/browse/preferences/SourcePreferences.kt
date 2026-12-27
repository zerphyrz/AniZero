package eu.kanade.tachiyomi.ui.browse.preferences

import android.content.SharedPreferences
import android.text.InputType
import android.text.SpannableStringBuilder
import android.widget.EditText
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.unit.dp
import androidx.preference.CheckBoxPreference
import androidx.preference.DialogPreference
import androidx.preference.EditTextPreference
import androidx.preference.ListPreference
import androidx.preference.MultiSelectListPreference
import androidx.preference.Preference
import androidx.preference.PreferenceGroup
import androidx.preference.PreferenceManager
import androidx.preference.PreferenceScreen
import androidx.preference.TwoStatePreference
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.components.AppBar
import eu.kanade.tachiyomi.data.preference.SharedPreferencesDataStore
import eu.kanade.tachiyomi.util.system.toast
import logcat.LogPriority
import logcat.logcat
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

/** The settings that an extension makes with Android's preferences. */
@Composable
fun SourcePreferences(title: String, preferences: SharedPreferences?, setUp: (PreferenceScreen) -> Unit) {
    val context = LocalContext.current
    val navigator = LocalNavigator.currentOrThrow
    val screen = remember {
        val manager = PreferenceManager(context)
        preferences?.let { manager.preferenceDataStore = SharedPreferencesDataStore(it) }
        manager.createPreferenceScreen(context).also {
            try {
                setUp(it)
            } catch (e: Throwable) {
                logcat("SourcePreferences", LogPriority.ERROR) { "Failed to show the settings of $title: $e" }
                context.toast(e.message ?: e.toString())
            }
        }
    }
    var dialog by remember { mutableStateOf<DialogPreference?>(null) }

    Scaffold(
        topBar = { AppBar(title = title, navigateUp = navigator::pop, scrollBehavior = it) },
    ) { contentPadding ->
        LazyColumn(Modifier.fillMaxSize(), contentPadding = contentPadding) {
            items(screen.flat()) { preference -> PreferenceRow(preference) { dialog = it } }
        }
    }
    dialog?.let { PreferenceDialog(it) { dialog = null } }
}

private fun PreferenceGroup.flat(): List<Preference> = List(preferenceCount, ::getPreference).flatMap {
    if (it is PreferenceGroup) listOf(it) + it.flat() else listOf(it)
}

@Composable
private fun PreferenceRow(preference: Preference, onOpen: (DialogPreference) -> Unit) {
    // Preferences can change each other
    var version by remember(preference) { mutableIntStateOf(0) }
    remember(preference) { preference.onChanged = Runnable { version++ } }
    @Suppress("UNUSED_EXPRESSION")
    version
    if (!preference.isVisible) return

    if (preference is PreferenceGroup) {
        preference.title?.let {
            Text(
                text = it.toString(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.secondary,
                modifier = Modifier.padding(start = 16.dp, end = 16.dp, top = 24.dp, bottom = 8.dp),
            )
        }
        return
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(enabled = preference.isEnabled) {
                if (preference.onPreferenceClickListener?.onPreferenceClick(preference) == true) return@clickable
                when (preference) {
                    is TwoStatePreference -> {
                        val new = !preference.isChecked
                        if (preference.callChangeListener(new)) preference.isChecked = new
                    }
                    is DialogPreference -> onOpen(preference)
                }
            }
            .alpha(if (preference.isEnabled) 1f else 0.38f)
            .padding(horizontal = 16.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(preference.title?.toString().orEmpty(), style = MaterialTheme.typography.titleLarge)
            preference.summary?.toString()?.takeIf(String::isNotBlank)?.let {
                Text(
                    text = it,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
            }
        }
        if (preference is TwoStatePreference) {
            val modifier = Modifier.padding(start = 16.dp)
            if (preference is CheckBoxPreference) {
                Checkbox(preference.isChecked, null, modifier)
            } else {
                Switch(preference.isChecked, null, modifier)
            }
        }
    }
}

@Composable
private fun PreferenceDialog(preference: DialogPreference, onDismiss: () -> Unit) {
    val title = (preference.dialogTitle?.takeIf { it.isNotEmpty() } ?: preference.title)?.toString().orEmpty()
    when (preference) {
        is ListPreference -> AlertDialog(
            onDismissRequest = onDismiss,
            title = { Text(title) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    preference.entries.orEmpty().forEachIndexed { index, entry ->
                        val value = preference.entryValues[index].toString()
                        Choice(
                            text = entry.toString(),
                            onClick = {
                                if (preference.callChangeListener(value)) preference.value = value
                                onDismiss()
                            },
                        ) { RadioButton(value == preference.value, null) }
                    }
                }
            },
            confirmButton = { Cancel(onDismiss) },
        )
        is MultiSelectListPreference -> {
            var selected by remember { mutableStateOf(preference.values.orEmpty().toSet()) }
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(title) },
                text = {
                    Column(Modifier.verticalScroll(rememberScrollState())) {
                        preference.entries.orEmpty().forEachIndexed { index, entry ->
                            val value = preference.entryValues[index].toString()
                            Choice(
                                text = entry.toString(),
                                onClick = { selected = if (value in selected) selected - value else selected + value },
                            ) { Checkbox(value in selected, null) }
                        }
                    }
                },
                confirmButton = {
                    Confirm {
                        if (preference.callChangeListener(selected)) preference.values = selected
                        onDismiss()
                    }
                },
                dismissButton = { Cancel(onDismiss) },
            )
        }
        is EditTextPreference -> {
            val context = LocalContext.current
            // Extensions say with this how the text is entered
            val view = remember {
                EditText(context).also { view ->
                    view.setText(preference.text.orEmpty())
                    runCatching { preference.bindListener?.onBindEditText(view) }
                }
            }
            var field by remember {
                val text = preference.text.orEmpty()
                mutableStateOf(TextFieldValue(text, TextRange(text.length)))
            }
            val text = field.text
            val focus = remember { FocusRequester() }
            LaunchedEffect(Unit) { focus.requestFocus() }
            var error by remember { mutableStateOf<String?>(null) }
            var isAccepted by remember { mutableStateOf(true) }
            val isPassword = view.inputType and InputType.TYPE_MASK_VARIATION == InputType.TYPE_TEXT_VARIATION_PASSWORD
            val isNumber = view.inputType and InputType.TYPE_MASK_CLASS == InputType.TYPE_CLASS_NUMBER
            AlertDialog(
                onDismissRequest = onDismiss,
                title = { Text(title) },
                text = {
                    Column {
                        preference.dialogMessage?.let { Text(it.toString(), Modifier.padding(bottom = 16.dp)) }
                        OutlinedTextField(
                            value = field,
                            onValueChange = { value ->
                                val new = value.text
                                if (isNumber && new.any { !it.isDigit() && it !in "-." }) return@OutlinedTextField
                                val isChanged = new != text
                                field = value
                                if (!isChanged) return@OutlinedTextField
                                view.setText(new)
                                // Sets the error when it isn't valid
                                view.error = null
                                runCatching { view.watcher?.afterTextChanged(SpannableStringBuilder(new)) }
                                error = view.error?.toString()
                                isAccepted = view.isAccepted
                            },
                            isError = error != null,
                            supportingText = error?.let { { Text(it) } },
                            placeholder = { Text(view.hint?.toString().orEmpty()) },
                            visualTransformation = if (isPassword) {
                                PasswordVisualTransformation()
                            } else {
                                VisualTransformation.None
                            },
                            keyboardOptions = KeyboardOptions(
                                keyboardType = if (isPassword) KeyboardType.Password else KeyboardType.Text,
                            ),
                            modifier = Modifier.fillMaxWidth().focusRequester(focus),
                        )
                    }
                },
                confirmButton = {
                    Confirm(isAccepted) {
                        if (preference.callChangeListener(text)) preference.text = text
                        onDismiss()
                    }
                },
                dismissButton = { Cancel(onDismiss) },
            )
        }
    }
}

@Composable
private fun Choice(text: String, onClick: () -> Unit, control: @Composable () -> Unit) {
    Row(
        modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        control()
        Text(text, Modifier.padding(start = 16.dp))
    }
}

@Composable
private fun Confirm(isEnabled: Boolean = true, onClick: () -> Unit) =
    TextButton(onClick, enabled = isEnabled) { Text(stringResource(MR.strings.action_ok)) }

@Composable
private fun Cancel(onClick: () -> Unit) = TextButton(onClick) { Text(stringResource(MR.strings.action_cancel)) }

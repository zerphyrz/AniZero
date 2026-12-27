package eu.kanade.presentation.more.settings.screen.debug

import androidx.compose.runtime.Composable
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.more.settings.Preference
import eu.kanade.presentation.more.settings.PreferenceScaffold
import eu.kanade.presentation.more.settings.screen.about.AboutScreen
import eu.kanade.presentation.util.Screen
import kotlinx.collections.immutable.persistentListOf
import tachiyomi.i18n.MR

class DebugInfoScreen : Screen() {

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        PreferenceScaffold(
            titleRes = MR.strings.pref_debug_info,
            onBackPressed = navigator::pop,
            itemsProvider = {
                listOf(
                    Preference.PreferenceItem.TextPreference(
                        title = WorkerInfoScreen.TITLE,
                        onClick = { navigator.push(WorkerInfoScreen()) },
                    ),
                    Preference.PreferenceItem.TextPreference(
                        title = BackupSchemaScreen.TITLE,
                        onClick = { navigator.push(BackupSchemaScreen()) },
                    ),
                    getAppInfoGroup(),
                    getDeviceInfoGroup(),
                )
            },
        )
    }

    @Composable
    private fun getAppInfoGroup() = group(
        "App info",
        "Version" to AboutScreen.getVersionName(false),
        "Build time" to AboutScreen.getFormattedBuildTime(),
    )

    private fun getDeviceInfoGroup(): Preference.PreferenceGroup {
        val memory = Runtime.getRuntime()
        return group(
            "Device info",
            "System" to "${System.getProperty("os.name")} ${System.getProperty("os.version")}",
            "Processor" to System.getProperty("os.arch"),
            "Java" to System.getProperty("java.version"),
            "Memory" to "${(memory.totalMemory() - memory.freeMemory()) shr 20} / ${memory.maxMemory() shr 20} MB",
        )
    }

    private fun group(title: String, vararg items: Pair<String, String>) = Preference.PreferenceGroup(
        title = title,
        preferenceItems = persistentListOf<Preference.PreferenceItem<out Any>>().addAll(
            items.map { (name, value) -> Preference.PreferenceItem.TextPreference(title = name, subtitle = value) },
        ),
    )
}

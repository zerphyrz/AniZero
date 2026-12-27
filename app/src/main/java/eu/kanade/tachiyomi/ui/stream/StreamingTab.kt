package eu.kanade.tachiyomi.ui.stream

import android.content.ActivityNotFoundException
import android.content.Intent
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Cast
import androidx.compose.material.icons.outlined.Cast
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.repeatOnLifecycle
import cafe.adriel.voyager.core.model.rememberScreenModel
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import cafe.adriel.voyager.navigator.tab.LocalTabNavigator
import cafe.adriel.voyager.navigator.tab.TabOptions
import eu.kanade.domain.ui.model.NavStyle
import eu.kanade.presentation.stream.StreamingDialogs
import eu.kanade.presentation.stream.StreamingScreen
import eu.kanade.presentation.util.Tab
import eu.kanade.tachiyomi.data.stream.StreamHotspot
import eu.kanade.tachiyomi.data.stream.StreamShareService
import eu.kanade.tachiyomi.ui.browse.anime.source.browse.BrowseAnimeSourceScreen
import eu.kanade.tachiyomi.ui.home.HomeScreen
import eu.kanade.tachiyomi.ui.main.MainActivity
import eu.kanade.tachiyomi.util.system.DedicatedDevice
import eu.kanade.tachiyomi.util.system.disableBatteryOptimization
import eu.kanade.tachiyomi.util.system.toast
import kotlinx.coroutines.launch
import tachiyomi.domain.source.anime.interactor.GetRemoteAnime
import tachiyomi.i18n.MR
import tachiyomi.i18n.aniyomi.AYMR
import tachiyomi.presentation.core.i18n.stringResource

/** Shares the anime of this device, and shows the devices that share theirs. */
data object StreamingTab : Tab {

    override val options: TabOptions
        @Composable
        get() {
            val isSelected = LocalTabNavigator.current.current.key == key
            return TabOptions(
                index = 2u,
                title = stringResource(AYMR.strings.label_streaming),
                icon = rememberVectorPainter(if (isSelected) Icons.Filled.Cast else Icons.Outlined.Cast),
            )
        }

    @Composable
    override fun Content() {
        val context = LocalContext.current
        val navigator = LocalNavigator.currentOrThrow
        val scope = rememberCoroutineScope()
        val lifecycleOwner = LocalLifecycleOwner.current
        val screenModel = rememberScreenModel { StreamingScreenModel() }
        val state by screenModel.state.collectAsState()
        val share by StreamShareService.state.collectAsState()

        val addFolder = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri ->
            uri?.let(screenModel::addFolder)
        }
        val askForHotspot = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            if (granted) {
                StreamShareService.startHotspot(context)
            } else {
                context.toast(AYMR.strings.stream_hotspot_permission)
            }
        }
        val open = { sourceId: Long ->
            navigator.push(BrowseAnimeSourceScreen(sourceId, GetRemoteAnime.QUERY_POPULAR))
        }
        val navigateUp: (() -> Unit)? = {
            if (navigator.lastItem == HomeScreen) {
                scope.launch { HomeScreen.openTab(HomeScreen.Tab.AnimeLib()) }
            } else {
                navigator.pop()
            }
            Unit
        }.takeIf { currentNavigationStyle() == NavStyle.MOVE_UPDATES_TO_MORE }

        StreamingScreen(
            state = state,
            share = share,
            navigateUp = navigateUp,
            onShareChange = {
                if (it) StreamShareService.start(context) else StreamShareService.stop(context)
            },
            onNewPin = { screenModel.setDialog(StreamingScreenModel.Dialog.NewPin) },
            onAddFolder = {
                try {
                    addFolder.launch(null)
                } catch (_: ActivityNotFoundException) {
                    context.toast(MR.strings.file_picker_error)
                }
            },
            onRemoveFolder = screenModel::removeFolder,
            onHotspotChange = {
                when {
                    !it -> StreamShareService.stopHotspot(context)
                    StreamHotspot.isAllowed(context) -> StreamShareService.startHotspot(context)
                    else -> askForHotspot.launch(StreamHotspot.PERMISSION)
                }
            },
            onOpenHotspotSettings = {
                try {
                    context.startActivity(Intent(Settings.ACTION_WIRELESS_SETTINGS))
                } catch (_: ActivityNotFoundException) {
                    context.startActivity(Intent(Settings.ACTION_SETTINGS))
                }
            },
            onAlwaysOnChange = {
                screenModel.setAlwaysOn(it)
                if (it) {
                    StreamShareService.start(context)
                    context.disableBatteryOptimization()
                }
            },
            onStayAwakeChange = screenModel::setStayAwake,
            onHomeChange = {
                screenModel.setCanBeHome(it)
                if (it) DedicatedDevice.openHomeSettings(context)
            },
            onShowApps = screenModel::showApps,
            onOpenDevice = { open(it.sourceId) },
            onAddDevice = { screenModel.setDialog(StreamingScreenModel.Dialog.Pin(it)) },
            onForgetDevice = { screenModel.setDialog(StreamingScreenModel.Dialog.Forget(it)) },
            onEnterAddress = { screenModel.setDialog(StreamingScreenModel.Dialog.Address()) },
        )

        StreamingDialogs(
            dialog = state.dialog,
            onDismiss = { screenModel.setDialog(null) },
            onAddress = screenModel::connect,
            onPin = screenModel::pair,
            onForget = screenModel::forget,
            onNewPin = { StreamShareService.newPin(context) },
            onOpenApp = { DedicatedDevice.open(context, it) },
        )

        LaunchedEffect(state.opened) {
            state.opened?.let {
                screenModel.onOpened()
                open(it)
            }
        }
        LaunchedEffect(lifecycleOwner) {
            lifecycleOwner.repeatOnLifecycle(Lifecycle.State.STARTED) { screenModel.search() }
        }
        LaunchedEffect(Unit) {
            (context as? MainActivity)?.ready = true
        }
    }
}

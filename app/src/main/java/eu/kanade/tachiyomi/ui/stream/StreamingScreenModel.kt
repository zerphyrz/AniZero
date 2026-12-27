package eu.kanade.tachiyomi.ui.stream

import android.app.Application
import android.content.Intent
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.net.toUri
import cafe.adriel.voyager.core.model.StateScreenModel
import cafe.adriel.voyager.core.model.screenModelScope
import com.hippo.unifile.UniFile
import dev.icerock.moko.resources.StringResource
import eu.kanade.tachiyomi.data.stream.FoundStreamDevice
import eu.kanade.tachiyomi.data.stream.StreamAddress
import eu.kanade.tachiyomi.data.stream.StreamClient
import eu.kanade.tachiyomi.data.stream.StreamDevice
import eu.kanade.tachiyomi.data.stream.StreamDiscovery
import eu.kanade.tachiyomi.data.stream.StreamNetwork
import eu.kanade.tachiyomi.data.stream.StreamPreferences
import eu.kanade.tachiyomi.util.system.DedicatedDevice
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import logcat.LogPriority
import tachiyomi.core.common.storage.displayablePath
import tachiyomi.core.common.util.lang.launchIO
import tachiyomi.core.common.util.system.logcat
import tachiyomi.domain.source.anime.service.AnimeSourceManager
import tachiyomi.i18n.aniyomi.AYMR
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get
import java.net.Inet4Address
import java.net.InetAddress
import kotlin.time.Duration.Companion.seconds

class StreamingScreenModel(
    private val context: Application = Injekt.get(),
    private val preferences: StreamPreferences = Injekt.get(),
    private val discovery: StreamDiscovery = Injekt.get(),
    private val network: StreamNetwork = Injekt.get(),
    private val client: StreamClient = Injekt.get(),
    private val sourceManager: AnimeSourceManager = Injekt.get(),
) : StateScreenModel<StreamingScreenModel.State>(State(canBeHome = DedicatedDevice.canBeHome(context))) {

    init {
        screenModelScope.launchIO {
            preferences.devices().changes().collectLatest { devices ->
                mutableState.update { it.copy(known = devices) }
            }
        }
        screenModelScope.launchIO {
            preferences.alwaysOn().changes().collectLatest { isOn ->
                mutableState.update { it.copy(isAlwaysOn = isOn) }
            }
        }
        screenModelScope.launchIO {
            preferences.stayAwake().changes().collectLatest { isOn ->
                mutableState.update { it.copy(isStayingAwake = isOn) }
            }
        }
        screenModelScope.launchIO {
            preferences.folders().changes().collectLatest { folders ->
                val named = folders.map { Folder(it, UniFile.fromUri(context, it.toUri())?.displayablePath ?: it) }
                mutableState.update { it.copy(folders = named.sortedBy(Folder::path)) }
            }
        }
    }

    /** Runs while the screen is shown, looking for devices all the time would empty the battery. */
    suspend fun search() = coroutineScope {
        launch {
            state.map { it.found.isNullOrEmpty() }.distinctUntilChanged().collectLatest { isEmpty ->
                mutableState.update { it.copy(isHardToFind = false) }
                if (isEmpty) {
                    delay(HARD_TO_FIND)
                    mutableState.update { it.copy(isHardToFind = true) }
                }
            }
        }
        discovery.devices().collectLatest { found ->
            found.forEach { device ->
                val known = preferences.device(device.info.id) ?: return@forEach
                discovery.forgetFailure(known.id)
                if (known.host != device.address.host || known.port != device.address.port) {
                    preferences.updateAddress(known.id, device.address.host, device.address.port)
                }
            }
            mutableState.update { it.copy(found = found) }
        }
    }

    fun addFolder(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(uri, Intent.FLAG_GRANT_READ_URI_PERMISSION)
        } catch (e: SecurityException) {
            // Works until the app is restarted then
            logcat(LogPriority.WARN, e)
        }
        // Always the same for a folder, so it isn't added twice
        val folder = DocumentsContract.buildTreeDocumentUri(uri.authority, DocumentsContract.getTreeDocumentId(uri))
        preferences.folders().set(preferences.folders().get() + folder.toString())
    }

    fun removeFolder(uri: String) {
        // The permission stays, the storage location or another feature may need it
        preferences.folders().set(preferences.folders().get() - uri)
    }

    fun setAlwaysOn(enabled: Boolean) = preferences.alwaysOn().set(enabled)

    fun setStayAwake(enabled: Boolean) = preferences.stayAwake().set(enabled)

    fun setCanBeHome(enabled: Boolean) {
        DedicatedDevice.setCanBeHome(context, enabled)
        mutableState.update { it.copy(canBeHome = enabled) }
    }

    fun showApps() {
        screenModelScope.launchIO {
            setDialog(Dialog.Apps(DedicatedDevice.apps(context)))
        }
    }

    fun forget(device: StreamDevice) = preferences.removeDevice(device.id)

    fun setDialog(dialog: Dialog?) = mutableState.update { it.copy(dialog = dialog) }

    /** Looks for the device at what was entered, and asks for its PIN then. */
    fun connect(text: String) {
        val dialog = Dialog.Address(isBusy = true)
        setDialog(dialog)
        screenModelScope.launchIO {
            val address = StreamAddress.parse(text)
            val info = address?.let { client.info(it) }
            val reason = if (info == null) unreachableReason(address) else null
            mutableState.update { state ->
                when {
                    state.dialog != dialog -> state // Closed in the meantime
                    info == null -> state.copy(dialog = Dialog.Address(error = reason))
                    else -> state.copy(dialog = Dialog.Pin(FoundStreamDevice(info, address)))
                }
            }
        }
    }

    /** Many routers keep devices away from each other, which can't be told from a wrong address otherwise. */
    private fun unreachableReason(address: StreamAddress?): StringResource {
        val host = address?.host?.takeIf(IPV4::matches) ?: return AYMR.strings.stream_address_failed
        val isSameNetwork = StreamNetwork.localAddresses().any { InetAddress.getByName(host) as Inet4Address in it }
        return when {
            network.reach(address, REACH_TIMEOUT_MS) != StreamNetwork.Reach.SILENT ->
                AYMR.strings.stream_address_failed
            isSameNetwork -> AYMR.strings.stream_address_blocked
            else -> AYMR.strings.stream_address_other_network
        }
    }

    fun pair(device: FoundStreamDevice, pin: String) {
        val dialog = Dialog.Pin(device, isBusy = true)
        setDialog(dialog)
        screenModelScope.launchIO {
            val error = when (val result = client.pair(device.address, pin)) {
                is StreamClient.PairResult.Success -> {
                    val saved = StreamDevice(
                        id = device.info.id,
                        name = device.info.name,
                        host = device.address.host,
                        port = device.address.port,
                        token = result.token,
                    )
                    preferences.saveDevice(saved)
                    discovery.forgetFailure(saved.id)
                    // It's added in the background
                    sourceManager.sources.first { sources -> sources.any { it.id == saved.sourceId } }
                    mutableState.update { state ->
                        if (state.dialog == dialog) state.copy(dialog = null, opened = saved.sourceId) else state
                    }
                    return@launchIO
                }
                StreamClient.PairResult.WrongPin -> AYMR.strings.stream_wrong_pin
                is StreamClient.PairResult.Locked -> AYMR.strings.stream_pin_locked
                StreamClient.PairResult.Unreachable -> AYMR.strings.stream_address_failed
            }
            mutableState.update { if (it.dialog == dialog) it.copy(dialog = Dialog.Pin(device, error = error)) else it }
        }
    }

    fun onOpened() = mutableState.update { it.copy(opened = null) }

    data class Folder(val uri: String, val path: String)

    sealed interface Dialog {
        data class Address(val isBusy: Boolean = false, val error: StringResource? = null) : Dialog
        data class Pin(
            val device: FoundStreamDevice,
            val isBusy: Boolean = false,
            val error: StringResource? = null,
        ) : Dialog
        data class Forget(val device: StreamDevice) : Dialog
        data object NewPin : Dialog
        data class Apps(val apps: List<DedicatedDevice.App>) : Dialog
    }

    data class State(
        val known: List<StreamDevice> = emptyList(),
        /** null until the first search is done. */
        val found: List<FoundStreamDevice>? = null,
        /** Nothing was found for a while. */
        val isHardToFind: Boolean = false,
        val folders: List<Folder> = emptyList(),
        val isAlwaysOn: Boolean = false,
        val isStayingAwake: Boolean = false,
        val canBeHome: Boolean = false,
        val dialog: Dialog? = null,
        /** The source of the device that was just added. */
        val opened: Long? = null,
    )

    private companion object {
        val HARD_TO_FIND = 20.seconds
        const val REACH_TIMEOUT_MS = 3000
        val IPV4 = Regex("""\d{1,3}(\.\d{1,3}){3}""")
    }
}

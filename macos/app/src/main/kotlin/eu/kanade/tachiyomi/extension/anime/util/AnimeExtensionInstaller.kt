package eu.kanade.tachiyomi.extension.anime.util

import android.content.Context
import eu.kanade.tachiyomi.extension.InstallStep
import eu.kanade.tachiyomi.extension.anime.model.AnimeExtension
import eu.kanade.tachiyomi.network.GET
import eu.kanade.tachiyomi.network.NetworkHelper
import eu.kanade.tachiyomi.network.awaitSuccess
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.channelFlow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.runInterruptible
import logcat.LogPriority
import tachiyomi.core.common.util.system.logcat
import uy.kohesive.injekt.injectLazy
import java.io.File
import java.util.concurrent.ConcurrentHashMap

/** Downloads extensions and gives them to the app, there's no system that would have to install them. */
internal class AnimeExtensionInstaller(private val context: Context) {
    private val network: NetworkHelper by injectLazy()
    private val jobs = ConcurrentHashMap<String, Job>()

    fun downloadAndInstall(url: String, extension: AnimeExtension): Flow<InstallStep> = channelFlow {
        val job = coroutineContext[Job]!!
        jobs.put(extension.pkgName, job)?.cancel()
        val file = File.createTempFile("extension", ".apk", context.cacheDir)
        try {
            send(InstallStep.Pending)
            network.client.newCall(GET(url)).awaitSuccess().use { response ->
                send(InstallStep.Downloading)
                runInterruptible { file.outputStream().use { response.body.byteStream().copyTo(it) } }
            }
            send(InstallStep.Installing)
            val installed = runInterruptible { AnimeExtensionLoader.installPrivateExtensionFile(context, file) }
            send(if (installed) InstallStep.Installed else InstallStep.Error)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to install ${extension.name}" }
            send(InstallStep.Error)
        } finally {
            jobs.remove(extension.pkgName, job)
            file.delete()
        }
    }.flowOn(Dispatchers.IO)

    fun cancelInstall(pkgName: String) {
        jobs.remove(pkgName)?.cancel()
    }

    fun uninstallApk(pkgName: String) {
        AnimeExtensionLoader.uninstallPrivateExtension(context, pkgName)
        AnimeExtensionInstallReceiver.notifyRemoved(context, pkgName)
    }

    /** Only the installers of Android need it. */
    @Suppress("UNUSED_PARAMETER")
    fun updateInstallStep(downloadId: Long, step: InstallStep) = Unit

    companion object {
        const val APK_MIME = "application/vnd.android.package-archive"
    }
}

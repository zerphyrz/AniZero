package eu.kanade.tachiyomi.util.system

import android.annotation.SuppressLint
import android.content.ActivityNotFoundException
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.provider.Settings
import androidx.core.net.toUri
import tachiyomi.i18n.MR

/** For devices that are only used for this app, it can take the place of the launcher. */
object DedicatedDevice {

    data class App(val name: String, val component: ComponentName)

    /** An alias of the main activity, turned off in the manifest so nobody is asked for a home app. */
    private fun homeActivity(context: Context) =
        ComponentName(context.packageName, "eu.kanade.tachiyomi.ui.main.HomeActivity")

    fun canBeHome(context: Context): Boolean =
        context.packageManager.getComponentEnabledSetting(homeActivity(context)) ==
            PackageManager.COMPONENT_ENABLED_STATE_ENABLED

    fun setCanBeHome(context: Context, enabled: Boolean) {
        context.packageManager.setComponentEnabledSetting(
            homeActivity(context),
            if (enabled) {
                PackageManager.COMPONENT_ENABLED_STATE_ENABLED
            } else {
                PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
            },
            PackageManager.DONT_KILL_APP,
        )
    }

    /** Only the user can choose the home app. */
    fun openHomeSettings(context: Context) {
        try {
            context.startActivity(Intent(Settings.ACTION_HOME_SETTINGS))
        } catch (_: ActivityNotFoundException) {
            context.startActivity(Intent(Settings.ACTION_SETTINGS))
        }
    }

    /** Everything a launcher would show, Android's settings as well. */
    fun apps(context: Context): List<App> {
        val intent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
        return context.packageManager.queryIntentActivities(intent, 0)
            .filter { it.activityInfo.packageName != context.packageName }
            .map {
                App(
                    name = it.loadLabel(context.packageManager).toString(),
                    component = ComponentName(it.activityInfo.packageName, it.activityInfo.name),
                )
            }
            .sortedBy { it.name.lowercase() }
    }

    fun open(context: Context, app: App) {
        val intent = Intent(Intent.ACTION_MAIN)
            .addCategory(Intent.CATEGORY_LAUNCHER)
            .setComponent(app.component)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED)
        try {
            context.startActivity(intent)
        } catch (_: ActivityNotFoundException) {
            // Uninstalled in the meantime
        } catch (_: SecurityException) {
            // Not meant for other apps
        }
    }
}

/** Asks for it if it isn't allowed yet. */
@SuppressLint("BatteryLife")
fun Context.disableBatteryOptimization() {
    if (powerManager.isIgnoringBatteryOptimizations(packageName)) return
    try {
        startActivity(
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS)
                .setData("package:$packageName".toUri())
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
    } catch (_: ActivityNotFoundException) {
        toast(MR.strings.battery_optimization_setting_activity_not_found)
    }
}

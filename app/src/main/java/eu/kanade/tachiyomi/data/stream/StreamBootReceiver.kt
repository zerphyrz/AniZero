package eu.kanade.tachiyomi.data.stream

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import uy.kohesive.injekt.Injekt
import uy.kohesive.injekt.api.get

/** Shares again after the device was restarted or the app was updated, see [StreamPreferences.alwaysOn]. */
class StreamBootReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Intent.ACTION_BOOT_COMPLETED && intent.action != Intent.ACTION_MY_PACKAGE_REPLACED) return
        if (Injekt.get<StreamPreferences>().alwaysOn().get()) StreamShareService.start(context)
    }
}

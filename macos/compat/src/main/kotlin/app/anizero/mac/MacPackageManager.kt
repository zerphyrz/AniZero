package app.anizero.mac

import android.content.pm.ApplicationInfo
import android.content.pm.PackageInfo
import android.content.pm.PackageManager

object MacPackageManager : PackageManager() {
    val ownInfo = ApplicationInfo().apply {
        packageName = MacContext.PACKAGE
        targetSdkVersion = 34
        sourceDir = ""
    }

    var versionName = ""
    var versionCode = 0

    /** Set by the app: reads the package of an extension. */
    var archives: (path: String) -> PackageInfo? = { null }

    override fun getPackageArchiveInfo(path: String, flags: Int): PackageInfo? = archives(path)

    override fun getInstalledPackages(flags: Int): List<PackageInfo> = MacPlayers.installed()

    override fun getPackageInfo(name: String, flags: Int): PackageInfo {
        if (name != MacContext.PACKAGE) throw NameNotFoundException(name)
        return PackageInfo().also {
            it.packageName = name
            it.versionName = versionName
            it.versionCode = versionCode
            it.applicationInfo = ownInfo
        }
    }

    override fun getApplicationInfo(name: String, flags: Int): ApplicationInfo =
        if (name == MacContext.PACKAGE) ownInfo else throw NameNotFoundException(name)
}

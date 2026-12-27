package androidx.core.content.pm

import android.content.pm.PackageInfo

object PackageInfoCompat {
    @Suppress("DEPRECATION")
    fun getLongVersionCode(info: PackageInfo) = info.versionCode.toLong()
}

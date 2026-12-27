// AniZero for macOS.
//
// A separate build, so the Android app is not affected by it. It compiles the screens and the logic
// of the Android app from its own source folders, on top of small replacements for the parts of
// Android they need (see compat).

pluginManagement {
    repositories {
        gradlePluginPortal()
        google()
        mavenCentral()
    }
}

dependencyResolutionManagement {
    versionCatalogs {
        create("libs") { from(files("../gradle/libs.versions.toml")) }
        create("kotlinx") { from(files("../gradle/kotlinx.versions.toml")) }
        create("androidx") { from(files("../gradle/androidx.versions.toml")) }
        create("aniyomilibs") { from(files("../gradle/aniyomi.versions.toml")) }
        create("mac") { from(files("gradle/mac.versions.toml")) }
    }
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        mavenCentral()
        google()
        maven(url = "https://www.jitpack.io")
        // The Android interfaces extensions are compiled against
        maven(url = "https://raw.githubusercontent.com/Suwayomi/Suwayomi-Server/android-jar/") {
            content { includeModule("com.github.Suwayomi", "android-jar") }
        }
    }
}

rootProject.name = "AniZeroMac"
include(":compat")
include(":i18n")
include(":i18n-aniyomi")
include(":core")
include(":app")

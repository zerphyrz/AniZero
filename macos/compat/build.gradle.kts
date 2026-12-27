plugins {
    alias(mac.plugins.kotlin.jvm)
    alias(mac.plugins.compose)
    alias(kotlinx.plugins.compose.compiler)
}

val stubs by configurations.creating { isTransitive = false }

sourceSets {
    main {
        java.srcDir("src/suwayomi")
        kotlin.srcDir("src/suwayomi")
    }
}

dependencies {
    stubs(mac.android.stubs)
    compileOnly(mac.android.stubs)

    api(mac.annotation)
    api(mac.xmlpull)
    api(mac.json)
    api(mac.jna)
    implementation(mac.luaj)
    implementation(mac.rhino)
    api(kotlinx.coroutines.core)
    api(mac.coroutines.swing)
    api(compose.runtime)
    api(compose.foundation)
    api(compose.desktop.common)
    api(mac.lifecycle.runtime.compose)
    api(mac.lifecycle.viewmodel.compose)
    api(mac.paging.common)
    implementation(kotlinx.serialization.json)
    implementation(libs.jsoup)
}

// What this module does not define itself comes from Android's own interface definitions, without
// the pictures and texts of Android.
tasks.jar {
    val own = sourceSets.main.get().output.classesDirs
    from({ zipTree(stubs.singleFile) }) {
        include("android/**/*.class", "com/android/internal/**/*.class")
        exclude {
            val top = it.path.removeSuffix(".class").substringBefore('$')
            !it.isDirectory && own.any { dir -> dir.resolve("$top.class").exists() }
        }
    }
    duplicatesStrategy = DuplicatesStrategy.EXCLUDE
}

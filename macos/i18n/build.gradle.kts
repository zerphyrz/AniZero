plugins {
    alias(mac.plugins.kotlin.mpp)
    alias(libs.plugins.moko)
}

kotlin {
    jvm()
    applyDefaultHierarchyTemplate()

    sourceSets {
        commonMain {
            // The same texts as in the Android app
            kotlin.srcDir("../../i18n/src/commonMain/kotlin")
            dependencies {
                api(libs.moko.core)
            }
        }
    }
}

multiplatformResources {
    resourcesPackage.set("tachiyomi.i18n")

    resourcesSourceSets { named("commonMain") { srcDirs("../../i18n/src/commonMain/moko-resources") } }
}

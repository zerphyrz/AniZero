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
            kotlin.srcDir("../../i18n-aniyomi/src/commonMain/kotlin")
            dependencies {
                api(libs.moko.core)
            }
        }
    }
}

multiplatformResources {
    resourcesPackage.set("tachiyomi.i18n.aniyomi")
    resourcesClassName.set("AYMR")
    resourcesSourceSets { named("commonMain") { srcDirs("../../i18n-aniyomi/src/commonMain/moko-resources") } }
}

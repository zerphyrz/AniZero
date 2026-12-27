plugins {
    alias(mac.plugins.kotlin.jvm)
    alias(mac.plugins.compose)
    alias(kotlinx.plugins.compose.compiler)
    alias(kotlinx.plugins.serialization)
    alias(libs.plugins.sqldelight)
}

apply(from = "../shared-sources.gradle.kts")

val app = rootDir.parentFile

tasks.named<Sync>("sharedSources") {
    from("$app/core/common/src/main/java")
    from("$app/core/archive/src/main/kotlin")
    from("$app/core-metadata/src/main/java")
    from("$app/source-api/src/commonMain/kotlin")
    from("$app/source-api/src/androidMain/kotlin")
    from("$app/source-local/src/commonMain/kotlin")
    from("$app/source-local/src/androidMain/kotlin")
    from("$app/domain/src/main/java")
    from("$app/data/src/main/java")
    // The other half of a pair for two platforms: the Android one is used
    exclude { !it.isDirectory && it.file.useLines { lines -> lines.any { line -> line.startsWith("expect ") } } }
    @Suppress("UNCHECKED_CAST")
    (property("androidOnly") as ListProperty<String>).set(
        listOf(
            "mihon/core/archive/ArchiveInputStream\\.kt",
        ),
    )
}

kotlin {
    compilerOptions {
        optIn.addAll(
            "kotlinx.coroutines.ExperimentalCoroutinesApi",
            "kotlinx.serialization.ExperimentalSerializationApi",
        )
        freeCompilerArgs.add("-Xskip-metadata-version-check")
    }
    sourceSets.main { kotlin.srcDir(tasks.named("sharedSources")) }
}

sqldelight {
    databases {
        create("Database") {
            packageName.set("tachiyomi.data")
            dialect(libs.sqldelight.dialects.sql)
            srcDirs("$app/data/src/main/sqldelight")
        }
        create("AnimeDatabase") {
            packageName.set("tachiyomi.mi.data")
            dialect(libs.sqldelight.dialects.sql)
            srcDirs("$app/data/src/main/sqldelightanime")
        }
    }
}

dependencies {
    api(project(":compat"))
    api(project(":i18n"))
    api(project(":i18n-aniyomi"))

    api(libs.injekt)
    api(libs.rxjava)
    api(libs.jsoup)
    api(libs.okhttp.core)
    api(libs.okhttp.logging)
    api(libs.okhttp.brotli)
    api(libs.okhttp.zstd)
    api(libs.okhttp.dnsoverhttps)
    api(libs.okio)
    api(aniyomilibs.nanohttpd)
    api(mac.quickjs)
    api(libs.natural.comparator)

    api(kotlinx.serialization.json)
    api(kotlinx.serialization.json.okio)
    api(kotlinx.serialization.protobuf)
    api(mac.xmlutil.core)
    api(mac.xmlutil.serialization)

    api(mac.sqlite.driver)
    api(mac.sqlite.jdbc)
    api(mac.sqldelight.coroutines)
    api(mac.sqldelight.paging)

    implementation(mac.commons.compress)
    implementation(mac.xz)
    implementation(mac.junrar)
    compileOnly(libs.compose.stablemarker)
}

import org.jetbrains.compose.desktop.application.dsl.TargetFormat
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

plugins {
    alias(mac.plugins.kotlin.jvm)
    alias(mac.plugins.compose)
    alias(kotlinx.plugins.compose.compiler)
    alias(kotlinx.plugins.serialization)
    alias(libs.plugins.aboutLibraries)
}

apply(from = "../shared-sources.gradle.kts")

val android = rootDir.parentFile
val androidBuild = android.resolve("app/build.gradle.kts").readText()
val appVersion = Regex("""versionName = "(.+)"""").find(androidBuild)!!.groupValues[1]
val appVersionCode = Regex("""versionCode = (\d+)""").find(androidBuild)!!.groupValues[1]

tasks.named<Sync>("sharedSources") {
    from("$android/app/src/main/java")
    from("$android/presentation-core/src/main/java")
    @Suppress("UNCHECKED_CAST")
    (property("androidOnly") as ListProperty<String>).set(
        file("android-only.txt").readLines().map { it.substringBefore('#').trim() }.filter { it.isNotEmpty() },
    )
    inputs.file("android-only.txt")
}

// Android numbers its pictures and gives them names in the class R. This writes the same class, and
// the list MacResources reads.
abstract class ResourceList : DefaultTask() {
    @get:InputDirectory
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val resources: DirectoryProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    abstract val colors: RegularFileProperty

    /** The folders with the languages. */
    @get:InputFiles
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val translationFiles: ConfigurableFileCollection

    @get:Internal
    abstract val translations: ListProperty<Directory>

    @get:OutputDirectory
    abstract val sources: DirectoryProperty

    @get:OutputDirectory
    abstract val files: DirectoryProperty

    @get:Input
    abstract val version: Property<String>

    @get:Input
    abstract val versionCode: Property<String>

    @get:Input
    abstract val buildTime: Property<String>

    @TaskAction
    fun write() {
        val dir = resources.get().asFile
        val out = files.get().asFile.apply { deleteRecursively() }
        // The largest one of each picture
        val sizes = listOf("anydpi", "nodpi", "xxxhdpi", "xxhdpi", "xhdpi", "hdpi", "mdpi")
        fun rank(folder: String) = when (val at = sizes.indexOf(folder.substringAfter('-', ""))) {
            -1 -> if ('-' in folder) Int.MAX_VALUE else 1
            else -> at + 2
        }
        val pictures = listOf("drawable", "mipmap").flatMap { type ->
            dir.listFiles()!!.filter { it.name == type || it.name.startsWith("$type-") }
                .filter { rank(it.name) != Int.MAX_VALUE }
                .flatMap { folder -> folder.listFiles()!!.map { Triple(type, it, rank(folder.name)) } }
                .groupBy { it.second.name.substringBefore('.') }
                .toSortedMap()
                // The first one that Compose can draw
                .map { (name, all) ->
                    val usable = all.filter { it.second.extension != "xml" || it.second.readText().contains("<vector") }
                    Triple(type, name, (usable.ifEmpty { all }).minBy { it.third }.second)
                }
        }
        val values = dir.resolve("values").listFiles()!! + colors.get().asFile
        val colorValues = values.flatMap { file ->
            Regex("""<color name="(\w+)">(#\w+)</color>""").findAll(file.readText())
                .map { it.groupValues[1] to it.groupValues[2] }
        }
        val texts = translations.get().map { it.asFile.resolve("base") }
        val names = Regex("""<(string|plurals) name="(\w+)">""")
        val fixed = texts.flatMap { it.listFiles()!!.toList() }.flatMap { file ->
            names.findAll(file.readText()).map { it.groupValues[1] to it.groupValues[2] }
        }.groupBy({ it.first }, { it.second.trimEnd() })
        // The languages with at least one text
        val languages = translations.get().first().asFile.walk().filter { it.name == "strings.xml" }
            .filterNot { Regex("""<resources>\s*</resources>|<resources\s*/>""") in it.readText() }
            .map { it.parentFile.name.replace("base", "en").replace("-r", "-").replace("+", "-") }
            .sorted()
        out.resolve("pictures").mkdirs()
        out.resolve("pictures/locales_config.xml").writeText(
            languages.joinToString("", "<locale-config>", "</locale-config>") { "<locale name=\"$it\"/>" },
        )
        var id = 0x7f010000
        val list = StringBuilder()
        val classes = linkedMapOf<String, MutableMap<String, Int>>()
        fun add(type: String, name: String, value: String) {
            list.append(id).append('\t').append(name).append('\t').append(value).append('\n')
            classes.getOrPut(type) { linkedMapOf() }[name] = id++
        }
        pictures.forEach { (type, name, file) ->
            val path = "pictures/${file.name}"
            // Compose doesn't know references to colors, nor the other name of dp
            if (file.extension == "xml") {
                val known = colorValues.toMap()
                val text = file.readText().replace(Regex("""(?<=[\d.])dip"""), "dp")
                    .replace(Regex(""""(\?(?:android:)?attr/|@(?:android:)?color/)(\w+)"""")) {
                        val color = known[it.groupValues[2]] ?: when (it.groupValues[2]) {
                            "white" -> "#FFFFFFFF"
                            "transparent" -> "#00000000"
                            else -> "#FF000000"
                        }
                        "\"$color\""
                    }
                out.resolve(path).writeText(text)
            } else {
                file.copyTo(out.resolve(path), overwrite = true)
            }
            add(type, name, path)
        }
        colorValues.distinctBy { it.first }.forEach { (name, value) -> add("color", name, value.replace("#", "0x")) }
        fixed.forEach { (type, names) -> names.distinct().forEach { add(type, it, "") } }
        add("xml", "locales_config", "pictures/locales_config.xml")
        out.resolve("anizero-resources.txt").writeText(list.toString())

        val pkg = sources.get().asFile.resolve("eu/kanade/tachiyomi").apply { mkdirs() }
        pkg.resolve("R.kt").writeText(
            buildString {
                appendLine("package eu.kanade.tachiyomi\n\nobject R {")
                classes.forEach { (type, names) ->
                    appendLine("    object $type {")
                    names.forEach { (name, id) -> appendLine("        const val $name = $id") }
                    appendLine("    }")
                }
                appendLine("}")
            },
        )
        pkg.resolve("BuildConfig.kt").writeText(
            """
            package eu.kanade.tachiyomi

            object BuildConfig {
                const val DEBUG = false
                const val APPLICATION_ID = "app.anizero"
                const val VERSION_NAME = "${version.get()}"
                const val VERSION_CODE = ${versionCode.get()}
                const val BUILD_TYPE = "release"
                const val FLAVOR = "standard"
                const val COMMIT_COUNT = "${versionCode.get()}"
                const val COMMIT_SHA = ""
                const val BUILD_TIME = "${buildTime.get()}"
                const val UPDATER_ENABLED = true
            }

            """.trimIndent(),
        )
    }
}

val resourceList = tasks.register<ResourceList>("resourceList") {
    resources = android.resolve("app/src/main/res")
    colors = android.resolve("presentation-core/src/main/res/values/colors.xml")
    val folders = listOf("i18n", "i18n-aniyomi").map { android.resolve("$it/src/commonMain/moko-resources") }
    folders.forEach { translations.add(layout.projectDirectory.dir(it.path)) }
    translationFiles.from(folders)
    sources = layout.buildDirectory.dir("resource-list/kotlin")
    files = layout.buildDirectory.dir("resource-list/files")
    version = appVersion
    versionCode = appVersionCode
    // Of the last change, so that building it again gives the same app
    buildTime = providers.exec { commandLine("git", "log", "-1", "--format=%ct") }.standardOutput.asText
        .map { Instant.ofEpochSecond(it.trim().toLong()).toString() }
}

val assets = tasks.register<Sync>("assets") {
    from("$android/app/src/main/assets") { into("assets") }
    // The list of licenses
    dependsOn("exportLibraryDefinitions")
    from(layout.buildDirectory.file("generated/aboutLibraries/aboutlibraries.json")) { into("assets") }
    into(layout.buildDirectory.dir("assets"))
}

kotlin {
    compilerOptions {
        optIn.addAll(
            "androidx.compose.animation.ExperimentalAnimationApi",
            "androidx.compose.foundation.ExperimentalFoundationApi",
            "androidx.compose.foundation.layout.ExperimentalLayoutApi",
            "androidx.compose.material3.ExperimentalMaterial3Api",
            "androidx.compose.ui.ExperimentalComposeUiApi",
            "coil3.annotation.ExperimentalCoilApi",
            "kotlinx.coroutines.ExperimentalCoroutinesApi",
            "kotlinx.coroutines.FlowPreview",
            "kotlinx.coroutines.InternalCoroutinesApi",
            "kotlinx.serialization.ExperimentalSerializationApi",
        )
    }
    sourceSets.main {
        kotlin.srcDir(tasks.named("sharedSources"))
        kotlin.srcDir(resourceList.flatMap { it.sources })
        resources.srcDir(resourceList.flatMap { it.files })
        resources.srcDir(assets)
    }
}

val isMac = System.getProperty("os.name").startsWith("Mac")
val isForMac = isMac || hasProperty("forMac")

// The torrent engine is a normal library in the app, Java only gets its path
val torrentLibrary = configurations.create("torrentLibrary") { isTransitive = false }

configurations.runtimeClasspath {
    // Only for pictures in SVG files, which there are none of
    exclude(group = "org.apache.xmlgraphics")
    exclude(group = "xml-apis")
    // Older ones of what is there already, SQLDelight asks for them
    exclude(group = "app.cash.paging")
    exclude(group = "androidx.paging", module = "paging-common")
    if (isForMac) {
        // Some libraries bring the ones of the computer they were made on
        listOf("linux-x64", "linux-arm64", "macos-x64", "windows-x64", "windows-arm64").forEach {
            exclude(group = "org.jetbrains.skiko", module = "skiko-awt-runtime-$it")
            exclude(group = "org.jetbrains.compose.desktop", module = "desktop-jvm-$it")
        }
    }
}

dependencies {
    implementation(project(":core"))

    // The app for a Mac can also be put together on Linux, see package-linux.sh
    implementation(if (isForMac) compose.desktop.macos_arm64 else compose.desktop.currentOs)
    implementation(compose.animation)
    implementation(mac.material3)
    implementation(mac.icons)
    implementation(mac.backhandler)
    implementation(mac.constraintlayout)

    implementation(kotlinx.reflect)
    implementation(kotlinx.immutables)

    implementation(project.dependencies.platform(libs.coil.bom))
    implementation(libs.coil.core)
    implementation(libs.coil.compose)
    implementation(libs.coil.network.okhttp)

    implementation(libs.disklrucache)
    implementation(libs.bundles.richtext)
    implementation(mac.aboutLibraries)
    implementation(libs.bundles.voyager)
    implementation(libs.compose.materialmotion)
    implementation(libs.swipe)
    implementation(libs.compose.grid)
    implementation(libs.reorderable)
    implementation(mac.material.color)

    implementation(aniyomilibs.libtorrent4j.core)
    implementation(aniyomilibs.zxing.core)
    torrentLibrary(mac.libtorrent4j.macos)

    // Extensions are Android packages
    implementation(mac.apk.parser)
    implementation(mac.dex.translator)
    implementation(mac.apksig)

    testImplementation(libs.bundles.test)
    testImplementation(kotlinx.coroutines.test)
    testRuntimeOnly("org.junit.platform:junit-platform-launcher")
}

val testTorrentLibrary = configurations.create("testTorrentLibrary") { isTransitive = false }
dependencies {
    testTorrentLibrary(if (isMac) mac.libtorrent4j.macos else mac.libtorrent4j.linux)
}
val testTorrentTool = tasks.register<Sync>("testTorrentTool") {
    from({ testTorrentLibrary.map(::zipTree) }) {
        include(if (System.getProperty("os.arch") == "aarch64") "lib/arm64/*" else "lib/x86_64/*")
    }
    into(layout.buildDirectory.dir("test-torrent"))
}

tasks.test {
    useJUnitPlatform()
    dependsOn(testTorrentTool)
    systemProperty("torrent.library", layout.buildDirectory.dir("test-torrent").get().asFile.path)
}

// Most of what the libraries have is never used here: thousands of icons, versions for other systems
// and the names of currencies. A smaller app is copied, checked and started faster.
abstract class SmallJars : DefaultTask() {
    @get:Classpath
    abstract val jars: ConfigurableFileCollection

    @get:OutputDirectory
    abstract val output: DirectoryProperty

    private val icon = Regex("""androidx/compose/material/icons/[\w/$]+""")
    private val unusedLanguageData = Regex(""".*/icudt\w+/(brkitr|coll|curr|lang|rbnf|region|translit|unit|zone)/.*""")
    private val otherSystems = Regex(
        """(org/sqlite/native|com/sun/jna|jni|lib)/(?!Mac/aarch64|darwin-aarch64|aarch64/|[\w/]+\.class).+\.(dylib|jnilib|a)|""" +
            """.+\.(so|dll)|libskiko-macos-x64.+|com/sun/jna/(?!darwin-aarch64)[\w-]+/libjnidispatch\.\w+""",
    )

    @TaskAction
    fun write() {
        val out = output.get().asFile.apply {
            deleteRecursively()
            mkdirs()
        }
        val icons = jars.files.filter { it.isFile && "material-icons-extended" in it.name }
        val used = mutableSetOf<String>()
        (jars.files.filter(File::isFile) - icons.toSet()).forEach { file ->
            ZipFile(file).use { zip ->
                zip.entries().asSequence().filter { it.name.endsWith(".class") }.forEach { entry ->
                    val text = zip.getInputStream(entry).readBytes().toString(Charsets.ISO_8859_1)
                    if ("material/icons/" in text) icon.findAll(text).forEach { used += it.value }
                }
            }
        }
        val names = mutableSetOf<String>()
        jars.files.filter(File::isFile).forEach { file ->
            var name = file.name
            while (!names.add(name)) name = "_$name"
            ZipFile(file).use { zip ->
                ZipOutputStream(out.resolve(name).outputStream().buffered()).use { small ->
                    zip.entries().asSequence().filterNot { it.isDirectory }.filterNot {
                        unusedLanguageData.matches(it.name) ||
                            otherSystems.matches(it.name) ||
                            (file in icons && it.name.endsWith(".class") && it.name.removeSuffix(".class") !in used)
                    }.forEach {
                        small.putNextEntry(ZipEntry(it.name).apply { time = 0 })
                        zip.getInputStream(it).copyTo(small)
                        small.closeEntry()
                    }
                }
            }
        }
    }
}

val smallJars = tasks.register<SmallJars>("smallJars") {
    jars.from(tasks.jar, configurations.runtimeClasspath)
    output = layout.buildDirectory.dir("small-jars")
}

// What comes with the app: the video player, ffmpeg and the helper are put there by package.sh
val tools = layout.projectDirectory.dir("tools")
val torrentTool = tasks.register<Copy>("torrentTool") {
    from({ torrentLibrary.map(::zipTree) }) {
        include("lib/arm64/*.dylib")
        eachFile { path = name }
        includeEmptyDirs = false
    }
    into(tools.dir("macos-arm64"))
}
tasks.matching { it.name == "prepareAppResources" }.configureEach { dependsOn(torrentTool) }

compose.desktop {
    application {
        mainClass = "app.anizero.mac.MainKt"
        disableDefaultConfiguration()
        fromFiles(smallJars.map { it.outputs.files.asFileTree.sorted() })
        mainJar = layout.buildDirectory.file("small-jars/${tasks.jar.get().archiveFileName.get()}")
        dependsOn("smallJars")

        jvmArgs(
            // The memory it doesn't need anymore goes back to the system, and there are no extra threads
            "-XX:+UseSerialGC",
            "-Xms48m",
            "-Xmx1g",
            "-XX:MinHeapFreeRatio=10",
            "-XX:MaxHeapFreeRatio=25",
            "-Xss512k",
            // Made by package.sh, the app starts without it as well
            "-XX:SharedArchiveFile=\$APPDIR/anizero.jsa",
            "-Xlog:disable",
            "--add-opens=java.desktop/com.apple.eawt.event=ALL-UNNAMED",
            "--add-exports=java.desktop/com.apple.eawt.event=ALL-UNNAMED",
            "--add-opens=java.desktop/sun.lwawt=ALL-UNNAMED",
            "--add-opens=java.desktop/sun.lwawt.macosx=ALL-UNNAMED",
        )

        nativeDistributions {
            targetFormats(TargetFormat.Dmg)
            packageName = "AniZero"
            packageVersion = appVersion
            copyright = "Apache License 2.0"
            appResourcesRootDir = tools
            modules(
                "java.instrument", "java.logging", "java.management", "java.sql", "jdk.management",
                // Some sites use other ciphers and older ways to write text
                "jdk.crypto.ec", "jdk.charsets",
                "jdk.localedata", "jdk.unsupported", "jdk.zipfs",
            )
            macOS {
                bundleID = "app.anizero"
                dockName = "AniZero"
                iconFile = rootDir.resolve("icon/AniZero.icns")
                minimumSystemVersion = "14.0"
                appCategory = "public.app-category.entertainment"
                infoPlist { extraKeysRawXml = file("Info.plist.xml").readText() }
            }
        }
    }
}

// For running it without Gradle
tasks.register("writeClasspath") {
    val files = sourceSets.main.get().runtimeClasspath
    val out = layout.buildDirectory.file("classpath.txt")
    dependsOn(files)
    doLast { out.get().asFile.writeText(files.asPath) }
}

package app.anizero.mac

import android.content.pm.ApplicationInfo
import android.content.pm.FeatureInfo
import android.content.pm.PackageInfo
import android.content.pm.Signature
import android.content.pm.SigningInfo
import android.graphics.Bitmap
import android.graphics.drawable.BitmapDrawable
import android.graphics.drawable.Drawable
import android.os.Bundle
import com.android.apksig.ApkVerifier
import com.googlecode.d2j.dex.BaseDexExceptionHandler
import com.googlecode.d2j.dex.Dex2jar
import com.googlecode.d2j.reader.MultiDexFileReader
import dalvik.system.PathClassLoader
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import logcat.LogPriority
import net.dongliu.apk.parser.ApkFile
import net.dongliu.apk.parser.bean.IconFace
import org.w3c.dom.Element
import tachiyomi.core.common.util.system.logcat
import java.io.File
import java.util.Locale
import javax.xml.parsers.DocumentBuilderFactory

/**
 * Reads the packages of extensions and converts their code to Java. Both take a while, so the results
 * are saved until the package changes.
 */
object MacExtensions {
    private const val INSTALLED = "ext"

    /** Raised when something about the saved files changes. */
    private const val VERSION = 1

    /** Where the file of a class has its version. */
    private const val CLASS_VERSION = 7
    private const val JAVA_8: Byte = 52

    @Serializable
    private class Info(
        val packageName: String,
        val versionName: String?,
        val versionCode: Long,
        val label: String,
        val features: List<String>,
        val metadata: Map<String, String>,
        val certificates: List<String>,
    )

    fun setUp() {
        PathClassLoader.convert = java.util.function.Function(::jar)
        MacPackageManager.archives = ::read
    }

    fun read(path: String): PackageInfo? {
        val file = File(path)
        return try {
            info(file)?.toPackage(file)
        } catch (e: Exception) {
            logcat(LogPriority.ERROR, e) { "Failed to read ${file.name}" }
            null
        }
    }

    private fun info(file: File): Info? {
        if (file.extension != INSTALLED) return parse(file, null)
        val saved = saved(file, "json")
        try {
            if (saved.exists()) return Json.decodeFromString(saved.readText())
        } catch (e: Exception) {
            logcat(LogPriority.WARN, e) { "Failed to read what was saved of ${file.name}" }
        }
        // The ones of earlier versions
        saved.parentFile.listFiles { it: File -> it.name.startsWith("${file.nameWithoutExtension}-") }
            ?.forEach { it.delete() }
        return parse(file, saved(file, "png"))?.also { write(saved) { to -> to.writeText(Json.encodeToString(it)) } }
    }

    private fun parse(file: File, icon: File?): Info? {
        // Everything in there runs with the rights of the app, so it has to be what was signed
        val signed = ApkVerifier.Builder(file).setMinCheckedPlatformVersion(26).build().verify()
        if (!signed.isVerified) {
            logcat(LogPriority.ERROR) { "${file.name} isn't signed correctly: ${signed.allErrors.joinToString()}" }
            return null
        }
        return ApkFile(file).use { apk ->
            apk.setPreferredLocale(Locale.ENGLISH)
            val manifest = DocumentBuilderFactory.newInstance().apply {
                setFeature("http://apache.org/xml/features/disallow-doctype-decl", true)
            }.newDocumentBuilder().parse(apk.manifestXml.byteInputStream()).documentElement
            val meta = apk.apkMeta
            icon?.let { save(apk, it) }
            Info(
                packageName = meta.packageName,
                versionName = meta.versionName,
                versionCode = meta.versionCode,
                label = meta.label ?: meta.packageName,
                features = manifest.all("uses-feature").map { it.getAttribute("android:name") },
                metadata = manifest.all("application").flatMap { it.all("meta-data") }
                    .associate { it.getAttribute("android:name") to it.getAttribute("android:value") },
                certificates = signed.signerCertificates.map { it.encoded.toHexString() },
            )
        }
    }

    private fun Element.all(name: String): List<Element> =
        getElementsByTagName(name).let { found -> List(found.length) { found.item(it) as Element } }

    private fun save(apk: ApkFile, to: File) {
        val icon = apk.allIcons.filterIsInstance<net.dongliu.apk.parser.bean.Icon>()
            .filter { (it as IconFace).isFile && it.data != null }
            .maxByOrNull { it.density } ?: return
        write(to) { it.writeBytes(icon.data!!) }
    }

    private fun Info.toPackage(file: File): PackageInfo {
        val metadata = metadata
        val signers = certificates.map { Signature(it.hexToByteArray()) }.toTypedArray()
        return PackageInfo().also {
            it.packageName = packageName
            it.versionName = versionName
            it.versionCode = versionCode.toInt()
            it.reqFeatures = features.map { name -> FeatureInfo().apply { this.name = name } }.toTypedArray()
            it.signatures = signers
            it.signingInfo = SigningInfo(signers)
            it.applicationInfo = ApplicationInfo().apply {
                packageName = it.packageName
                nonLocalizedLabel = label
                sourceDir = file.path
                publicSourceDir = file.path
                metaData = Bundle().apply { metadata.forEach { (key, value) -> put(key, value) } }
                iconLoader = java.util.function.Supplier { icon(file) }
            }
        }
    }

    /** Android gives numbers and booleans their type when the package is built. */
    private fun Bundle.put(key: String, value: String) {
        val isText = key.substringAfterLast('.') in listOf("class", "factory", "name")
        val number = value.toIntOrNull() ?: value.takeIf { it.startsWith("0x") }?.drop(2)?.toIntOrNull(16)
        when {
            isText -> putString(key, value)
            number != null -> putInt(key, number)
            value == "true" || value == "false" -> putBoolean(key, value.toBoolean())
            else -> putString(key, value)
        }
    }

    private fun icon(file: File): Drawable? = saved(file, "png").takeIf { it.exists() }
        ?.let { Bitmap(MacImages.decode(it.readBytes())) }
        ?.let { BitmapDrawable(MacContext.resources, it) }

    private val locks = java.util.concurrent.ConcurrentHashMap<String, Any>()

    private fun jar(file: File): File = synchronized(locks.getOrPut(file.path) { Any() }) {
        val jar = saved(file, "jar")
        if (!jar.exists()) write(jar) { convert(file, it) }
        jar
    }

    private fun convert(file: File, to: File) {
        // A method that can't be converted throws an error when it's used, the others work
        var hasProblem = false
        val handler = object : BaseDexExceptionHandler() {
            override fun handleMethodTranslateException(
                method: com.googlecode.d2j.Method?,
                node: com.googlecode.d2j.node.DexMethodNode?,
                visitor: org.objectweb.asm.MethodVisitor?,
                error: java.lang.Exception?,
            ) {
                hasProblem = true
                super.handleMethodTranslateException(method, node, visitor, error)
            }
        }
        val reader = DexConstructors(MultiDexFileReader.open(file.readBytes()))
        Dex2jar.from(reader)
            .withExceptionHandler(handler)
            .reUseReg(false)
            .topoLogicalSort()
            .skipDebug(true)
            .optimizeSynchronized(false)
            .printIR(false)
            .noCode(false)
            .skipExceptions(false)
            .dontSanitizeNames(true)
            .computeFrames(true)
            .to(to.toPath())
        if (hasProblem) logcat(LogPriority.WARN) { "Parts of ${file.name} couldn't be converted" }
        useJava8(reader.interfacesWithCode, to)
        addAssets(file, to)
    }

    private fun useJava8(classes: List<String>, jar: File) {
        if (classes.isEmpty()) return
        java.nio.file.FileSystems.newFileSystem(jar.toPath()).use { files ->
            classes.forEach { name ->
                val path = files.getPath("/$name.class")
                val bytes = java.nio.file.Files.readAllBytes(path)
                if (bytes[CLASS_VERSION] < JAVA_8) {
                    bytes[CLASS_VERSION] = JAVA_8
                    java.nio.file.Files.write(path, bytes)
                }
            }
        }
    }

    /** Some extensions have files next to their code, which they get from the class loader. */
    private fun addAssets(from: File, to: File) {
        java.util.zip.ZipFile(from).use { apk ->
            val files = apk.entries().asSequence().filter {
                !it.isDirectory && (it.name.startsWith("assets/") || it.name.startsWith("META-INF/services/"))
            }.toList()
            if (files.isEmpty()) return
            java.nio.file.FileSystems.newFileSystem(to.toPath()).use { jar ->
                files.forEach { entry ->
                    val target = jar.getPath("/").resolve(entry.name).normalize()
                    java.nio.file.Files.createDirectories(target.parent)
                    apk.getInputStream(entry).use {
                        java.nio.file.Files.copy(it, target, java.nio.file.StandardCopyOption.REPLACE_EXISTING)
                    }
                }
            }
        }
    }

    private fun saved(file: File, extension: String) = File(
        MacDirs.extensions,
        "${file.nameWithoutExtension}-$VERSION-${file.length()}-${file.lastModified()}.$extension",
    )

    /** The file is only there when it's complete. */
    private fun write(file: File, block: (File) -> Unit) {
        val temp = File.createTempFile("saving", ".${file.extension}", file.parentFile)
        try {
            temp.delete()
            block(temp)
            check(temp.renameTo(file)) { "Failed to save ${file.name}" }
        } finally {
            temp.delete()
        }
    }
}

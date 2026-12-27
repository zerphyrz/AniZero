// Takes source files from the Android app, except the ones this build has its own version of (a file
// with the same path in src/main/kotlin) and the ones that only make sense on Android.

abstract class SharedSources : Sync() {
    @get:Input
    abstract val androidOnly: ListProperty<String>

    /** Small changes: "@ file", then "-" lines and the "+" lines that take their place. "-..." is anything. */
    @get:Input
    abstract val changes: Property<String>

    @TaskAction
    fun change() {
        var file: File? = null
        val old = mutableListOf<String>()
        val new = mutableListOf<String>()
        fun apply() {
            if (old.isEmpty()) return
            val text = file!!.readText()
            val before = old.joinToString("") { if (it == "...") "(?:.*\n)*?" else Regex.escape("$it\n") }
            val pattern = Regex(before)
            // The Android app has changed, the Mac one has to follow
            check(pattern in text) { "mac.patch doesn't fit anymore, not found in ${file!!.name}:\n$old" }
            file!!.writeText(text.replace(pattern) { new.joinToString("") { line -> "$line\n" } })
            old.clear()
            new.clear()
        }
        changes.get().lines().forEach { line ->
            when (line.firstOrNull()) {
                '@' -> {
                    apply()
                    file = destinationDir.resolve(line.drop(2).trim())
                }
                '-' -> {
                    if (new.isNotEmpty()) apply()
                    old += line.drop(1)
                }
                '+' -> new += line.drop(1)
                else -> apply()
            }
        }
        apply()
    }
}

val sharedSources = tasks.register<SharedSources>("sharedSources") {
    changes = file("mac.patch").takeIf { it.exists() }?.readText().orEmpty()
    into(layout.buildDirectory.dir("shared-sources"))
    val own = layout.projectDirectory.dir("src/main/kotlin").asFileTree.matching { include("**/*.kt") }
    val replaced = provider { own.files.map { it.relativeTo(file("src/main/kotlin")).invariantSeparatorsPath }.toSet() }
    inputs.property("replaced", replaced)
    include("**/*.kt")
    exclude { it.path in replaced.get() }
    exclude { element -> androidOnly.get().any { element.path.matches(Regex(it)) } }
    includeEmptyDirs = false
    // There is only one platform in this build
    filter { line ->
        line.replace(ACTUAL, "$1")
            .replace(COIL, "$1(coil3.PlatformContext.INSTANCE)")
            .replace("NotificationManagerCompat.IMPORTANCE", "NotificationManagerCompat.Companion.IMPORTANCE")
            // Reacts to right clicks too
            .replace("androidx.compose.foundation.combinedClickable", "app.anizero.mac.combinedClickable")
            .takeUnless { SYSTEM_WINDOWS.matches(it) }
    }
    duplicatesStrategy = DuplicatesStrategy.FAIL
}

val ACTUAL =
    Regex(
        """^(\s*(?:(?:override|suspend) )*)actual (?=(suspend |override |inline )?(fun|class|val|typealias|constructor)\b)""",
    )

// The image loader does not know the context of Android here
val COIL = Regex("""\b(Image(?:Request|Loader)\.Builder)\([^()]*\)""")

// Dialogs have no system bars to care about
val SYSTEM_WINDOWS = Regex("""\s*decorFitsSystemWindows = (true|false),.*""")

extra["sharedSources"] = sharedSources

package eu.kanade.tachiyomi.data.storage

import android.net.Uri
import android.text.TextUtils
import com.hippo.unifile.UniFile
import eu.kanade.tachiyomi.animesource.AnimeSource
import eu.kanade.tachiyomi.data.download.anime.AnimeDownloadProvider
import io.kotest.matchers.collections.shouldBeEmpty
import io.kotest.matchers.collections.shouldContainExactly
import io.kotest.matchers.collections.shouldContainExactlyInAnyOrder
import io.kotest.matchers.shouldBe
import io.mockk.every
import io.mockk.mockk
import io.mockk.mockkStatic
import io.mockk.unmockkStatic
import org.junit.jupiter.api.AfterEach
import org.junit.jupiter.api.BeforeEach
import org.junit.jupiter.api.Test
import org.junit.jupiter.api.io.TempDir
import tachiyomi.domain.entries.anime.model.Anime
import tachiyomi.domain.items.episode.model.Episode
import tachiyomi.domain.storage.service.ExtraStorageFolder
import tachiyomi.domain.storage.service.StorageManager
import tachiyomi.source.local.io.EntryFolders
import tachiyomi.source.local.io.anime.LocalAnimeSourceFileSystem
import java.io.File

class MultipleStorageFoldersTest {

    @TempDir
    lateinit var dir: File

    private val storageManager = mockk<StorageManager>()
    private val source = mockk<AnimeSource> { every { this@mockk.toString() } returns "Source (EN)" }

    @BeforeEach
    fun setup() {
        // UniFile uses these, and they only exist on Android
        mockkStatic(TextUtils::class, Uri::class)
        every { TextUtils.isEmpty(any()) } answers { firstArg<CharSequence?>().isNullOrEmpty() }
        every { Uri.fromFile(any()) } answers {
            val path = firstArg<File>().path
            mockk { every { this@mockk.toString() } returns "file://$path" }
        }
        use()
    }

    @AfterEach
    fun tearDown() = unmockkStatic(TextUtils::class, Uri::class)

    /** Uses the folder "main" as the storage location, and the others like the extra folders. */
    private fun use(vararg extra: String) {
        val folders = extra.map { ExtraStorageFolder.of(folder(it)) }
        every { storageManager.getDownloadsDirectories() } returns
            listOf(folder("main/downloads")) + folders.mapNotNull { it.downloads }
        every { storageManager.getLocalAnimeSourceDirectories() } returns
            listOf(folder("main/localanime")) + folders.mapNotNull { it.localAnime }
        every { storageManager.getEntryDirectories() } returns folders.filter { it.hasEntries }.map { it.root }
    }

    private fun folder(path: String) = UniFile.fromFile(File(dir, path).apply { mkdirs() })!!

    private fun files(vararg paths: String) = paths.forEach {
        File(dir, it).apply { parentFile!!.mkdirs() }.writeText("x")
    }

    private fun UniFile.path() = File(filePath!!).relativeTo(dir).path

    @Test
    fun `an extra folder is used without creating anything in it`() {
        files("old/downloads/Source (EN)/A/1/1.mkv", "old/localanime/B/1.mkv")
        val old = ExtraStorageFolder.of(folder("old"))
        old.downloads!!.path() shouldBe "old/downloads"
        old.localAnime!!.path() shouldBe "old/localanime"
        old.localManga shouldBe null
        File(dir, "old").list()!!.toList().shouldContainExactlyInAnyOrder("downloads", "localanime")
    }

    @Test
    fun `one of the app's own folders can be chosen directly`() {
        val downloads = ExtraStorageFolder.of(folder("old/downloads"))
        downloads.downloads!!.path() shouldBe "old/downloads"
        downloads.hasEntries shouldBe false
        ExtraStorageFolder.of(folder("old/localanime")).localAnime!!.path() shouldBe "old/localanime"
        val backups = ExtraStorageFolder.of(folder("old/autobackup"))
        listOfNotNull(backups.downloads, backups.localAnime, backups.localManga).shouldBeEmpty()
        backups.hasEntries shouldBe false
    }

    @Test
    fun `local anime of all folders are found, with the episodes of one anime together`() {
        files(
            "main/localanime/A/1.mkv",
            "main/localanime/A/cover.jpg",
            "sd/localanime/A/2.mkv",
            "sd/localanime/A/cover.jpg",
            "sd/localanime/B/1.mkv",
            "plain/C/1.mkv",
            "plain/D/Season 1/1.mkv",
            "Single/1.mkv",
        )
        use("sd", "plain", "Single")
        val files = LocalAnimeSourceFileSystem(storageManager)
        files.getFilesInBaseDirectory().map { it.name }.distinct()
            .shouldContainExactlyInAnyOrder("A", "B", "C", "D", "Single")
        files.getFilesInAnimeDirectory("A").map { it.path() }.shouldContainExactlyInAnyOrder(
            "main/localanime/A/1.mkv",
            "main/localanime/A/cover.jpg",
            "sd/localanime/A/2.mkv",
        )
        files.findFile("A/2.mkv")!!.path() shouldBe "sd/localanime/A/2.mkv"
        files.findFile("D/Season 1/1.mkv")!!.path() shouldBe "plain/D/Season 1/1.mkv"
        files.findFile("Single/1.mkv")!!.path() shouldBe "Single/1.mkv"
        files.findFile("A/3.mkv") shouldBe null
        files.getAnimeDirectory("A")!!.path() shouldBe "main/localanime/A"
    }

    @Test
    fun `anime and manga in the same folder are told apart`() {
        files(
            "mix/Anime/1.mkv",
            "mix/Seasons/Season 1/1.mp4",
            "mix/Manga/1.cbz",
            "mix/Images/Chapter 1/1.jpg",
            "mix/Photos/1.jpg",
            "mix/Documents/a.txt",
            "mix/.hidden/1.mkv",
            "mix/downloads/Source (EN)/A/1/1.mkv",
            "mix/note.txt",
        )
        folder("mix/Empty")
        fun find(kind: EntryFolders.Kind) = EntryFolders.find(folder("mix"), kind).map { it.name }
        find(EntryFolders.Kind.ANIME).shouldContainExactlyInAnyOrder("Anime", "Seasons")
        find(EntryFolders.Kind.MANGA).shouldContainExactlyInAnyOrder("Manga", "Images")
    }

    @Test
    fun `downloads of all folders are found`() {
        files(
            "main/downloads/Source (EN)/A/One/1.mkv",
            "sd/downloads/Source (EN)/A/One/1.mkv",
            "sd/downloads/Source (EN)/A/Two/2.mkv",
        )
        val provider = AnimeDownloadProvider(mockk(), storageManager)
        provider.findEpisodeDir("Two", null, "A", source) shouldBe null

        use("sd")
        val found = provider.findEpisode("Two", null, "A", source)!!
        found.sourceDir.path() shouldBe "sd/downloads/Source (EN)"
        found.animeDir.path() shouldBe "sd/downloads/Source (EN)/A"
        found.episodeDir.path() shouldBe "sd/downloads/Source (EN)/A/Two"
        // The storage location comes first
        provider.findEpisodeDir("One", null, "A", source)!!.path() shouldBe "main/downloads/Source (EN)/A/One"
        provider.findEpisodeDir("Three", null, "A", source) shouldBe null

        // All copies have to be deleted, or the episode would still be there
        val episodes = listOf("One", "Two", "Three").map { Episode.create().copy(name = it) }
        val (animeDirs, episodeDirs) = provider.findEpisodeDirs(episodes, Anime.create().copy(title = "A"), source)
        animeDirs.map { it.path() }
            .shouldContainExactly("main/downloads/Source (EN)/A", "sd/downloads/Source (EN)/A")
        episodeDirs.map { it.path() }.shouldContainExactly(
            "main/downloads/Source (EN)/A/One",
            "sd/downloads/Source (EN)/A/One",
            "sd/downloads/Source (EN)/A/Two",
        )
    }
}

package eu.kanade.presentation.more.settings.screen.about

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Badge
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import com.mikepenz.aboutlibraries.Libs
import com.mikepenz.aboutlibraries.entity.Library
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.Screen
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import tachiyomi.i18n.MR
import tachiyomi.presentation.core.components.FastScrollLazyColumn
import tachiyomi.presentation.core.components.material.Scaffold
import tachiyomi.presentation.core.i18n.stringResource

/** The list of the library is made for another version of Compose. */
class OpenSourceLicensesScreen : Screen() {
    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        val libraries by produceState(emptyList<Library>()) { value = withContext(Dispatchers.IO) { read() } }
        Scaffold(
            topBar = { scrollBehavior ->
                AppBar(
                    title = stringResource(MR.strings.licenses),
                    navigateUp = navigator::pop,
                    scrollBehavior = scrollBehavior,
                )
            },
        ) { contentPadding ->
            FastScrollLazyColumn(contentPadding = contentPadding) {
                items(libraries, key = { it.uniqueId }) { library ->
                    LibraryItem(library) {
                        val license = library.licenses.firstOrNull()
                        navigator.push(
                            OpenSourceLibraryLicenseScreen(
                                name = library.name,
                                website = library.website,
                                license = license?.licenseContent.orEmpty().replace("\n", "<br />")
                                    .ifEmpty { license?.url.orEmpty() },
                            ),
                        )
                    }
                }
            }
        }
    }

    private fun read(): List<Library> {
        val json = javaClass.getResource("/assets/aboutlibraries.json")?.readText() ?: return emptyList()
        return Libs.Builder().withJson(json).build().libraries.sortedBy { it.name.lowercase() }
    }

    @Composable
    private fun LibraryItem(library: Library, onClick: () -> Unit) {
        Column(
            modifier = Modifier.fillMaxWidth().clickable(onClick = onClick).padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            Row {
                Text(library.name, Modifier.weight(1f), style = MaterialTheme.typography.titleLarge)
                Text(library.artifactVersion.orEmpty(), style = MaterialTheme.typography.bodyMedium)
            }
            val author = library.developers.mapNotNull { it.name }.ifEmpty { listOfNotNull(library.organization?.name) }
            if (author.isNotEmpty()) Text(author.joinToString(), style = MaterialTheme.typography.bodyMedium)
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                library.licenses.forEach {
                    Badge(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary,
                    ) { Text(it.name) }
                }
            }
        }
    }
}

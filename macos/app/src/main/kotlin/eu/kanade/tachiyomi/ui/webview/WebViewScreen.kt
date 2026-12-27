package eu.kanade.tachiyomi.ui.webview

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import app.anizero.mac.MacWebPages
import cafe.adriel.voyager.navigator.LocalNavigator
import cafe.adriel.voyager.navigator.currentOrThrow
import eu.kanade.presentation.components.AppBar
import eu.kanade.presentation.util.AssistContentScreen
import eu.kanade.presentation.util.Screen
import tachiyomi.presentation.core.components.material.Scaffold
import java.awt.EventQueue

/** Opens the page in its own window, and goes back once that is closed. */
class WebViewScreen(
    private val url: String,
    private val initialTitle: String? = null,
    private val sourceId: Long? = null,
) : Screen(), AssistContentScreen {

    override fun onProvideAssistUrl() = url

    @Composable
    override fun Content() {
        val navigator = LocalNavigator.currentOrThrow
        LaunchedEffect(Unit) {
            WebViewActivity.open(url, sourceId, initialTitle) {
                EventQueue.invokeLater { if (navigator.lastItem == this@WebViewScreen) navigator.pop() }
            }
        }
        Scaffold(
            topBar = {
                AppBar(
                    title = initialTitle,
                    navigateUp = {
                        MacWebPages.close()
                        if (navigator.lastItem == this) navigator.pop()
                    },
                    scrollBehavior = it,
                )
            },
        ) { contentPadding ->
            Column(
                modifier = Modifier.fillMaxSize().padding(contentPadding),
                verticalArrangement = Arrangement.spacedBy(16.dp, Alignment.CenterVertically),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                CircularProgressIndicator()
                Text(url)
            }
        }
    }
}

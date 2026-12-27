package androidx.activity.compose

import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState

class ManagedActivityResultLauncher<I, O>(private val start: (I) -> Unit) {
    fun launch(input: I) = start(input)
}

@Composable
fun <I, O> rememberLauncherForActivityResult(
    contract: ActivityResultContracts.Contract<I, O>,
    onResult: (O) -> Unit,
): ManagedActivityResultLauncher<I, O> {
    val current by rememberUpdatedState(onResult)
    return remember(contract::class) {
        ManagedActivityResultLauncher { contract.launch(it) { result -> current(result) } }
    }
}

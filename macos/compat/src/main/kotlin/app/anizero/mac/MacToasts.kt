package app.anizero.mac

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/** The short message at the bottom of the window. */
object MacToasts {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val _current = MutableStateFlow<Pair<Any, String>?>(null)
    val current = _current.asStateFlow()

    fun show(owner: Any, text: String, long: Boolean) {
        val toast = owner to text
        _current.value = toast
        scope.launch {
            delay(if (long) 3500 else 2000)
            _current.compareAndSet(toast, null)
        }
    }

    fun cancel(owner: Any) {
        val now = _current.value
        if (now?.first === owner) _current.compareAndSet(now, null)
    }
}

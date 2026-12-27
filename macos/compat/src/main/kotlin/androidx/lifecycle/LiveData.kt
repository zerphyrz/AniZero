package androidx.lifecycle

import kotlinx.coroutines.flow.Flow

/** Only what turns it back into a flow is used. */
class LiveData<T>(internal val flow: Flow<T>)

fun <T> LiveData<T>.asFlow(): Flow<T> = flow

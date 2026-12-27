package androidx.work

import android.content.Context
import app.anizero.mac.MacNetwork
import app.anizero.mac.MacPower
import app.anizero.mac.MacPreferences
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.TimeUnit

/*
 * Background jobs, with the interface of Android's WorkManager. They run while the app is open: a
 * periodic job that became due while it was closed runs shortly after the next start.
 */

class Data internal constructor(internal val values: Map<String, Any?>) {
    val keyValueMap: Map<String, Any?> get() = values
    fun getString(key: String) = values[key] as? String
    fun getBoolean(key: String, default: Boolean) = values[key] as? Boolean ?: default
    fun getInt(key: String, default: Int) = values[key] as? Int ?: default
    fun getLong(key: String, default: Long) = values[key] as? Long ?: default
    fun getStringArray(key: String): Array<String>? {
        @Suppress("UNCHECKED_CAST")
        return values[key] as? Array<String>
    }
    fun getLongArray(key: String) = values[key] as? LongArray
    fun getBooleanArray(key: String) = values[key] as? BooleanArray

    companion object {
        val EMPTY = Data(emptyMap())
    }
}

fun workDataOf(vararg pairs: Pair<String, Any?>) = Data(pairs.toMap())

enum class NetworkType { NOT_REQUIRED, CONNECTED, UNMETERED, NOT_ROAMING, METERED }
enum class ExistingWorkPolicy { REPLACE, KEEP, APPEND, APPEND_OR_REPLACE }
enum class ExistingPeriodicWorkPolicy { KEEP, REPLACE, UPDATE, CANCEL_AND_REENQUEUE }
enum class BackoffPolicy { EXPONENTIAL, LINEAR }
enum class OutOfQuotaPolicy { RUN_AS_NON_EXPEDITED_WORK_REQUEST, DROP_WORK_REQUEST }

class Constraints(
    val requiredNetworkRequest: android.net.NetworkRequest? = null,
    val requiredNetworkType: NetworkType = NetworkType.NOT_REQUIRED,
    val requiresCharging: Boolean = false,
    val requiresBatteryNotLow: Boolean = false,
) {
    class Builder {
        private var network = NetworkType.NOT_REQUIRED
        private var charging = false
        private var battery = false
        fun setRequiredNetworkType(type: NetworkType) = apply { network = type }
        fun setRequiredNetworkRequest(request: android.net.NetworkRequest, type: NetworkType) = apply { network = type }
        fun setRequiresCharging(value: Boolean) = apply { charging = value }
        fun setRequiresBatteryNotLow(value: Boolean) = apply { battery = value }
        fun build() = Constraints(null, network, charging, battery)
    }

    internal fun areMet() = requiredNetworkType == NetworkType.NOT_REQUIRED || MacNetwork.isOnline
}

class WorkerParameters internal constructor(
    val id: UUID,
    val inputData: Data,
    val tags: Set<String>,
    val runAttemptCount: Int,
)

class ForegroundInfo(val notificationId: Int, val notification: android.app.Notification, val type: Int = 0)

abstract class ListenableWorker(val applicationContext: Context, private val params: WorkerParameters) {
    val inputData get() = params.inputData
    val tags get() = params.tags
    val id get() = params.id
    val runAttemptCount get() = params.runAttemptCount

    @Volatile
    var isStopped = false
        internal set

    sealed class Result {
        object Success : Result()
        object Failure : Result()
        object Retry : Result()

        companion object {
            fun success(): Result = Success
            fun failure(): Result = Failure
            fun retry(): Result = Retry
        }
    }
}

abstract class CoroutineWorker(context: Context, params: WorkerParameters) : ListenableWorker(context, params) {
    abstract suspend fun doWork(): Result

    open suspend fun getForegroundInfo(): ForegroundInfo = error("Not implemented")

    /** The app has no background state to leave on a Mac. */
    suspend fun setForeground(@Suppress("UNUSED_PARAMETER") info: ForegroundInfo) = Unit
}

class WorkInfo(
    val id: UUID,
    val state: State,
    val tags: Set<String>,
    val nextScheduleTimeMillis: Long = Long.MAX_VALUE,
    val runAttemptCount: Int = 0,
) {
    enum class State {
        ENQUEUED,
        RUNNING,
        SUCCEEDED,
        FAILED,
        BLOCKED,
        CANCELLED,
        ;

        val isFinished get() = this == SUCCEEDED || this == FAILED || this == CANCELLED
    }
}

class WorkQuery private constructor(internal val tags: Set<String>, internal val states: Set<WorkInfo.State>) {
    companion object {
        fun fromStates(vararg states: WorkInfo.State) = WorkQuery(emptySet(), states.toSet())
    }

    class Builder private constructor(private val tags: List<String>) {
        private var states = emptyList<WorkInfo.State>()
        fun addStates(states: List<WorkInfo.State>) = apply { this.states = states }
        fun build() = WorkQuery(tags.toSet(), states.toSet())

        companion object {
            fun fromTags(tags: List<String>) = Builder(tags)
            fun fromStates(states: List<WorkInfo.State>) = Builder(emptyList()).addStates(states)
        }
    }
}

open class WorkRequest internal constructor(
    internal val worker: Class<out CoroutineWorker>,
    internal val tags: Set<String>,
    internal val input: Data,
    internal val constraints: Constraints,
    internal val delayMillis: Long,
    internal val backoffMillis: Long,
    internal val intervalMillis: Long?,
) {
    val id: UUID = UUID.randomUUID()
}

class OneTimeWorkRequest internal constructor(builder: WorkRequestBuilder<*>) :
    WorkRequest(
        builder.worker,
        builder.tags + builder.worker.name,
        builder.input,
        builder.constraints,
        builder.delayMillis,
        builder.backoffMillis,
        null,
    )

class PeriodicWorkRequest internal constructor(builder: WorkRequestBuilder<*>, interval: Long) :
    WorkRequest(
        builder.worker,
        builder.tags + builder.worker.name,
        builder.input,
        builder.constraints,
        builder.delayMillis,
        builder.backoffMillis,
        interval,
    )

class WorkRequestBuilder<R>(
    internal val worker: Class<out CoroutineWorker>,
    private val create: (WorkRequestBuilder<R>) -> R,
) {
    internal val tags = mutableSetOf<String>()
    internal var input = Data.EMPTY
    internal var constraints = Constraints()
    internal var delayMillis = 0L
    internal var backoffMillis = 30_000L

    fun addTag(tag: String) = apply { tags += tag }
    fun setInputData(data: Data) = apply { input = data }
    fun setConstraints(value: Constraints) = apply { constraints = value }
    fun setInitialDelay(duration: Long, unit: TimeUnit) = apply { delayMillis = unit.toMillis(duration) }
    fun setInitialDelay(duration: java.time.Duration) = apply { delayMillis = duration.toMillis() }
    fun setExpedited(@Suppress("UNUSED_PARAMETER") policy: OutOfQuotaPolicy) = this
    fun setBackoffCriteria(@Suppress("UNUSED_PARAMETER") policy: BackoffPolicy, delay: Long, unit: TimeUnit) =
        apply { backoffMillis = unit.toMillis(delay) }
    fun setBackoffCriteria(policy: BackoffPolicy, delay: java.time.Duration) =
        setBackoffCriteria(policy, delay.toMillis(), TimeUnit.MILLISECONDS)
    fun build(): R = create(this)
}

inline fun <reified W : CoroutineWorker> OneTimeWorkRequestBuilder() =
    WorkRequestBuilder(W::class.java, ::oneTime)

inline fun <reified W : CoroutineWorker> PeriodicWorkRequestBuilder(interval: Long, unit: TimeUnit) =
    PeriodicWorkRequestBuilder<W>(interval, unit, interval, unit)

inline fun <reified W : CoroutineWorker> PeriodicWorkRequestBuilder(
    interval: Long,
    unit: TimeUnit,
    @Suppress("UNUSED_PARAMETER") flex: Long,
    @Suppress("UNUSED_PARAMETER") flexUnit: TimeUnit,
) = WorkRequestBuilder(W::class.java) { periodic(it, unit.toMillis(interval)) }

@PublishedApi
internal fun oneTime(builder: WorkRequestBuilder<OneTimeWorkRequest>) = OneTimeWorkRequest(builder)

@PublishedApi
internal fun periodic(builder: WorkRequestBuilder<PeriodicWorkRequest>, interval: Long) =
    PeriodicWorkRequest(builder, interval)

class WorkManager private constructor(private val context: Context) {
    private class Entry(val name: String, val request: WorkRequest) {
        lateinit var job: Job

        /** Replaced by another job with the same name, so it must not be shown any more. */
        var replaced = false
    }

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val entries = mutableMapOf<String, Entry>()
    private val infos = MutableStateFlow<Map<UUID, WorkInfo>>(emptyMap())
    private val lastRuns by lazy { MacPreferences("background_jobs") }

    @Synchronized
    fun enqueueUniqueWork(name: String, policy: ExistingWorkPolicy, request: OneTimeWorkRequest) =
        start(name, request, keep = policy == ExistingWorkPolicy.KEEP)

    @Synchronized
    fun enqueueUniquePeriodicWork(name: String, policy: ExistingPeriodicWorkPolicy, request: PeriodicWorkRequest) =
        start(name, request, keep = policy == ExistingPeriodicWorkPolicy.KEEP)

    @Synchronized
    fun enqueue(request: WorkRequest) = start(request.id.toString(), request, keep = false)

    private fun start(name: String, request: WorkRequest, keep: Boolean) {
        val old = entries[name]
        if (old?.job?.isActive == true && keep) return
        // An UPDATE of a running periodic job lets it finish, and the new times count from then on
        old?.replaced = true
        val entry = Entry(name, request)
        entries[name] = entry
        publish(entry, WorkInfo.State.ENQUEUED)
        entry.job = scope.launch {
            old?.job?.cancelAndJoin()
            if (request.intervalMillis == null) runOnce(entry) else runPeriodically(entry, request.intervalMillis)
        }
    }

    private suspend fun runPeriodically(entry: Entry, interval: Long) {
        while (true) {
            val last = lastRuns.getLong(entry.name, 0L)
            val now = System.currentTimeMillis()
            if (last == 0L) lastRuns.edit().putLong(entry.name, now).apply()
            val next = (if (last in 1..now) last else now) + interval
            publish(entry, WorkInfo.State.ENQUEUED, next)
            // In parts: a delay does not count the time the Mac sleeps
            while (System.currentTimeMillis() < next) {
                delay((next - System.currentTimeMillis()).coerceIn(1_000L, 10 * 60_000L))
            }
            // Not in the middle of the start of the app
            delay(20_000)
            runOnce(entry)
            lastRuns.edit().putLong(entry.name, System.currentTimeMillis()).apply()
        }
    }

    private suspend fun runOnce(entry: Entry) {
        val request = entry.request
        delay(request.delayMillis)
        var attempt = 0
        while (true) {
            while (!request.constraints.areMet()) delay(15_000)
            val params = WorkerParameters(request.id, request.input, request.tags, attempt)
            val worker = request.worker.getConstructor(Context::class.java, WorkerParameters::class.java)
                .newInstance(context, params)
            publish(entry, WorkInfo.State.RUNNING, attempt = attempt)
            MacPower.hold(worker)
            val result = try {
                worker.doWork()
            } catch (e: CancellationException) {
                worker.isStopped = true
                publish(entry, WorkInfo.State.CANCELLED)
                throw e
            } catch (e: Throwable) {
                System.getLogger("WorkManager").log(System.Logger.Level.ERROR, entry.name, e)
                ListenableWorker.Result.failure()
            } finally {
                MacPower.release(worker)
            }
            if (result != ListenableWorker.Result.Retry) {
                val success = result == ListenableWorker.Result.Success
                publish(entry, if (success) WorkInfo.State.SUCCEEDED else WorkInfo.State.FAILED)
                return
            }
            publish(entry, WorkInfo.State.ENQUEUED, attempt = attempt)
            delay((request.backoffMillis shl attempt.coerceAtMost(6)).coerceAtMost(5 * 3_600_000L))
            attempt++
        }
    }

    private fun publish(entry: Entry, state: WorkInfo.State, next: Long = Long.MAX_VALUE, attempt: Int = 0) {
        val id = entry.request.id
        infos.update { all ->
            if (entry.replaced && state != WorkInfo.State.RUNNING) return@update all - id
            val info = WorkInfo(id, state, entry.request.tags, next, attempt)
            // Only a few finished ones are worth keeping
            val finished = all.values.filter { it.state.isFinished && it.id != id }
            all - finished.dropLast(20).map { it.id }.toSet() + (id to info)
        }
    }

    @Synchronized
    fun cancelUniqueWork(name: String) {
        cancel(entries.remove(name) ?: return)
    }

    @Synchronized
    fun cancelAllWorkByTag(tag: String) {
        val found = entries.filterValues { tag in it.request.tags }
        entries -= found.keys
        found.values.forEach(::cancel)
    }

    @Synchronized
    fun cancelAllWork() {
        entries.values.forEach(::cancel)
        entries.clear()
    }

    @Synchronized
    fun cancelWorkById(id: UUID) {
        cancelUniqueWork(entries.entries.find { it.value.request.id == id }?.key ?: return)
    }

    private fun cancel(entry: Entry) {
        val waiting = infos.value[entry.request.id]?.state == WorkInfo.State.ENQUEUED
        entry.job.cancel()
        if (waiting) publish(entry, WorkInfo.State.CANCELLED)
    }

    fun pruneWork() = infos.update { all -> all.filterValues { !it.state.isFinished } }

    fun getWorkInfosByTag(tag: String): CompletableFuture<List<WorkInfo>> =
        CompletableFuture.completedFuture(infos.value.values.filter { tag in it.tags })

    fun getWorkInfosByTagFlow(tag: String): Flow<List<WorkInfo>> = select { tag in it.tags }

    fun getWorkInfosForUniqueWorkFlow(name: String): Flow<List<WorkInfo>> =
        select { it.id == synchronized(this) { entries[name]?.request?.id } }

    fun getWorkInfosForUniqueWork(name: String): CompletableFuture<List<WorkInfo>> {
        val id = synchronized(this) { entries[name]?.request?.id }
        return CompletableFuture.completedFuture(infos.value.values.filter { it.id == id })
    }

    fun getWorkInfosForUniqueWorkLiveData(name: String) =
        androidx.lifecycle.LiveData(getWorkInfosForUniqueWorkFlow(name))

    fun getWorkInfos(query: WorkQuery): CompletableFuture<List<WorkInfo>> =
        CompletableFuture.completedFuture(infos.value.values.filter(query::matches))

    fun getWorkInfosFlow(query: WorkQuery): Flow<List<WorkInfo>> = select(query::matches)

    fun getWorkInfosLiveData(query: WorkQuery) = androidx.lifecycle.LiveData(getWorkInfosFlow(query))

    fun getWorkInfosByTagLiveData(tag: String) = androidx.lifecycle.LiveData(getWorkInfosByTagFlow(tag))

    private fun select(matches: (WorkInfo) -> Boolean) =
        infos.map { all -> all.values.filter(matches) }.distinctUntilChanged()

    companion object {
        @Volatile
        private var instance: WorkManager? = null

        fun getInstance(context: Context): WorkManager = instance ?: synchronized(this) {
            instance ?: WorkManager(context.applicationContext).also { instance = it }
        }
    }
}

private fun WorkQuery.matches(info: WorkInfo) =
    (tags.isEmpty() || tags.any { it in info.tags }) && (states.isEmpty() || info.state in states)

package app.ritm.app.data

import app.ritm.core.contract.Metric
import app.ritm.core.json.MetricJson
import app.ritm.core.json.identityKey
import java.util.concurrent.atomic.AtomicLong

/** Storage used by the uploader; Room in the app, an in-memory fake in tests. */
interface MetricQueueStore {
    suspend fun upsert(rows: List<QueuedMetric>)
    /** Rows already queued under these identities (any state). */
    suspend fun existing(identities: List<String>): List<QueuedMetric>
    suspend fun pending(limit: Int): List<QueuedMetric>
    suspend fun setState(rows: List<QueuedMetric>, state: Int)
}

class RoomMetricQueueStore(private val dao: QueuedMetricDao) : MetricQueueStore {
    override suspend fun upsert(rows: List<QueuedMetric>) = dao.upsert(rows)
    // SQLite limits the number of bound parameters; look rows up in chunks.
    override suspend fun existing(identities: List<String>) = identities.chunked(500).flatMap { dao.byIdentity(it) }
    override suspend fun pending(limit: Int) = dao.pending(limit)

    // Only rows not re-queued since they were read change state: a value re-queued while its batch
    // was in flight stays PENDING and is uploaded next time.
    override suspend fun setState(rows: List<QueuedMetric>, state: Int) {
        if (rows.isNotEmpty()) dao.setStateIfUnchanged(rows, state)
    }
}

/** Entry point for every producer (keyboard, sensors) that wants a metric uploaded. */
class MetricQueue(private val store: MetricQueueStore, private val clock: () -> Long = System::currentTimeMillis) {

    private val lastStamp = AtomicLong(0)

    /**
     * Queues metrics for upload. A metric whose value is unchanged since it was queued (and
     * possibly already sent) is left as it is, so re-reading yesterday's data or flushing the
     * same keyboard hour again does not re-send identical values or show them as waiting.
     */
    suspend fun enqueue(metrics: List<Metric>) {
        if (metrics.isEmpty()) return
        val known = store.existing(metrics.map { it.identityKey() }).associateBy { it.identity }
        val changed = metrics.filter { m -> known[m.identityKey()]?.value != m.value }
        if (changed.isEmpty()) return
        // Strictly increasing, so a value re-queued within the same millisecond is still "newer".
        val now = lastStamp.updateAndGet { last -> maxOf(clock(), last + 1) }
        store.upsert(changed.map { it.toQueued(now) })
    }

    companion object {
        fun Metric.toQueued(nowMs: Long) = QueuedMetric(
            identity = identityKey(),
            json = MetricJson.encode(this),
            date = date.toString(),
            hour = hour,
            source = source.wire,
            metric = metric.wire,
            value = value,
            state = UploadState.PENDING,
            updatedAtMs = nowMs,
        )
    }
}

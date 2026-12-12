package app.ritm.app.data

import app.ritm.core.contract.Metric
import app.ritm.core.json.MetricJson
import app.ritm.core.json.identityKey
import java.util.concurrent.atomic.AtomicLong

/** Storage used by the uploader; Room in the app, an in-memory fake in tests. */
interface MetricQueueStore {
    suspend fun upsert(rows: List<QueuedMetric>)
    suspend fun pending(limit: Int): List<QueuedMetric>
    suspend fun setState(rows: List<QueuedMetric>, state: Int)
}

class RoomMetricQueueStore(private val dao: QueuedMetricDao) : MetricQueueStore {
    override suspend fun upsert(rows: List<QueuedMetric>) = dao.upsert(rows)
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

    suspend fun enqueue(metrics: List<Metric>) {
        if (metrics.isEmpty()) return
        // Strictly increasing, so a value re-queued within the same millisecond is still "newer".
        val now = lastStamp.updateAndGet { last -> maxOf(clock(), last + 1) }
        store.upsert(metrics.map { it.toQueued(now) })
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

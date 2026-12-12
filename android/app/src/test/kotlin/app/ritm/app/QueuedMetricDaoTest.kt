package app.ritm.app

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import app.ritm.app.data.QueuedMetric
import app.ritm.app.data.RitmDatabase
import app.ritm.app.data.RoomMetricQueueStore
import app.ritm.app.data.UploadState
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.test.runTest
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Runs the real Room queries (Robolectric, in-memory database). */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [35], application = android.app.Application::class)
class QueuedMetricDaoTest {
    private lateinit var db: RitmDatabase
    private lateinit var store: RoomMetricQueueStore

    @Before fun open() {
        db = Room.inMemoryDatabaseBuilder(ApplicationProvider.getApplicationContext<Context>(), RitmDatabase::class.java)
            .allowMainThreadQueries().build()
        store = RoomMetricQueueStore(db.queuedMetricDao())
    }

    @After fun close() = db.close()

    private fun row(id: String, value: Double, at: Long, hour: Int? = 9) = QueuedMetric(
        identity = id, json = "{}", date = "2026-12-11", hour = hour, source = "keyboard",
        metric = "keystrokes_count", value = value, state = UploadState.PENDING, updatedAtMs = at,
    )

    @Test
    fun `a value re-queued during an upload stays pending`() = runTest {
        store.upsert(listOf(row("a", 10.0, at = 100), row("b", 20.0, at = 200)))
        val batch = store.pending(1000)

        // The keyboard re-sends hour "a" with more keystrokes while the batch is in flight.
        store.upsert(listOf(row("a", 15.0, at = 150)))
        store.setState(batch, UploadState.SENT)

        val pending = store.pending(1000)
        assertEquals(listOf("a"), pending.map { it.identity })
        assertEquals(15.0, pending.single().value, 0.0)
    }

    @Test
    fun `upsert replaces by identity and counts pending`() = runTest {
        val dao = db.queuedMetricDao()
        store.upsert(listOf(row("a", 1.0, at = 1), row("b", 2.0, at = 2)))
        store.upsert(listOf(row("a", 3.0, at = 3)))
        assertEquals(2, dao.observePendingCount().first())
        store.setState(store.pending(1000), UploadState.SENT)
        assertEquals(0, dao.observePendingCount().first())
        assertEquals(listOf(3.0, 2.0), dao.observeForDate("2026-12-11").first().sortedBy { it.identity }.map { it.value })
    }

    @Test
    fun `pending is oldest first and respects the limit`() = runTest {
        store.upsert((1..5).map { row("m$it", it.toDouble(), at = (10 - it).toLong()) })
        assertEquals(listOf("m5", "m4"), store.pending(2).map { it.identity })
    }

    @Test
    fun `a value re-queued in the same millisecond still counts as newer`() = runTest {
        val queue = app.ritm.app.data.MetricQueue(store) { 500L } // frozen clock
        val metric = app.ritm.core.contract.Metric(
            userId = "test-user-1", deviceId = "phone-test", deviceType = app.ritm.core.contract.DeviceType.PHONE,
            source = app.ritm.core.contract.Source.KEYBOARD, metric = app.ritm.core.contract.MetricName.KEYSTROKES_COUNT,
            value = 10.0, unit = "count", window = app.ritm.core.contract.Window.HOUR,
            date = java.time.LocalDate.of(2026, 12, 11), hour = 9, createdAt = java.time.Instant.EPOCH,
        )
        queue.enqueue(listOf(metric))
        val batch = store.pending(1000)
        queue.enqueue(listOf(metric.copy(value = 12.0)))
        store.setState(batch, UploadState.SENT)
        assertEquals(listOf(12.0), store.pending(1000).map { it.value })
    }

    @Test
    fun `re-queuing an unchanged value keeps it sent, a changed value is pending again`() = runTest {
        var now = 1_000L
        val queue = app.ritm.app.data.MetricQueue(store) { now }
        val metric = app.ritm.core.contract.Metric(
            userId = "test-user-1", deviceId = "phone-test", deviceType = app.ritm.core.contract.DeviceType.PHONE,
            source = app.ritm.core.contract.Source.ACTIVITY, metric = app.ritm.core.contract.MetricName.STEPS,
            value = 6840.0, unit = "count", window = app.ritm.core.contract.Window.DAY,
            date = java.time.LocalDate.of(2026, 12, 11), createdAt = java.time.Instant.EPOCH,
        )
        queue.enqueue(listOf(metric))
        store.setState(store.pending(1000), UploadState.SENT)

        now = 2_000L
        queue.enqueue(listOf(metric.copy(createdAt = java.time.Instant.ofEpochSecond(99)))) // same value, read again
        assertEquals(0, db.queuedMetricDao().observePendingCount().first())

        queue.enqueue(listOf(metric.copy(value = 7000.0)))
        assertEquals(listOf(7000.0), store.pending(1000).map { it.value })
    }
}

package app.ritm.app

import app.ritm.app.api.RitmApiFactory
import app.ritm.app.data.MetricQueue
import app.ritm.app.data.MetricQueueStore
import app.ritm.app.data.QueuedMetric
import app.ritm.app.data.UploadState
import app.ritm.app.sync.UploadOutcome
import app.ritm.app.sync.Uploader
import app.ritm.core.contract.DeviceType
import app.ritm.core.contract.Metric
import app.ritm.core.contract.MetricName
import app.ritm.core.contract.Source
import app.ritm.core.contract.Window
import kotlinx.coroutines.test.runTest
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import mockwebserver3.MockResponse
import mockwebserver3.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class UploaderTest {
    private lateinit var server: MockWebServer

    @Before fun start() { server = MockWebServer(); server.start() }
    @After fun stop() { server.close() }

    private class InMemoryStore : MetricQueueStore {
        val rows = linkedMapOf<String, QueuedMetric>()
        override suspend fun upsert(rows: List<QueuedMetric>) { rows.forEach { this.rows[it.identity] = it } }
        override suspend fun existing(identities: List<String>) = identities.mapNotNull { rows[it] }
        override suspend fun pending(limit: Int) = rows.values.filter { it.state == UploadState.PENDING }.take(limit)
        override suspend fun setState(rows: List<QueuedMetric>, state: Int) {
            rows.forEach { r -> this.rows[r.identity] = this.rows.getValue(r.identity).copy(state = state) }
        }
    }

    private fun hourly(hour: Int) = Metric(
        userId = "test-user-1", deviceId = "phone-test", deviceType = DeviceType.PHONE,
        source = Source.KEYBOARD, metric = MetricName.KEYSTROKES_COUNT, value = 100.0 + hour,
        unit = "count", window = Window.HOUR, date = LocalDate.of(2026, 12, 11), hour = hour,
        createdAt = Instant.parse("2026-12-11T10:00:00Z"),
    )

    private suspend fun storeWith(n: Int) = InMemoryStore().also { MetricQueue(it).enqueue((0 until n).map(::hourly)) }

    private fun uploader(store: InMemoryStore, batch: Int = 1000) =
        Uploader(store, RitmApiFactory.create(server.url("/").toString()), "rk_test", batch)

    @Test
    fun `accepted batches are marked sent and carry the API key`() = runTest {
        server.enqueue(MockResponse(code = 200, body = """{"accepted":3}"""))
        val store = storeWith(3)
        val outcome = uploader(store).uploadAll()

        assertEquals(UploadOutcome.Done(sent = 3, rejected = 0), outcome)
        assertTrue(store.rows.values.all { it.state == UploadState.SENT })
        val request = server.takeRequest()
        assertEquals("/metrics", request.url.encodedPath)
        assertEquals("rk_test", request.headers["X-API-Key"])
        val body = Json.parseToJsonElement(request.body!!.utf8()).jsonObject
        val first = body["metrics"]!!.jsonArray.first().jsonObject
        assertEquals("keystrokes_count", first["metric"]!!.jsonPrimitive.content)
        assertEquals(0, first["hour"]!!.jsonPrimitive.int)
    }

    @Test
    fun `batches never exceed the batch size`() = runTest {
        repeat(3) { server.enqueue(MockResponse(code = 200, body = """{"accepted":2}""")) }
        val store = storeWith(5)
        uploader(store, batch = 2).uploadAll()
        assertEquals(3, server.requestCount)
    }

    @Test
    fun `validation errors are not retried`() = runTest {
        server.enqueue(MockResponse(code = 422, body = """{"error":{"code":"validation_error","message":"x"}}"""))
        val store = storeWith(2)
        assertEquals(UploadOutcome.Done(sent = 0, rejected = 2), uploader(store).uploadAll())
        assertTrue(store.rows.values.all { it.state == UploadState.REJECTED })
    }

    @Test
    fun `server errors leave rows pending for a retry`() = runTest {
        server.enqueue(MockResponse(code = 500, body = """{"error":{"code":"internal_error","message":"x"}}"""))
        val store = storeWith(2)
        assertTrue(uploader(store).uploadAll() is UploadOutcome.RetryLater)
        assertTrue(store.rows.values.all { it.state == UploadState.PENDING })
    }

    @Test
    fun `re-queuing the same identity replaces the value`() = runTest {
        val store = InMemoryStore()
        val queue = MetricQueue(store)
        queue.enqueue(listOf(hourly(9)))
        queue.enqueue(listOf(hourly(9).copy(value = 500.0)))
        assertEquals(1, store.rows.size)
        assertEquals(500.0, store.rows.values.single().value, 0.0)
    }
}

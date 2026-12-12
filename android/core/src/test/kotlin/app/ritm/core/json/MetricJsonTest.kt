package app.ritm.core.json

import app.ritm.core.contract.DeviceType
import app.ritm.core.contract.Metric
import app.ritm.core.contract.MetricName
import app.ritm.core.contract.Source
import app.ritm.core.contract.Window
import com.fasterxml.jackson.databind.ObjectMapper
import com.networknt.schema.JsonSchema
import com.networknt.schema.JsonSchemaFactory
import com.networknt.schema.SchemaValidatorsConfig
import com.networknt.schema.SpecVersion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class MetricJsonTest {

    private val mapper = ObjectMapper()

    private val schema: JsonSchema by lazy {
        val config = SchemaValidatorsConfig.builder().formatAssertionsEnabled(true).build()
        JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
            .getSchema(RepoFiles.file("docs/schema/metric.json").readText(), config)
    }

    private fun assertSchemaValid(json: String) {
        val errors = schema.validate(mapper.readTree(json))
        assertTrue("schema errors for $json: $errors", errors.isEmpty())
    }

    @Test
    fun `sample fixture round-trips and stays schema-valid`() {
        val text = RepoFiles.file("docs/examples/metrics_sample.json").readText()
        val metrics = MetricJson.decodeList(text)
        assertTrue(metrics.isNotEmpty())

        val reencoded = MetricJson.encodeList(metrics)
        assertEquals(metrics, MetricJson.decodeList(reencoded))

        mapper.readTree(reencoded).forEach { assertSchemaValid(it.toString()) }
    }

    @Test
    fun `fixture covers every source`() {
        val metrics = MetricJson.decodeList(RepoFiles.file("docs/examples/metrics_sample.json").readText())
        assertEquals(Source.entries.toSet(), metrics.map { it.source }.toSet())
    }

    @Test
    fun `every catalogue metric serialises to a schema-valid object`() {
        for (name in MetricName.entries) {
            val window = if (Window.HOUR in name.allowedWindows) Window.HOUR else Window.DAY
            val deviceType = when (name.source) {
                Source.SLEEP, Source.ACTIVITY -> DeviceType.WATCH
                Source.KEYBOARD -> DeviceType.DESKTOP
                else -> DeviceType.PHONE
            }
            val value = when (name.unit) {
                "ratio" -> 0.25
                "count" -> 12.0
                else -> 30.0
            }
            val metric = Metric(
                userId = "test-user-1",
                deviceId = "device-1",
                deviceType = deviceType,
                source = name.source,
                metric = name,
                value = value,
                unit = name.unit,
                window = window,
                date = LocalDate.of(2026, 12, 10),
                hour = if (window == Window.HOUR) 9 else null,
                createdAt = Instant.parse("2026-12-10T10:00:04Z"),
            )
            val json = MetricJson.encode(metric)
            assertSchemaValid(json)
            assertEquals(metric, MetricJson.decode(json))
        }
    }

    @Test
    fun `counts are written as whole numbers and day rows carry no hour`() {
        val metric = Metric(
            userId = "u1", deviceId = "d1", deviceType = DeviceType.PHONE, source = Source.ACTIVITY,
            metric = MetricName.STEPS, value = 5210.0, unit = "count", window = Window.DAY,
            date = LocalDate.of(2026, 12, 9), createdAt = Instant.parse("2026-12-10T01:05:11Z"),
        )
        val json = MetricJson.encode(metric)
        assertTrue(json, json.contains("\"value\":5210,"))
        assertFalse(json, json.contains("hour"))
    }

    @Test
    fun `timestamps with offsets are parsed to the same instant`() {
        assertEquals(
            Instant.parse("2026-12-10T08:00:04Z"),
            MetricJson.parseTimestamp("2026-12-10T10:00:04+02:00"),
        )
    }

    @Test(expected = IllegalArgumentException::class)
    fun `unknown fields are rejected`() {
        MetricJson.decode(
            """{"user_id":"u","device_id":"d","device_type":"phone","source":"activity","metric":"steps",
               "value":1,"unit":"count","window":"day","date":"2026-12-10",
               "created_at":"2026-12-10T10:00:04Z","text":"x"}""",
        )
    }

    @Test
    fun `identity key distinguishes hours`() {
        val base = Metric(
            userId = "u1", deviceId = "d1", deviceType = DeviceType.PHONE, source = Source.KEYBOARD,
            metric = MetricName.KEYSTROKES_COUNT, value = 10.0, unit = "count", window = Window.HOUR,
            date = LocalDate.of(2026, 12, 9), hour = 9, createdAt = Instant.EPOCH,
        )
        assertFalse(base.identityKey() == base.copy(hour = 10).identityKey())
        assertEquals(base.identityKey(), base.copy(value = 99.0, createdAt = Instant.now()).identityKey())
    }
}

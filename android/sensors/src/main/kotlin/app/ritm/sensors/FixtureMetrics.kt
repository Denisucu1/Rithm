package app.ritm.sensors

import app.ritm.core.contract.DeviceType
import app.ritm.core.contract.Metric
import app.ritm.core.contract.MetricName
import app.ritm.core.contract.Source
import app.ritm.core.contract.Window
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import java.time.LocalDate
import java.time.OffsetDateTime

/** Parses contract-format metric JSON (docs/examples/metrics_sample.json) into [Metric]s. */
object FixtureMetrics {
    fun parse(json: String): List<Metric> =
        Json.parseToJsonElement(json).jsonArray.map { parseOne(it.jsonObject) }

    private fun parseOne(o: JsonObject): Metric {
        fun str(key: String) = o.getValue(key).jsonPrimitive.content
        return Metric(
            userId = str("user_id"),
            deviceId = str("device_id"),
            deviceType = DeviceType.entries.first { it.wire == str("device_type") },
            source = Source.entries.first { it.wire == str("source") },
            metric = MetricName.entries.first { it.wire == str("metric") },
            value = o.getValue("value").jsonPrimitive.double,
            unit = str("unit"),
            window = Window.entries.first { it.wire == str("window") },
            date = LocalDate.parse(str("date")),
            hour = o["hour"]?.jsonPrimitive?.int,
            createdAt = OffsetDateTime.parse(str("created_at")).toInstant(),
        )
    }
}

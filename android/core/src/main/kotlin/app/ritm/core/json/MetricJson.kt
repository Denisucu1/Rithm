package app.ritm.core.json

import app.ritm.core.contract.DeviceType
import app.ritm.core.contract.Metric
import app.ritm.core.contract.MetricName
import app.ritm.core.contract.Source
import app.ritm.core.contract.Window
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.put
import java.time.Instant
import java.time.LocalDate
import java.time.OffsetDateTime
import java.time.temporal.ChronoUnit

/**
 * JSON mapping of [Metric] to the wire format of docs/schema/metric.json (snake_case keys, enum
 * `wire` values, `date` as YYYY-MM-DD, `created_at` as an ISO 8601 UTC instant).
 *
 * The contract types in `app.ritm.core.contract` stay free of serialization annotations, so the
 * mapping is written out by hand here.
 */
object MetricJson {

    val json: Json = Json {
        ignoreUnknownKeys = false
        explicitNulls = false
    }

    fun toJsonObject(metric: Metric): JsonObject = buildJsonObject {
        put("user_id", metric.userId)
        put("device_id", metric.deviceId)
        put("device_type", metric.deviceType.wire)
        put("source", metric.source.wire)
        put("metric", metric.metric.wire)
        put("value", valueElement(metric))
        put("unit", metric.unit)
        put("window", metric.window.wire)
        put("date", metric.date.toString())
        metric.hour?.let { put("hour", it) }
        put("created_at", metric.createdAt.truncatedTo(ChronoUnit.SECONDS).toString())
    }

    fun encode(metric: Metric): String = json.encodeToString(JsonObject.serializer(), toJsonObject(metric))

    fun encodeList(metrics: List<Metric>): String =
        json.encodeToString(JsonArray.serializer(), JsonArray(metrics.map(::toJsonObject)))

    /** Parses one metric object. Throws [IllegalArgumentException] if it breaks the contract. */
    fun fromJsonObject(obj: JsonObject): Metric {
        val allowed = setOf(
            "user_id", "device_id", "device_type", "source", "metric", "value", "unit", "window",
            "date", "hour", "created_at",
        )
        val unknown = obj.keys - allowed
        require(unknown.isEmpty()) { "unknown metric fields: $unknown" }
        fun str(key: String): String =
            requireNotNull(obj[key]) { "missing field $key" }.jsonPrimitive.also {
                require(it.isString) { "$key must be a string" }
            }.content

        return Metric(
            userId = str("user_id"),
            deviceId = str("device_id"),
            deviceType = wireEnum(DeviceType.entries, str("device_type")) { it.wire },
            source = wireEnum(Source.entries, str("source")) { it.wire },
            metric = wireEnum(MetricName.entries, str("metric")) { it.wire },
            value = requireNotNull(obj["value"]) { "missing field value" }.jsonPrimitive.double,
            unit = str("unit"),
            window = wireEnum(Window.entries, str("window")) { it.wire },
            date = LocalDate.parse(str("date")),
            hour = obj["hour"]?.jsonPrimitive?.int,
            createdAt = parseTimestamp(str("created_at")),
        )
    }

    fun decode(text: String): Metric = fromJsonObject(json.parseToJsonElement(text).jsonObject)

    fun decodeList(text: String): List<Metric> =
        json.parseToJsonElement(text).jsonArray.map { fromJsonObject(it.jsonObject) }

    /** Accepts RFC 3339 timestamps with `Z` or a numeric offset. */
    fun parseTimestamp(text: String): Instant = OffsetDateTime.parse(text).toInstant()

    private fun valueElement(metric: Metric): JsonElement {
        val v = metric.value
        // Counts are whole numbers in the schema; write them without a fractional part.
        return if (metric.unit == "count" && v == Math.rint(v) && kotlin.math.abs(v) < 1e15) {
            JsonPrimitive(v.toLong())
        } else {
            JsonPrimitive(v)
        }
    }

    private inline fun <T> wireEnum(values: List<T>, wire: String, key: (T) -> String): T =
        values.firstOrNull { key(it) == wire } ?: throw IllegalArgumentException("unknown value '$wire'")
}

/** Upsert identity of a metric row (docs/contract.md section 2). */
fun Metric.identityKey(): String =
    listOf(userId, deviceId, metric.wire, window.wire, date.toString(), hour?.toString() ?: "-")
        .joinToString("|")

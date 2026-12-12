package app.ritm.sensors

import app.ritm.core.contract.Metric
import com.fasterxml.jackson.databind.ObjectMapper
import com.fasterxml.jackson.databind.node.ObjectNode
import com.networknt.schema.JsonSchema
import com.networknt.schema.JsonSchemaFactory
import com.networknt.schema.SpecVersion
import java.io.File
import java.time.format.DateTimeFormatter
import org.junit.Assert.assertTrue

/** Test helpers that read the frozen contract files (read-only) from the monorepo. */
object ContractTestSupport {
    /** Monorepo root, found from the module directory unit tests run in. */
    val repoRoot: File by lazy {
        generateSequence(File("").absoluteFile) { it.parentFile }
            .first { File(it, "docs/schema/metric.json").isFile }
    }

    val fixtureJson: String by lazy { File(repoRoot, "docs/examples/metrics_sample.json").readText() }

    private val mapper = ObjectMapper()

    private val schema: JsonSchema by lazy {
        JsonSchemaFactory.getInstance(SpecVersion.VersionFlag.V202012)
            .getSchema(File(repoRoot, "docs/schema/metric.json").readText())
    }

    /** Serialises a metric to the contract's snake_case JSON (docs/contract.md section 6). */
    fun toJson(m: Metric): ObjectNode = mapper.createObjectNode().apply {
        put("user_id", m.userId)
        put("device_id", m.deviceId)
        put("device_type", m.deviceType.wire)
        put("source", m.source.wire)
        put("metric", m.metric.wire)
        if (m.unit == "count") put("value", m.value.toLong()) else put("value", m.value)
        put("unit", m.unit)
        put("window", m.window.wire)
        put("date", m.date.toString())
        m.hour?.let { put("hour", it) }
        put("created_at", DateTimeFormatter.ISO_INSTANT.format(m.createdAt))
    }

    /** Fails if any metric is not valid against docs/schema/metric.json. */
    fun assertSchemaValid(metrics: List<Metric>) {
        metrics.forEach { assertSchemaValidJson(toJson(it)) }
    }

    fun assertSchemaValidJson(node: ObjectNode) {
        val errors = schema.validate(node)
        assertTrue("${node.get("metric")} ${node.get("device_type")}: $errors", errors.isEmpty())
    }
}

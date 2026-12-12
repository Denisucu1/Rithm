package app.ritm.app.sync

import app.ritm.app.api.RitmApi
import app.ritm.app.api.UploadRequest
import app.ritm.app.data.MetricQueueStore
import app.ritm.app.data.UploadState
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import java.io.IOException

sealed interface UploadOutcome {
    /** Everything pending was accepted (or nothing was pending). */
    data class Done(val sent: Int, val rejected: Int) : UploadOutcome
    /** Network error or 5xx: try again later; [sent] were accepted before the failure. */
    data class RetryLater(val sent: Int, val reason: String) : UploadOutcome
}

/**
 * Sends PENDING queue rows in batches of at most [batchSize] (contract limit: 1000). The backend
 * upserts on the metric identity, so resending after a partial failure is safe.
 */
class Uploader(
    private val store: MetricQueueStore,
    private val api: RitmApi,
    private val apiKey: String,
    private val batchSize: Int = MAX_BATCH,
) {
    suspend fun uploadAll(): UploadOutcome {
        require(batchSize in 1..MAX_BATCH)
        var sent = 0
        var rejected = 0
        while (true) {
            val batch = store.pending(batchSize)
            if (batch.isEmpty()) return UploadOutcome.Done(sent, rejected)
            val body = UploadRequest(batch.map { Json.parseToJsonElement(it.json).jsonObject })
            val response = try {
                api.uploadMetrics(apiKey, body)
            } catch (e: IOException) {
                return UploadOutcome.RetryLater(sent, "network error")
            }
            when {
                response.isSuccessful -> {
                    store.setState(batch, UploadState.SENT)
                    sent += batch.size
                }
                response.code() >= 500 || response.code() == 429 ->
                    return UploadOutcome.RetryLater(sent, "server error ${response.code()}")
                else -> {
                    // 401/403/404/413/422: resending the same batch cannot succeed.
                    store.setState(batch, UploadState.REJECTED)
                    rejected += batch.size
                }
            }
        }
    }

    companion object {
        const val MAX_BATCH = 1000
    }
}

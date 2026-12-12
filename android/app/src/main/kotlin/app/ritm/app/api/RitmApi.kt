package app.ritm.app.api

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import java.util.concurrent.TimeUnit

/** Body of POST /metrics (docs/contract.md 4.4): 1 to 1000 schema-valid metric objects. */
@Serializable
data class UploadRequest(val metrics: List<JsonObject>)

@Serializable
data class UploadResponse(val accepted: Int)

/** One stored alert (docs/contract.md 4.7). Only the fields the phone needs are declared. */
@Serializable
data class AlertDto(
    @SerialName("alert_id") val alertId: String,
    @SerialName("as_of_date") val asOfDate: String,
    val signals: Map<String, Double> = emptyMap(),
)

@Serializable
data class AlertsResponse(val alerts: List<AlertDto> = emptyList())

interface RitmApi {
    @POST("metrics")
    suspend fun uploadMetrics(
        @Header("X-API-Key") apiKey: String,
        @Body body: UploadRequest,
    ): Response<UploadResponse>

    /** Stored alerts, newest first (docs/contract.md 4.7). */
    @GET("users/{userId}/alerts")
    suspend fun alerts(
        @Header("X-API-Key") apiKey: String,
        @Path("userId") userId: String,
    ): Response<AlertsResponse>
}

object RitmApiFactory {
    private val json = Json { ignoreUnknownKeys = true }

    private val client: OkHttpClient by lazy {
        // No HTTP body logging: requests carry the API key and the user's metrics.
        OkHttpClient.Builder()
            .connectTimeout(15, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .build()
    }

    /** [baseUrl] comes from settings, e.g. http://10.0.2.2:8000 (a trailing slash is added). */
    fun create(baseUrl: String, httpClient: OkHttpClient = client): RitmApi =
        Retrofit.Builder()
            .baseUrl(baseUrl.trim().trimEnd('/') + "/")
            .client(httpClient)
            .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(RitmApi::class.java)
}

package io.github.tgoeury.escarcelle.data.remote

import io.github.tgoeury.escarcelle.data.model.WireJson
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.JsonObject
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.OkHttpClient
import okhttp3.RequestBody
import okhttp3.ResponseBody
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.PUT
import retrofit2.http.Part
import retrofit2.http.Path
import retrofit2.http.Query
import retrofit2.http.Streaming
import java.util.concurrent.TimeUnit

/** Version du contrat d'API que cette app sait parler (ADR-025). */
const val SUPPORTED_API_VERSION = 1

@Serializable
data class Health(
    val status: String,
    val app: String,
    val version: String,
    @SerialName("api_version") val apiVersion: Int,
    val revision: Long,
    @SerialName("public_url") val publicUrl: String? = null,
)

/** Dernière version de l'appli copiée sur le serveur (ADR-047). */
@Serializable
data class AppUpdateInfo(
    @SerialName("version_code") val versionCode: Long,
    @SerialName("version_name") val versionName: String,
    val sha256: String,
    val size: Long,
    val notes: String = "",
    @SerialName("published_at") val publishedAt: String? = null,
)

@Serializable
data class ClaimRequest(
    val code: String,
    @SerialName("device_name") val deviceName: String,
    val platform: String = "android",
)

@Serializable
data class ClaimResponse(
    val token: String,
    @SerialName("device_id") val deviceId: String,
    @SerialName("api_version") val apiVersion: Int,
    @SerialName("public_url") val publicUrl: String,
)

@Serializable
data class Change(
    val entity: String,
    val id: String,
    val op: String,
    @SerialName("updated_at") val updatedAt: String,
    val data: JsonObject? = null,
)

@Serializable
data class SyncRequest(
    @SerialName("person_id") val personId: String? = null,
    @SerialName("since_revision") val sinceRevision: Long,
    val changes: List<Change> = emptyList(),
    val limit: Int = 2000,
)

@Serializable
data class RemoteItem(
    val entity: String? = null,
    val id: String,
    val data: JsonObject,
    val meta: JsonObject,
)

@Serializable
data class ChangeResult(
    val entity: String,
    val id: String,
    val status: String,
    val error: String? = null,
    val current: RemoteItem? = null,
)

@Serializable
data class SyncResponse(
    val revision: Long,
    @SerialName("has_more") val hasMore: Boolean,
    @SerialName("server_time") val serverTime: String,
    val results: List<ChangeResult>,
    val changes: List<RemoteItem>,
)

@Serializable
data class StatementLineDto(
    val id: String,
    val date: String,
    val label: String,
    val amount: Long,
    val status: String,
    @SerialName("operation_id") val operationId: String? = null,
    val candidates: List<String> = emptyList(),
    @SerialName("suggested_line_id") val suggestedLineId: String? = null,
    /** Doublons proposés (ADR-052), dans l'ordre de [candidates] ; absent d'un serveur < 0.12. */
    @SerialName("candidate_details") val candidateDetails: List<CandidateDto> = emptyList(),
    /** Factures et abonnements que la ligne pourrait régler, la plus probable d'abord. */
    @SerialName("bill_candidates") val billCandidates: List<String> = emptyList(),
    @SerialName("bill_details") val billDetails: List<BillCandidateDto> = emptyList(),
)

/** Facture ou abonnement due et non payée sur la période de la ligne du relevé. */
@Serializable
data class BillCandidateDto(
    val id: String,
    val name: String,
    val amount: Long = 0,
    val estimated: Boolean = false,
    val due: String? = null,
    @SerialName("budget_line_id") val budgetLineId: String? = null,
)

/** Opération déjà saisie qui pourrait être la ligne du relevé. */
@Serializable
data class CandidateDto(
    val id: String,
    val date: String? = null,
    val origin: String? = null,
    val amount: Long = 0,
    @SerialName("budget_line_id") val budgetLineId: String? = null,
)

@Serializable
data class ImportDto(
    val id: String,
    @SerialName("account_id") val accountId: String? = null,
    val filename: String,
    val format: String,
    @SerialName("period_start") val periodStart: String? = null,
    @SerialName("period_end") val periodEnd: String? = null,
    @SerialName("line_count") val lineCount: Int = 0,
    @SerialName("duplicate_count") val duplicateCount: Int = 0,
    @SerialName("created_at") val createdAt: String,
    val counts: Map<String, Int> = emptyMap(),
    @SerialName("to_review") val toReview: Int = 0,
    val lines: List<StatementLineDto> = emptyList(),
    val duplicate: Boolean = false,
    /** Réponse de « Enregistrer la sélection » : lignes enregistrées et refusées (motif). */
    val saved: Int = 0,
    val refused: List<RefusedLineDto> = emptyList(),
)

@Serializable
data class RefusedLineDto(
    @SerialName("line_id") val lineId: String? = null,
    val message: String,
)

@Serializable
data class Resolution(
    val action: String,
    @SerialName("operation_id") val operationId: String? = null,
    @SerialName("budget_line_id") val budgetLineId: String? = null,
    val shared: Boolean? = null,
)

/** Décision prise sur une ligne cochée à la revue, envoyée en lot avec les autres. */
@Serializable
data class LineResolution(
    @SerialName("line_id") val lineId: String,
    val action: String,
    @SerialName("operation_id") val operationId: String? = null,
    @SerialName("budget_line_id") val budgetLineId: String? = null,
    val shared: Boolean? = null,
    /** Action « bill » : la facture ou l'abonnement que la ligne règle. */
    @SerialName("recurring_id") val recurringId: String? = null,
)

@Serializable
data class BatchResolution(val lines: List<LineResolution>)

interface EscarcelleApi {
    @GET("health")
    suspend fun health(): Health

    @POST("api/v1/pairing/claim")
    suspend fun claim(@Body body: ClaimRequest): ClaimResponse

    @POST("api/v1/sync")
    suspend fun sync(@Body body: SyncRequest): SyncResponse

    @PUT("api/v1/attachments/{id}/file")
    suspend fun uploadFile(@Path("id") id: String, @Body body: RequestBody): JsonObject

    @GET("api/v1/attachments/{id}/file")
    suspend fun downloadFile(@Path("id") id: String): ResponseBody

    @Multipart
    @POST("api/v1/imports")
    suspend fun uploadStatement(
        @Part file: MultipartBody.Part,
        @Query("account_id") accountId: String?,
    ): ImportDto

    @GET("api/v1/imports")
    suspend fun listImports(): List<ImportDto>

    @GET("api/v1/imports/{id}")
    suspend fun getImport(@Path("id") id: String): ImportDto

    @POST("api/v1/imports/{id}/lines/{line}/resolve")
    suspend fun resolve(@Path("id") id: String, @Path("line") line: String, @Body body: Resolution): StatementLineDto

    @POST("api/v1/imports/{id}/rescan")
    suspend fun rescan(@Path("id") id: String): ImportDto

    @POST("api/v1/imports/{id}/resolve")
    suspend fun resolveMany(@Path("id") id: String, @Body body: BatchResolution): ImportDto

    // Mise à jour de l'appli (ADR-047) : adresses stables, quelle que soit la version d'API.
    @GET("api/v1/app/android")
    suspend fun appUpdate(): AppUpdateInfo

    @Streaming
    @GET("api/v1/app/android/apk")
    suspend fun downloadApk(): ResponseBody
}

object ApiFactory {
    /** Client court : sur le réseau local, un serveur qui ne répond pas en 3 s est absent. */
    fun create(baseUrl: String, appVersion: String? = null, token: () -> String?): EscarcelleApi {
        val client = OkHttpClient.Builder()
            .connectTimeout(3, TimeUnit.SECONDS)
            .readTimeout(30, TimeUnit.SECONDS)
            .writeTimeout(60, TimeUnit.SECONDS)
            .addInterceptor { chain ->
                val builder = chain.request().newBuilder()
                token()?.let { builder.header("Authorization", "Bearer $it") }
                // Version de l'appli, affichée sur le dashboard (page Téléphones, ADR-047).
                appVersion?.let { builder.header(APP_HEADER, it) }
                chain.proceed(builder.build())
            }
            .build()
        return Retrofit.Builder()
            .baseUrl(normalize(baseUrl))
            .client(client)
            .addConverterFactory(WireJson.asConverterFactory("application/json".toMediaType()))
            .build()
            .create(EscarcelleApi::class.java)
    }

    /** En-tête « android/<versionCode>/<versionName> » envoyé à chaque requête. */
    const val APP_HEADER = "X-Escarcelle-App"

    /** Port du serveur Escarcelle quand l'adresse saisie n'en donne pas. */
    const val DEFAULT_PORT = 8100

    /**
     * « 192.168.1.19:8100 » → « http://192.168.1.19:8100/ » ; « 192.168.1.19 » → « http://192.168.1.19:8100/ ».
     * Une adresse avec son schéma (« https://escarcelle.maison ») est gardée telle quelle :
     * derrière un reverse proxy, le port par défaut du schéma est le bon.
     */
    fun normalize(url: String): String {
        var u = url.trim()
        if (!u.startsWith("http://") && !u.startsWith("https://")) {
            val host = u.substringBefore('/')
            if (':' !in host) u = host + ":" + DEFAULT_PORT + u.removePrefix(host)
            u = "http://$u"
        }
        return if (u.endsWith("/")) u else "$u/"
    }
}

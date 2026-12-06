package com.quantumslate.dashboard.data.remote.flight

import com.google.gson.annotations.SerializedName
import com.quantumslate.dashboard.data.local.FlightEntity
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.di.FlightHttpClient
import okhttp3.OkHttpClient
import retrofit2.Response
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.GET
import retrofit2.http.HeaderMap
import retrofit2.http.Path
import retrofit2.http.Query
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.TimeZone
import javax.inject.Inject
import javax.inject.Singleton
import kotlin.math.abs

/**
 * [FlightDataSource] backed by AeroDataBox, reached through either marketplace that sells it.
 *
 * Free (Basic) plan: 400 API units a month; flight status by number is a Tier 2 endpoint
 * costing 2 units, so about **200 lookups** — twice aviationstack's 100 — over HTTPS, with
 * terminals, gates and revised times. Personal, non-commercial use only. Paths, headers and
 * field names follow AeroDataBox's own OpenAPI specs (doc.aerodatabox.com, 2026-09-14).
 */
@Singleton
class AeroDataBoxDataSource @Inject constructor(
    @FlightHttpClient private val okHttpClient: OkHttpClient,
    private val preferences: PreferencesManager
) : FlightDataSource {

    enum class Marketplace(val label: String, val baseUrl: String, val host: String) {
        API_MARKET("API.Market", "https://prod.api.market/api/v1/aedbx/aerodatabox/", "prod.api.market"),
        RAPIDAPI("RapidAPI", "https://aerodatabox.p.rapidapi.com/", "aerodatabox.p.rapidapi.com")
    }

    override val id: String = ID
    override val displayName: String = "AeroDataBox"
    override val freeTierMonthlyRequests: Int = 200

    interface Api {
        @GET("flights/number/{number}")
        suspend fun flightsByNumber(
            @Path("number") number: String,
            @HeaderMap headers: Map<String, String>,
            @Query("withAircraftImage") image: Boolean = false,
            @Query("withLocation") location: Boolean = false
        ): Response<List<AdbFlight>>
    }

    private val apis = mutableMapOf<Marketplace, Api>()

    private fun api(marketplace: Marketplace): Api = synchronized(apis) {
        apis.getOrPut(marketplace) {
            Retrofit.Builder()
                .baseUrl(marketplace.baseUrl)
                .client(okHttpClient)
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(Api::class.java)
        }
    }

    override suspend fun fetchFlight(flightNumber: String, apiKey: String): Result<FlightEntity> {
        val marketplace = preferences.getAeroDataBoxMarketplace()
        val headers = when (marketplace) {
            Marketplace.API_MARKET -> mapOf("x-api-market-key" to apiKey)
            Marketplace.RAPIDAPI -> mapOf("X-RapidAPI-Key" to apiKey, "X-RapidAPI-Host" to marketplace.host)
        }
        return try {
            val response = api(marketplace).flightsByNumber(flightNumber.replace(" ", ""), headers)
            when {
                response.code() == 204 -> Result.failure(FlightNotFound(flightNumber))
                response.code() == 401 || response.code() == 403 ->
                    Result.failure(FlightAuthFailed("${marketplace.label} rejected the AeroDataBox key (HTTP ${response.code()})."))
                response.code() == 429 -> Result.failure(
                    // Both a per-second limit and the monthly quota answer 429; the monthly one is
                    // the one worth backing off from for hours, and the budget guards the rest.
                    FlightQuotaExhausted("AeroDataBox limit reached (HTTP 429).")
                )
                !response.isSuccessful -> {
                    // Gateways explain themselves in the body — API.Market answers a missing key with
                    // 400 and "No x-api-market-key … defined in headers" — so pass that on.
                    val detail = runCatching { response.errorBody()?.string() }.getOrNull()
                        ?.let { Regex(""""message"\s*:\s*"([^"]+)"""").find(it)?.groupValues?.get(1) ?: it }
                        ?.take(140)
                    val message = "AeroDataBox HTTP ${response.code()}" + (detail?.let { ": $it" } ?: "")
                    Result.failure(if ("key" in (detail ?: "").lowercase()) FlightAuthFailed(message) else Exception(message))
                }
                else -> AeroDataBoxMapper.pick(response.body().orEmpty(), System.currentTimeMillis())
                    ?.let { Result.success(AeroDataBoxMapper.toEntity(it, flightNumber, System.currentTimeMillis())) }
                    ?: Result.failure(FlightNotFound(flightNumber))
            }
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    companion object {
        const val ID = "aerodatabox"
        val HOSTS = Marketplace.entries.map { it.host }.toSet()
    }
}

// ---------------------------------------------------------------- Response shape (FlightContract)

data class AdbFlight(
    @SerializedName("number") val number: String? = null,
    @SerializedName("status") val status: String? = null,
    @SerializedName("codeshareStatus") val codeshareStatus: String? = null,
    @SerializedName("isCargo") val isCargo: Boolean? = null,
    @SerializedName("departure") val departure: AdbMovement? = null,
    @SerializedName("arrival") val arrival: AdbMovement? = null,
    @SerializedName("airline") val airline: AdbAirline? = null
)

data class AdbMovement(
    @SerializedName("airport") val airport: AdbAirport? = null,
    @SerializedName("scheduledTime") val scheduledTime: AdbTime? = null,
    @SerializedName("revisedTime") val revisedTime: AdbTime? = null,
    @SerializedName("predictedTime") val predictedTime: AdbTime? = null,
    @SerializedName("runwayTime") val runwayTime: AdbTime? = null,
    @SerializedName("terminal") val terminal: String? = null,
    @SerializedName("gate") val gate: String? = null
)

data class AdbAirport(
    @SerializedName("iata") val iata: String? = null,
    @SerializedName("icao") val icao: String? = null,
    @SerializedName("name") val name: String? = null
)

data class AdbTime(
    @SerializedName("utc") val utc: String? = null,
    @SerializedName("local") val local: String? = null
)

data class AdbAirline(@SerializedName("name") val name: String? = null)

object AeroDataBoxMapper {

    /**
     * The endpoint can return several records: the same flight on neighbouring days, and
     * codeshares listing the operating flight under other numbers. Prefer the operating record,
     * then the one departing nearest to now.
     */
    fun pick(flights: List<AdbFlight>, now: Long): AdbFlight? = flights
        .sortedWith(
            compareBy<AdbFlight> { if (it.codeshareStatus == "IsCodeshared") 1 else 0 }
                .thenBy { f -> parseTime(f.departure?.scheduledTime?.utc).let { if (it == 0L) Long.MAX_VALUE else abs(it - now) } }
        )
        .firstOrNull()

    fun toEntity(flight: AdbFlight, requestedNumber: String, now: Long): FlightEntity {
        val dep = flight.departure
        val arr = flight.arrival
        return FlightEntity(
            flightNumber = requestedNumber.uppercase().replace(" ", ""),
            airline = flight.airline?.name.orEmpty(),
            departureAirport = dep?.airport?.iata ?: dep?.airport?.icao ?: dep?.airport?.name.orEmpty(),
            arrivalAirport = arr?.airport?.iata ?: arr?.airport?.icao ?: arr?.airport?.name.orEmpty(),
            scheduledDeparture = parseTime(dep?.scheduledTime?.utc),
            scheduledArrival = parseTime(arr?.scheduledTime?.utc),
            // Runway time is what actually happened; revised is the airport's latest; predicted is a model's.
            estimatedDeparture = parseTime((dep?.runwayTime ?: dep?.revisedTime ?: dep?.predictedTime)?.utc).takeIf { it > 0 },
            estimatedArrival = parseTime((arr?.runwayTime ?: arr?.revisedTime ?: arr?.predictedTime)?.utc).takeIf { it > 0 },
            status = statusLabel(flight.status),
            gate = dep?.gate,
            terminal = dep?.terminal,
            timestamp = now
        )
    }

    /**
     * Status words in the vocabulary the rest of the app already reads: the polling policy
     * stops on "landed", "cancelled" or "diverted", and the HUD colours in-flight words green.
     */
    fun statusLabel(status: String?): String = when (status) {
        "Expected" -> "Scheduled"
        "EnRoute" -> "En route"
        "CheckIn" -> "Check-in open"
        "Boarding" -> "Boarding"
        "GateClosed" -> "Gate closed"
        "Departed" -> "Departed"
        "Delayed" -> "Delayed"
        "Approaching" -> "Approaching"
        "Arrived" -> "Landed"
        "Canceled" -> "Cancelled"
        "Diverted" -> "Diverted"
        "CanceledUncertain" -> "Possibly cancelled"
        null, "", "Unknown" -> "Unknown"
        else -> status
    }

    /** AeroDataBox writes "2026-09-14 08:15Z" (and ISO forms with a "T" on some gateways). */
    fun parseTime(value: String?): Long {
        if (value.isNullOrBlank()) return 0L
        val normalised = value.trim().replace('T', ' ').replace(Regex("\\.\\d+"), "")
        for (pattern in PATTERNS) {
            try {
                return SimpleDateFormat(pattern, Locale.US).apply { timeZone = TimeZone.getTimeZone("UTC") }.parse(normalised)!!.time
            } catch (_: Exception) {
            }
        }
        return 0L
    }

    private val PATTERNS = listOf("yyyy-MM-dd HH:mmXXX", "yyyy-MM-dd HH:mm:ssXXX", "yyyy-MM-dd HH:mmX", "yyyy-MM-dd HH:mm:ssX")
}

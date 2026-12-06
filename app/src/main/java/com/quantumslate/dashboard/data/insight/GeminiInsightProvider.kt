package com.quantumslate.dashboard.data.insight

import com.google.gson.annotations.SerializedName
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.data.remote.LocalCleartextGuard
import com.quantumslate.dashboard.domain.model.SkySnapshot
import com.quantumslate.dashboard.domain.model.ZodiacSign
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import retrofit2.HttpException
import retrofit2.Retrofit
import retrofit2.converter.gson.GsonConverterFactory
import retrofit2.http.Body
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tier 1: Gemini.
 *
 * Two things distinguish this from the implementation it replaces. It returns
 * [InsightResult.Unavailable] on every failure path instead of returning the error message as
 * if it were an oracle reading — without which no fallback could ever trigger. And its
 * timeouts are ten seconds rather than sixty: with two working tiers underneath, a minute of
 * spinner before the fallback runs is worse than having no fallback at all.
 */
@Singleton
class GeminiInsightProvider @Inject constructor(
    private val preferences: PreferencesManager
) : InsightProvider {

    override val tier = InsightTier.CLOUD

    private val service: GeminiApi by lazy {
        Retrofit.Builder()
            .baseUrl("https://generativelanguage.googleapis.com/")
            .client(
                OkHttpClient.Builder()
                    .addInterceptor(LocalCleartextGuard())
                    .connectTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .readTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    .writeTimeout(TIMEOUT_SECONDS, TimeUnit.SECONDS)
                    // No logging interceptor: request bodies would carry the user's question,
                    // and the key travels as a query parameter.
                    .build()
            )
            .addConverterFactory(GsonConverterFactory.create())
            .build()
            .create(GeminiApi::class.java)
    }

    override suspend fun horoscope(sign: ZodiacSign, sky: SkySnapshot): InsightResult =
        generate(InsightPrompt.horoscope(sign, sky))

    override suspend fun oracle(question: String, sky: SkySnapshot): InsightResult =
        generate(InsightPrompt.oracle(question, sky))

    override suspend fun write(request: WritingRequest): InsightResult = generate(request.prompt)

    private suspend fun generate(prompt: String): InsightResult = withContext(Dispatchers.IO) {
        val apiKey = preferences.getGeminiApiKey()?.takeIf { it.isNotBlank() }
        // Skip immediately rather than spending a timeout discovering there is no key.
            ?: return@withContext InsightResult.Unavailable(
                InsightResult.Reason.NOT_CONFIGURED
            )

        try {
            val response = service.generateContent(
                model = MODEL,
                apiKey = apiKey,
                request = GeminiRequest(
                    contents = listOf(GeminiContent(parts = listOf(GeminiPart(text = prompt))))
                )
            )

            val candidate = response.candidates?.firstOrNull()

            // A safety block returns a candidate with a finish reason and no text.
            if (candidate?.finishReason == "SAFETY") {
                return@withContext InsightResult.Unavailable(InsightResult.Reason.BLOCKED)
            }

            val text = candidate?.content?.parts
                ?.mapNotNull { it.text }
                ?.joinToString(separator = "")
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: return@withContext InsightResult.Unavailable(
                    InsightResult.Reason.EMPTY_RESPONSE
                )

            InsightResult.Success(text, tier)
        } catch (e: SocketTimeoutException) {
            InsightResult.Unavailable(InsightResult.Reason.TIMED_OUT)
        } catch (e: IOException) {
            InsightResult.Unavailable(InsightResult.Reason.NO_NETWORK)
        } catch (e: HttpException) {
            InsightResult.Unavailable(InsightResult.Reason.REJECTED)
        } catch (e: Exception) {
            // Anything unanticipated is still a failure of this tier, never a reading.
            InsightResult.Unavailable(InsightResult.Reason.REJECTED)
        }
    }

    private companion object {
        const val MODEL = "gemini-2.5-flash"
        const val TIMEOUT_SECONDS = 10L
    }
}

private interface GeminiApi {
    @POST("v1beta/models/{model}:generateContent")
    suspend fun generateContent(
        @Path("model") model: String,
        @Query("key") apiKey: String,
        @Body request: GeminiRequest
    ): GeminiResponse
}

internal data class GeminiRequest(
    @SerializedName("contents") val contents: List<GeminiContent>
)

internal data class GeminiContent(
    @SerializedName("parts") val parts: List<GeminiPart>
)

internal data class GeminiPart(
    @SerializedName("text") val text: String? = null
)

internal data class GeminiResponse(
    @SerializedName("candidates") val candidates: List<GeminiCandidate>? = null
)

internal data class GeminiCandidate(
    @SerializedName("content") val content: GeminiContent? = null,
    @SerializedName("finishReason") val finishReason: String? = null
)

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
import java.io.IOException
import java.net.SocketTimeoutException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tier 2: a model on the user's own network.
 *
 * Speaks the OpenAI chat-completions shape, which Ollama, LM Studio and llama.cpp's server all
 * expose, so any of them works by pasting a base URL into Settings. That was chosen over
 * bundling on-device inference for a first implementation: it adds nothing to the APK, needs
 * no multi-gigabyte model download, and sidesteps the GPU and NNAPI compatibility matrix
 * entirely. For a tablet sitting on a desk near a desktop machine it is also the arrangement
 * most users already have.
 *
 * On-device inference remains a second implementation of this same interface rather than a
 * replacement for it (MERGE_PLAN.md Phase N).
 *
 * The timeout is longer than the cloud tier's: a local model on modest hardware is slower to
 * first token than a datacentre, and unlike the cloud it costs nothing to wait for.
 */
@Singleton
class LocalLlmInsightProvider @Inject constructor(
    private val preferences: PreferencesManager
) : InsightProvider {

    override val tier = InsightTier.LOCAL

    private var cachedEndpoint: String? = null
    private var cachedService: LocalLlmApi? = null

    override suspend fun horoscope(sign: ZodiacSign, sky: SkySnapshot): InsightResult =
        generate(InsightPrompt.horoscope(sign, sky))

    override suspend fun oracle(question: String, sky: SkySnapshot): InsightResult =
        generate(InsightPrompt.oracle(question, sky))

    override suspend fun write(request: WritingRequest): InsightResult = generate(request.prompt)

    private suspend fun generate(prompt: String): InsightResult = withContext(Dispatchers.IO) {
        val endpoint = preferences.getLocalLlmEndpoint()
            ?.takeIf { it.isNotBlank() }
            ?.let { if (it.endsWith("/")) it else "$it/" }
            ?: return@withContext InsightResult.Unavailable(
                InsightResult.Reason.NOT_CONFIGURED
            )

        val service = serviceFor(endpoint)
            ?: return@withContext InsightResult.Unavailable(
                InsightResult.Reason.NOT_CONFIGURED
            )

        try {
            val response = service.chatCompletions(
                ChatRequest(
                    model = preferences.getLocalLlmModel(),
                    messages = listOf(ChatMessage(role = "user", content = prompt)),
                    stream = false
                )
            )

            val text = response.choices
                ?.firstOrNull()
                ?.message
                ?.content
                ?.trim()
                ?.takeIf { it.isNotEmpty() }
                ?: return@withContext InsightResult.Unavailable(
                    InsightResult.Reason.EMPTY_RESPONSE
                )

            InsightResult.Success(text, tier)
        } catch (e: SocketTimeoutException) {
            InsightResult.Unavailable(InsightResult.Reason.TIMED_OUT)
        } catch (e: IOException) {
            // The usual case is the desktop being asleep, which is a normal state of affairs
            // for this tier rather than an error worth surfacing.
            InsightResult.Unavailable(InsightResult.Reason.NO_NETWORK)
        } catch (e: HttpException) {
            InsightResult.Unavailable(InsightResult.Reason.REJECTED)
        } catch (e: Exception) {
            InsightResult.Unavailable(InsightResult.Reason.REJECTED)
        }
    }

    /** Retrofit instances are rebuilt only when the configured endpoint actually changes. */
    @Synchronized
    private fun serviceFor(endpoint: String): LocalLlmApi? {
        if (endpoint == cachedEndpoint) return cachedService

        val service = runCatching {
            Retrofit.Builder()
                .baseUrl(endpoint)
                .client(
                    OkHttpClient.Builder()
                        .addInterceptor(LocalCleartextGuard())
                        .connectTimeout(CONNECT_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                        .readTimeout(READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
                        .build()
                )
                .addConverterFactory(GsonConverterFactory.create())
                .build()
                .create(LocalLlmApi::class.java)
        }.getOrNull()

        cachedEndpoint = endpoint
        cachedService = service
        return service
    }

    private companion object {
        /** A machine that is asleep should be discovered quickly. */
        const val CONNECT_TIMEOUT_SECONDS = 3L

        /** Generation on consumer hardware is slow but free. */
        const val READ_TIMEOUT_SECONDS = 45L
    }
}

private interface LocalLlmApi {
    @POST("v1/chat/completions")
    suspend fun chatCompletions(@Body request: ChatRequest): ChatResponse
}

internal data class ChatRequest(
    @SerializedName("model") val model: String,
    @SerializedName("messages") val messages: List<ChatMessage>,
    @SerializedName("stream") val stream: Boolean
)

internal data class ChatMessage(
    @SerializedName("role") val role: String,
    @SerializedName("content") val content: String
)

internal data class ChatResponse(
    @SerializedName("choices") val choices: List<ChatChoice>? = null
)

internal data class ChatChoice(
    @SerializedName("message") val message: ChatMessage? = null
)

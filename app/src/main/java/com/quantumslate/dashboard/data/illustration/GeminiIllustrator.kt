package com.quantumslate.dashboard.data.illustration

import android.util.Base64
import com.google.gson.JsonArray
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.data.remote.LocalCleartextGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tier 2: Gemini image generation. **Paid** — Google lists no free tier for image models (about
 * $0.039 per image for gemini-2.5-flash-image, checked 2026-09-14) — so it runs only when the user
 * has switched it on in Settings, and never past the monthly cap they chose.
 */
@Singleton
class GeminiIllustrator @Inject constructor(
    private val preferences: PreferencesManager
) : IllustrationProvider {

    override val tier = IllustrationTier.CLOUD

    private val client = OkHttpClient.Builder()
        .addInterceptor(LocalCleartextGuard())
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(90, TimeUnit.SECONDS)
        .build()

    /** Images made this calendar month; the cap is checked before any paid request. */
    fun usedThisMonth(now: Long = System.currentTimeMillis()): Int {
        val (month, count) = preferences.getGeminiImageUsage()
        return if (month == monthOf(now)) count else 0
    }

    override suspend fun illustrate(request: IllustrationRequest): IllustrationResult = withContext(Dispatchers.IO) {
        if (!preferences.isGeminiImagesEnabled()) return@withContext IllustrationResult.Unavailable("Paid images are off")
        val key = preferences.getGeminiApiKey()?.takeIf { it.isNotBlank() }
            ?: return@withContext IllustrationResult.Unavailable("No Gemini key")
        val now = System.currentTimeMillis()
        if (usedThisMonth(now) >= preferences.getGeminiImageMonthlyCap()) {
            return@withContext IllustrationResult.Unavailable("Monthly image cap reached")
        }

        val body = JsonObject().apply {
            add("contents", JsonArray().apply {
                add(JsonObject().apply {
                    add("parts", JsonArray().apply {
                        add(JsonObject().apply {
                            addProperty("text", "Create an image. ${request.scene}. Style: ${IllustrationChain.STYLE}. Avoid: ${IllustrationChain.AVOID}.")
                        })
                    })
                })
            })
            add("generationConfig", JsonObject().apply {
                add("responseModalities", JsonArray().apply { add("IMAGE") })
            })
        }
        try {
            // The request is counted before it is sent: a billed request that then times out still cost money.
            preferences.saveGeminiImageUsage(monthOf(now), usedThisMonth(now) + 1)
            val request2 = Request.Builder()
                .url("https://generativelanguage.googleapis.com/v1beta/models/$MODEL:generateContent")
                .header("x-goog-api-key", key)
                .post(body.toString().toRequestBody("application/json".toMediaType()))
                .build()
            client.newCall(request2).execute().use { r ->
                if (!r.isSuccessful) return@withContext IllustrationResult.Unavailable("Gemini refused (HTTP ${r.code})")
                val data = JsonParser.parseString(r.body!!.string()).asJsonObject
                    .getAsJsonArray("candidates")?.firstOrNull()?.asJsonObject
                    ?.getAsJsonObject("content")?.getAsJsonArray("parts")
                    ?.firstNotNullOfOrNull { it.asJsonObject.getAsJsonObject("inlineData")?.get("data")?.asString }
                    ?: return@withContext IllustrationResult.Unavailable("No image in the reply")
                IllustrationResult.Image(Base64.decode(data, Base64.DEFAULT), tier)
            }
        } catch (e: Exception) {
            IllustrationResult.Unavailable("Unreachable (${e.javaClass.simpleName})")
        }
    }

    private fun monthOf(now: Long) = SimpleDateFormat("yyyyMM", Locale.US).format(Date(now))

    companion object {
        const val MODEL = "gemini-2.5-flash-image"
        val CAP_CHOICES = listOf(10, 30, 60)
    }
}

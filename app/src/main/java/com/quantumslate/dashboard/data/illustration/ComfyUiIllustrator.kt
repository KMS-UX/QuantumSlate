package com.quantumslate.dashboard.data.illustration

import com.google.gson.Gson
import com.google.gson.JsonObject
import com.google.gson.JsonParser
import com.quantumslate.dashboard.data.local.PreferencesManager
import com.quantumslate.dashboard.data.remote.LocalCleartextGuard
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import java.util.UUID
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Tier 1: ComfyUI on the user's own PC, over its HTTP API (`POST /prompt`, `GET /history`,
 * `GET /view`). Free, private, and as good as the model installed there.
 *
 * Uses a standard checkpoint text-to-image graph, so it needs an ordinary Stable Diffusion
 * checkpoint (SD 1.5 or SDXL). The checkpoint named in Settings is used when given; otherwise the
 * server's list is asked and the first plausible one chosen (refiners and 3D models skipped).
 */
@Singleton
class ComfyUiIllustrator @Inject constructor(
    private val preferences: PreferencesManager
) : IllustrationProvider {

    override val tier = IllustrationTier.LOCAL

    private val client = OkHttpClient.Builder()
        .addInterceptor(LocalCleartextGuard())
        .connectTimeout(4, TimeUnit.SECONDS) // a sleeping PC should cost seconds, not minutes
        .readTimeout(30, TimeUnit.SECONDS)
        .build()

    override suspend fun illustrate(request: IllustrationRequest): IllustrationResult = withContext(Dispatchers.IO) {
        // Kept as text: HttpUrl.toString() adds a trailing slash, which would double up below.
        val base = preferences.getComfyUiEndpoint()?.trim()?.trimEnd('/')?.takeIf { it.toHttpUrlOrNull() != null }
            ?: return@withContext IllustrationResult.Unavailable("Not configured")
        try {
            val checkpoint = preferences.getComfyUiCheckpoint()?.takeIf { it.isNotBlank() }
                ?: pickCheckpoint(get("$base/object_info/CheckpointLoaderSimple"))
                ?: return@withContext IllustrationResult.Unavailable("No checkpoint on the server")

            val clientId = UUID.randomUUID().toString()
            val body = JsonObject().apply {
                add("prompt", workflow(checkpoint, request))
                addProperty("client_id", clientId)
            }
            val queued = client.newCall(
                Request.Builder().url("$base/prompt").post(body.toString().toRequestBody(JSON)).build()
            ).execute().use { r ->
                if (!r.isSuccessful) return@withContext IllustrationResult.Unavailable("Server refused the job (HTTP ${r.code})")
                JsonParser.parseString(r.body!!.string()).asJsonObject.get("prompt_id").asString
            }

            // Poll until the image is saved; a first run loads the model and can take a while.
            val deadline = System.currentTimeMillis() + TIMEOUT_MS
            while (System.currentTimeMillis() < deadline) {
                delay(2_000)
                val history = JsonParser.parseString(get("$base/history/$queued")).asJsonObject
                val entry = history.getAsJsonObject(queued) ?: continue
                val image = entry.getAsJsonObject("outputs")?.entrySet()
                    ?.firstNotNullOfOrNull { (_, output) -> output.asJsonObject.getAsJsonArray("images")?.firstOrNull()?.asJsonObject }
                if (image != null) {
                    val url = "$base/view".toHttpUrlOrNull()!!.newBuilder()
                        .addQueryParameter("filename", image.get("filename").asString)
                        .addQueryParameter("subfolder", image.get("subfolder")?.asString.orEmpty())
                        .addQueryParameter("type", image.get("type")?.asString ?: "output")
                        .build()
                    val png = client.newCall(Request.Builder().url(url).build()).execute().use { it.body?.bytes() }
                    return@withContext if (png != null && png.size > 1000) IllustrationResult.Image(png, tier)
                    else IllustrationResult.Unavailable("Empty image")
                }
                val status = entry.getAsJsonObject("status")?.get("status_str")?.asString
                if (status == "error") return@withContext IllustrationResult.Unavailable("The workflow failed on the server")
            }
            IllustrationResult.Unavailable("Timed out")
        } catch (e: Exception) {
            IllustrationResult.Unavailable("Unreachable (${e.message ?: e.javaClass.simpleName})")
        }
    }

    private fun get(url: String): String =
        client.newCall(Request.Builder().url(url).build()).execute().use { r ->
            if (!r.isSuccessful) throw IllegalStateException("HTTP ${r.code} from ${url.substringAfter("//").substringBefore('?')}")
            r.body!!.string()
        }

    companion object {
        private val JSON = "application/json".toMediaType()
        private const val TIMEOUT_MS = 180_000L

        /** A checkpoint from `/object_info/CheckpointLoaderSimple`, preferring SDXL, never a refiner or 3D model. */
        fun pickCheckpoint(objectInfo: String): String? = runCatching {
            val names = JsonParser.parseString(objectInfo).asJsonObject
                .getAsJsonObject("CheckpointLoaderSimple").getAsJsonObject("input").getAsJsonObject("required")
                .getAsJsonArray("ckpt_name")[0].asJsonArray.map { it.asString }
            val usable = names.filterNot { n -> listOf("refiner", "3d", "svd", "video", "inpaint").any { n.lowercase().contains(it) } }
            usable.firstOrNull { it.lowercase().contains("xl") } ?: usable.firstOrNull()
        }.getOrNull()

        /** The ComfyUI API-format graph: checkpoint → prompts → 16:9 latent → sampler → decode → save. */
        fun workflow(checkpoint: String, request: IllustrationRequest): JsonObject {
            val xl = checkpoint.lowercase().contains("xl")
            val (w, h) = if (xl) 1024 to 576 else 768 to 432
            val graph = """
            {
              "4": {"class_type": "CheckpointLoaderSimple", "inputs": {"ckpt_name": ${Gson().toJson(checkpoint)}}},
              "6": {"class_type": "CLIPTextEncode", "inputs": {"clip": ["4", 1], "text": ${Gson().toJson(request.scene + ". " + IllustrationChain.STYLE)}}},
              "7": {"class_type": "CLIPTextEncode", "inputs": {"clip": ["4", 1], "text": ${Gson().toJson(IllustrationChain.AVOID)}}},
              "5": {"class_type": "EmptyLatentImage", "inputs": {"width": $w, "height": $h, "batch_size": 1}},
              "3": {"class_type": "KSampler", "inputs": {"model": ["4", 0], "positive": ["6", 0], "negative": ["7", 0], "latent_image": ["5", 0],
                    "seed": ${request.seed and 0xFFFFFFFFFFFFL}, "steps": 25, "cfg": 7.0, "sampler_name": "euler", "scheduler": "normal", "denoise": 1.0}},
              "8": {"class_type": "VAEDecode", "inputs": {"samples": ["3", 0], "vae": ["4", 2]}},
              "9": {"class_type": "SaveImage", "inputs": {"images": ["8", 0], "filename_prefix": "quantumslate_wire"}}
            }
            """
            return JsonParser.parseString(graph).asJsonObject
        }
    }
}

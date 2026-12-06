package com.quantumslate.dashboard.data.illustration

import com.quantumslate.dashboard.data.insight.InsightPolicy

/** Where a picture came from, shown under it. */
enum class IllustrationTier(val label: String) {
    LOCAL("Your PC"),
    CLOUD("Gemini"),
    DEVICE("On-device")
}

/** A picture to make. [scene] describes content only; each tier adds its own style wording. */
data class IllustrationRequest(val scene: String, val seed: Long)

sealed interface IllustrationResult {
    class Image(val png: ByteArray, val tier: IllustrationTier) : IllustrationResult
    data class Unavailable(val reason: String) : IllustrationResult
}

interface IllustrationProvider {
    val tier: IllustrationTier
    suspend fun illustrate(request: IllustrationRequest): IllustrationResult
}

/**
 * The illustration tiers, in order: the user's own image server, then Gemini (paid, only when the
 * user has opted in and is under their monthly cap), then a picture drawn on the device, which
 * always succeeds. Honours the same "AI" policy as the writing chain: "No AI" draws on-device only.
 */
class IllustrationChain(
    private val providers: List<IllustrationProvider>,
    private val policySource: () -> InsightPolicy
) {
    data class Outcome(val png: ByteArray, val tier: IllustrationTier, val skipped: List<Pair<IllustrationTier, String>>)

    suspend fun illustrate(request: IllustrationRequest): Outcome {
        val policy = policySource()
        val skipped = mutableListOf<Pair<IllustrationTier, String>>()
        for (provider in providers.sortedBy { it.tier.ordinal }) {
            val allowed = when (provider.tier) {
                IllustrationTier.LOCAL -> policy == InsightPolicy.AUTO || policy == InsightPolicy.LOCAL_ONLY
                IllustrationTier.CLOUD -> policy == InsightPolicy.AUTO || policy == InsightPolicy.CLOUD_ONLY
                IllustrationTier.DEVICE -> true
            }
            if (!allowed) {
                skipped += provider.tier to "Disabled in Settings"
                continue
            }
            when (val result = runCatching { provider.illustrate(request) }.getOrElse { IllustrationResult.Unavailable(it.message ?: "Failed") }) {
                is IllustrationResult.Image -> return Outcome(result.png, result.tier, skipped)
                is IllustrationResult.Unavailable -> skipped += provider.tier to result.reason
            }
        }
        error("Illustration chain exhausted; the on-device tier must always succeed")
    }

    companion object {
        /** Style wording shared by the model tiers, so local and cloud pictures read as one series. */
        const val STYLE = "16-bit pixel art illustration, melancholic cyberpunk science fiction, deep teal and violet palette " +
            "with gold highlights, cinematic wide 16:9 composition, atmospheric lighting"
        const val AVOID = "text, letters, words, captions, watermark, logo, signature, blurry, photograph, realistic photo"
    }
}

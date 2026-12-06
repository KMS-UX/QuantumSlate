package com.quantumslate.dashboard.data.illustration

import com.quantumslate.dashboard.data.insight.InsightPolicy
import com.quantumslate.dashboard.data.insight.InsightTier

/**
 * Where a picture came from, shown under it.
 *
 * [policyEquivalent] is the writing tier this one answers to, and it is the whole reason the
 * "No AI" setting means one thing rather than two. The chain used to gate on policy with its own
 * `when` over these three names, so the rule existed twice in two files - agreeing, but only
 * because nobody had edited one of them. Naming the correspondence here lets both chains call
 * [InsightPolicy.allows], so there is one rule and this enum says how to reach it.
 *
 * The vocabularies genuinely differ - a picture's last resort is a pixel collage, a reading's is
 * a template - which is why these are separate enums rather than one. It is the *policy
 * question* that is shared, not the tiers.
 */
enum class IllustrationTier(val label: String, val policyEquivalent: InsightTier) {
    LOCAL("Your PC", InsightTier.LOCAL),
    CLOUD("Gemini", InsightTier.CLOUD),
    DEVICE("On-device", InsightTier.DETERMINISTIC)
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
 * always succeeds. Honours the same "AI" policy as the writing chain, by asking it the same
 * question: "No AI" draws on-device only.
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
            if (!policy.allows(provider.tier.policyEquivalent)) {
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

package com.quantumslate.dashboard.data.insight

import com.quantumslate.dashboard.domain.model.SkySnapshot
import com.quantumslate.dashboard.domain.model.ZodiacSign

/**
 * Cloud, then local, then the device itself.
 *
 * The chain always terminates: [TemplateInsightProvider] cannot fail, so this never returns
 * [InsightResult.Unavailable] and callers have no failure case to render. Whether the app has
 * a key, a local server, both or neither changes the *quality* of a reading and never its
 * availability — which is the requirement this whole layer exists to satisfy.
 *
 * The user's [InsightPolicy] filters the chain before it runs, so "No AI" is not a preference
 * the code consults and then ignores: a disallowed tier is skipped without being contacted.
 *
 * Dependencies are the [InsightProvider] interface and a policy supplier rather than the three
 * concrete providers, so the fallback order can be exercised in a unit test with fakes —
 * without which the one behaviour this class exists for would only ever be verified by hand.
 */
class ChainedInsightProvider(
    providers: List<InsightProvider>,
    private val policySource: () -> InsightPolicy
) {

    /** Tier order is the enum's own, so a caller cannot accidentally invert the chain. */
    private val ordered: List<InsightProvider> = providers.sortedBy { it.tier.ordinal }

    /**
     * The outcome of a chain walk, including what was tried on the way.
     *
     * [attempted] is kept so the UI can say *why* a reading is offline — "no key configured"
     * and "your local server is asleep" call for different fixes.
     */
    data class Outcome(
        val text: String,
        val tier: InsightTier,
        val attempted: List<Attempt>
    ) {
        data class Attempt(val tier: InsightTier, val reason: InsightResult.Reason)

        /** True when a model tier was skipped or failed and prose came from the device. */
        val usedFallback: Boolean get() = tier == InsightTier.DETERMINISTIC && attempted.isNotEmpty()
    }

    suspend fun horoscope(sign: ZodiacSign, sky: SkySnapshot): Outcome =
        walk { provider -> provider.horoscope(sign, sky) }

    suspend fun oracle(question: String, sky: SkySnapshot): Outcome =
        walk { provider -> provider.oracle(question, sky) }

    suspend fun write(request: WritingRequest): Outcome =
        walk { provider -> provider.write(request) }

    private suspend fun walk(request: suspend (InsightProvider) -> InsightResult): Outcome {
        val policy = policySource()
        val attempted = mutableListOf<Outcome.Attempt>()

        for (provider in ordered) {
            if (!policy.allows(provider.tier)) {
                attempted += Outcome.Attempt(
                    provider.tier,
                    InsightResult.Reason.DISABLED_BY_POLICY
                )
                continue
            }

            // A provider that throws has broken its contract, but the chain's whole purpose is
            // to survive a tier misbehaving — so treat it as a failed tier, not a crash.
            val result = runCatching { request(provider) }.getOrElse {
                InsightResult.Unavailable(InsightResult.Reason.REJECTED)
            }

            when (result) {
                is InsightResult.Success -> return Outcome(
                    text = result.text,
                    tier = result.tier,
                    attempted = attempted
                )

                is InsightResult.Unavailable ->
                    attempted += Outcome.Attempt(provider.tier, result.reason)
            }
        }

        // Unreachable while the deterministic tier is present and always succeeds. If a future
        // ordering ever makes it reachable, failing loudly beats returning prose that no
        // provider actually produced.
        error("Insight chain exhausted; the deterministic tier must always succeed")
    }
}

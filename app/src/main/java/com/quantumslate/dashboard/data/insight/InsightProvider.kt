package com.quantumslate.dashboard.data.insight

import com.quantumslate.dashboard.domain.model.SkySnapshot
import com.quantumslate.dashboard.domain.model.ZodiacSign

/**
 * Where a reading came from.
 *
 * Surfaced in the UI as a badge. A user is entitled to know whether prose was written by a
 * cloud model, a model on their own network, or the device itself.
 */
enum class InsightTier(val badge: String) {
    CLOUD("Cloud"),
    LOCAL("Local"),
    DETERMINISTIC("Offline")
}

/** Which tiers the chain may use, as chosen in Settings. */
enum class InsightPolicy(val label: String) {
    /** Try every tier in order. */
    AUTO("Automatic"),

    /** Cloud, then the deterministic tier. Never contacts a local server. */
    CLOUD_ONLY("Cloud only"),

    /** Local server, then the deterministic tier. Never leaves the network. */
    LOCAL_ONLY("Local only"),

    /** Deterministic only. No model is ever contacted. */
    OFF("No AI");

    fun allows(tier: InsightTier): Boolean = when (this) {
        AUTO -> true
        CLOUD_ONLY -> tier != InsightTier.LOCAL
        LOCAL_ONLY -> tier != InsightTier.CLOUD
        OFF -> tier == InsightTier.DETERMINISTIC
    }
}

/**
 * The outcome of asking a provider for prose.
 *
 * The distinction between [Success] and [Unavailable] is what makes the fallback chain
 * possible at all. CosmicDaily's client caught every exception and returned the error text
 * *as the answer* — `"Cosmic Telemetry notice: …"` was delivered to the UI as a successful
 * oracle reading. A chain built on that could never detect a failure, so a second tier would
 * never have run. Typed results are the precondition for everything else here.
 */
sealed interface InsightResult {

    data class Success(
        val text: String,
        val tier: InsightTier
    ) : InsightResult

    data class Unavailable(val reason: Reason) : InsightResult

    enum class Reason(val message: String) {
        /** No key or endpoint configured — skip instantly rather than burn a timeout. */
        NOT_CONFIGURED("Not configured"),
        NO_NETWORK("No network"),
        TIMED_OUT("Timed out"),
        REJECTED("Rejected by the provider"),
        EMPTY_RESPONSE("Empty response"),
        BLOCKED("Blocked by a content filter"),
        DISABLED_BY_POLICY("Disabled in Settings")
    }
}

/**
 * A source of interpretive prose about the sky.
 *
 * Implementations interpret; none of them compute. Positions, phases, aspects and scores are
 * arithmetic with a known answer and are produced by
 * [com.quantumslate.dashboard.data.astro] before any provider is consulted — so a model can be
 * wrong about the meaning of a trine, but never about whether one is happening.
 *
 * Every implementation must return [InsightResult.Unavailable] rather than throwing, and must
 * never return an error message dressed as content.
 */
interface InsightProvider {

    val tier: InsightTier

    /** A day's reading for one sign, given the sky it is being read against. */
    suspend fun horoscope(sign: ZodiacSign, sky: SkySnapshot): InsightResult

    /** A free-form question about the sky. */
    suspend fun oracle(question: String, sky: SkySnapshot): InsightResult

    /**
     * General prose from facts the app already holds — the Morning Edition, galaxy news.
     * Model tiers send [WritingRequest.prompt]; the deterministic tier returns
     * [WritingRequest.offline], so the chain still always produces something.
     */
    suspend fun write(request: WritingRequest): InsightResult
}

/**
 * A piece of writing to ask the chain for.
 *
 * [prompt] must carry every fact the writing may use; [offline] composes the same piece without
 * a model, from the same facts.
 */
class WritingRequest(val prompt: String, val offline: () -> String)

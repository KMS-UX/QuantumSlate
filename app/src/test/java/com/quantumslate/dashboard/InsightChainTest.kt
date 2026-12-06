package com.quantumslate.dashboard

import com.google.common.truth.Truth.assertThat
import com.quantumslate.dashboard.data.insight.ChainedInsightProvider
import com.quantumslate.dashboard.data.insight.InsightPolicy
import com.quantumslate.dashboard.data.insight.InsightProvider
import com.quantumslate.dashboard.data.insight.InsightResult
import com.quantumslate.dashboard.data.insight.InsightTier
import com.quantumslate.dashboard.data.insight.TemplateInsightProvider
import com.quantumslate.dashboard.data.insight.WritingRequest
import com.quantumslate.dashboard.data.repository.EphemerisRepository
import com.quantumslate.dashboard.domain.model.SkySnapshot
import com.quantumslate.dashboard.domain.model.ZodiacSign
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * The two-step fallback.
 *
 * The single most important property here is that a failing tier is *detected*. CosmicDaily's
 * client returned its own error text as though it were an oracle reading, which meant no
 * caller could tell success from failure and no second tier could ever have run. These tests
 * pin the behaviour that replaces it.
 */
class InsightChainTest {

    private val sky: SkySnapshot = EphemerisRepository().snapshot(
        LocalDateTime.of(2026, 8, 31, 22, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    )

    /** A tier that answers. */
    private class Working(
        override val tier: InsightTier,
        private val text: String
    ) : InsightProvider {
        var calls = 0
            private set

        override suspend fun horoscope(sign: ZodiacSign, sky: SkySnapshot): InsightResult {
            calls++
            return InsightResult.Success(text, tier)
        }

        override suspend fun oracle(question: String, sky: SkySnapshot): InsightResult {
            calls++
            return InsightResult.Success(text, tier)
        }

        override suspend fun write(request: WritingRequest): InsightResult {
            calls++
            return if (tier == InsightTier.DETERMINISTIC) InsightResult.Success(request.offline(), tier)
            else InsightResult.Success(text, tier)
        }
    }

    /** A tier that declines, the way a missing key or a sleeping server would. */
    private class Failing(
        override val tier: InsightTier,
        private val reason: InsightResult.Reason
    ) : InsightProvider {
        var calls = 0
            private set

        override suspend fun horoscope(sign: ZodiacSign, sky: SkySnapshot): InsightResult {
            calls++
            return InsightResult.Unavailable(reason)
        }

        override suspend fun oracle(question: String, sky: SkySnapshot): InsightResult {
            calls++
            return InsightResult.Unavailable(reason)
        }

        override suspend fun write(request: WritingRequest): InsightResult {
            calls++
            return InsightResult.Unavailable(reason)
        }
    }

    /** A tier that breaks its contract by throwing. */
    private class Exploding(override val tier: InsightTier) : InsightProvider {
        override suspend fun horoscope(sign: ZodiacSign, sky: SkySnapshot): InsightResult =
            throw IllegalStateException("provider blew up")

        override suspend fun oracle(question: String, sky: SkySnapshot): InsightResult =
            throw IllegalStateException("provider blew up")

        override suspend fun write(request: WritingRequest): InsightResult =
            throw IllegalStateException("provider blew up")
    }

    private fun chain(
        vararg providers: InsightProvider,
        policy: InsightPolicy = InsightPolicy.AUTO
    ) = ChainedInsightProvider(providers.toList()) { policy }

    // -------------------------------------------------------------------------- Tier order

    @Test
    fun `cloud answers and no other tier is contacted`() = runTest {
        val cloud = Working(InsightTier.CLOUD, "from the cloud")
        val local = Working(InsightTier.LOCAL, "from local")
        val offline = TemplateInsightProvider()

        val outcome = chain(cloud, local, offline).horoscope(ZodiacSign.LEO, sky)

        assertThat(outcome.text).isEqualTo("from the cloud")
        assertThat(outcome.tier).isEqualTo(InsightTier.CLOUD)
        assertThat(outcome.usedFallback).isFalse()
        assertThat(local.calls).isEqualTo(0)
    }

    @Test
    fun `an unconfigured cloud falls through to the local model`() = runTest {
        val cloud = Failing(InsightTier.CLOUD, InsightResult.Reason.NOT_CONFIGURED)
        val local = Working(InsightTier.LOCAL, "from local")

        val outcome = chain(cloud, local, TemplateInsightProvider())
            .horoscope(ZodiacSign.LEO, sky)

        assertThat(outcome.tier).isEqualTo(InsightTier.LOCAL)
        assertThat(outcome.text).isEqualTo("from local")
        assertThat(cloud.calls).isEqualTo(1)
        assertThat(outcome.attempted).hasSize(1)
        assertThat(outcome.attempted.single().reason)
            .isEqualTo(InsightResult.Reason.NOT_CONFIGURED)
    }

    /** The headline case: both model tiers gone, and the feature still works. */
    @Test
    fun `both model tiers failing still produces a real reading`() = runTest {
        val cloud = Failing(InsightTier.CLOUD, InsightResult.Reason.NO_NETWORK)
        val local = Failing(InsightTier.LOCAL, InsightResult.Reason.NO_NETWORK)

        val outcome = chain(cloud, local, TemplateInsightProvider())
            .horoscope(ZodiacSign.SCORPIO, sky)

        assertThat(outcome.tier).isEqualTo(InsightTier.DETERMINISTIC)
        assertThat(outcome.usedFallback).isTrue()
        assertThat(outcome.attempted.map { it.tier })
            .containsExactly(InsightTier.CLOUD, InsightTier.LOCAL).inOrder()

        // Not a placeholder: a real reading, naming the sign's own ruler.
        assertThat(outcome.text).contains("Scorpio")
        assertThat(outcome.text).contains("Pluto")
        assertThat(outcome.text.length).isGreaterThan(150)
    }

    @Test
    fun `a tier that throws is treated as a failed tier rather than crashing the chain`() =
        runTest {
            val outcome = chain(
                Exploding(InsightTier.CLOUD),
                Working(InsightTier.LOCAL, "from local")
            ).oracle("What is Mars doing?", sky)

            assertThat(outcome.tier).isEqualTo(InsightTier.LOCAL)
            assertThat(outcome.attempted.single().reason)
                .isEqualTo(InsightResult.Reason.REJECTED)
        }

    @Test
    fun `providers are walked in tier order regardless of the order supplied`() = runTest {
        val outcome = chain(
            TemplateInsightProvider(),
            Working(InsightTier.LOCAL, "from local"),
            Working(InsightTier.CLOUD, "from the cloud")
        ).horoscope(ZodiacSign.ARIES, sky)

        assertThat(outcome.tier).isEqualTo(InsightTier.CLOUD)
    }

    // ------------------------------------------------------------------------------ Policy

    @Test
    fun `no AI means no model tier is ever contacted`() = runTest {
        val cloud = Working(InsightTier.CLOUD, "from the cloud")
        val local = Working(InsightTier.LOCAL, "from local")

        val outcome = chain(cloud, local, TemplateInsightProvider(), policy = InsightPolicy.OFF)
            .horoscope(ZodiacSign.LEO, sky)

        assertThat(outcome.tier).isEqualTo(InsightTier.DETERMINISTIC)
        // The point of the switch: not merely ignored, but never called.
        assertThat(cloud.calls).isEqualTo(0)
        assertThat(local.calls).isEqualTo(0)
    }

    @Test
    fun `local only never contacts the cloud`() = runTest {
        val cloud = Working(InsightTier.CLOUD, "from the cloud")
        val local = Working(InsightTier.LOCAL, "from local")

        val outcome = chain(
            cloud, local, TemplateInsightProvider(), policy = InsightPolicy.LOCAL_ONLY
        ).horoscope(ZodiacSign.LEO, sky)

        assertThat(outcome.tier).isEqualTo(InsightTier.LOCAL)
        assertThat(cloud.calls).isEqualTo(0)
    }

    @Test
    fun `cloud only never contacts the local network`() = runTest {
        val cloud = Failing(InsightTier.CLOUD, InsightResult.Reason.TIMED_OUT)
        val local = Working(InsightTier.LOCAL, "from local")

        val outcome = chain(
            cloud, local, TemplateInsightProvider(), policy = InsightPolicy.CLOUD_ONLY
        ).horoscope(ZodiacSign.LEO, sky)

        assertThat(outcome.tier).isEqualTo(InsightTier.DETERMINISTIC)
        assertThat(local.calls).isEqualTo(0)
    }

    @Test
    fun `policy is read per request so a settings change takes effect immediately`() = runTest {
        var policy = InsightPolicy.OFF
        val cloud = Working(InsightTier.CLOUD, "from the cloud")
        val chain = ChainedInsightProvider(
            listOf(cloud, TemplateInsightProvider())
        ) { policy }

        assertThat(chain.horoscope(ZodiacSign.LEO, sky).tier)
            .isEqualTo(InsightTier.DETERMINISTIC)

        policy = InsightPolicy.AUTO

        assertThat(chain.horoscope(ZodiacSign.LEO, sky).tier).isEqualTo(InsightTier.CLOUD)
    }

    // ------------------------------------------------------- The tier that must never fail

    @Test
    fun `the deterministic tier answers for every sign`() = runTest {
        val provider = TemplateInsightProvider()
        ZodiacSign.entries.forEach { sign ->
            val result = provider.horoscope(sign, sky)
            assertThat(result).isInstanceOf(InsightResult.Success::class.java)

            val text = (result as InsightResult.Success).text
            assertThat(text).contains(sign.displayName)
            assertThat(text).contains("Love")
            assertThat(text).contains("Advice:")
        }
    }

    /**
     * A reading must describe the sky it was given. If the prose named a position the
     * ephemeris did not compute, the deterministic tier would be doing the very thing it
     * exists to avoid.
     */
    @Test
    fun `deterministic prose only ever names the moon phase actually computed`() = runTest {
        val result = TemplateInsightProvider().horoscope(ZodiacSign.GEMINI, sky)
        val text = (result as InsightResult.Success).text

        assertThat(text).contains(sky.moon.phase.displayName.lowercase())
        assertThat(text).contains(sky.moon.sign.displayName)
        assertThat(text).contains("${sky.moon.illuminationPercent}%")
    }

    @Test
    fun `scores are stable for the same sky and vary across signs`() = runTest {
        val provider = TemplateInsightProvider()

        val first = provider.scoresFor(ZodiacSign.ARIES, sky)
        val again = provider.scoresFor(ZodiacSign.ARIES, sky)
        assertThat(again).isEqualTo(first)

        val distinctScores = ZodiacSign.entries
            .map { provider.scoresFor(it, sky) }
            .distinct()
        // Twelve signs should not all read identically on the same day.
        assertThat(distinctScores.size).isGreaterThan(3)
    }

    @Test
    fun `scores stay inside their bounds across a year of skies`() = runTest {
        val provider = TemplateInsightProvider()
        val repository = EphemerisRepository()
        val start = LocalDateTime.of(2026, 1, 1, 12, 0).toInstant(ZoneOffset.UTC).toEpochMilli()

        for (day in 0..364 step 7) {
            val snapshot = repository.snapshot(start + day * 86_400_000L)
            ZodiacSign.entries.forEach { sign ->
                val scores = provider.scoresFor(sign, snapshot)
                assertThat(scores.love).isAtLeast(12)
                assertThat(scores.love).isAtMost(99)
                assertThat(scores.career).isAtLeast(12)
                assertThat(scores.career).isAtMost(99)
                assertThat(scores.wellness).isAtLeast(12)
                assertThat(scores.wellness).isAtMost(99)
            }
        }
    }

    @Test
    fun `the offline oracle answers about a named body from the real chart`() = runTest {
        val result = TemplateInsightProvider().oracle("What is Saturn doing today?", sky)
        val text = (result as InsightResult.Success).text

        assertThat(text).startsWith("Saturn")
        val saturn = sky.positionOf(com.quantumslate.dashboard.domain.model.Planet.SATURN)!!
        assertThat(text).contains(saturn.sign.displayName)
    }

    @Test
    fun `the offline oracle degrades to a sky summary when no body is named`() = runTest {
        val result = TemplateInsightProvider().oracle("Will I be happy?", sky)
        val text = (result as InsightResult.Success).text

        assertThat(text).contains("The sky right now")
        // It says what it can do rather than pretending to have answered.
        assertThat(text).contains("Ask about a specific body")
    }

    @Test
    fun `writing falls back to the offline composition when every model declines`() = runTest {
        val outcome = chain(
            Failing(InsightTier.CLOUD, InsightResult.Reason.NOT_CONFIGURED),
            Failing(InsightTier.LOCAL, InsightResult.Reason.NO_NETWORK),
            Working(InsightTier.DETERMINISTIC, "unused")
        ).write(WritingRequest(prompt = "ignored") { "composed offline" })
        assertThat(outcome.text).isEqualTo("composed offline")
        assertThat(outcome.tier).isEqualTo(InsightTier.DETERMINISTIC)
    }
}

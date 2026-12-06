package com.quantumslate.dashboard

import com.google.common.truth.Truth.assertThat
import com.quantumslate.dashboard.data.illustration.IllustrationChain
import com.quantumslate.dashboard.data.illustration.IllustrationProvider
import com.quantumslate.dashboard.data.illustration.IllustrationRequest
import com.quantumslate.dashboard.data.illustration.IllustrationResult
import com.quantumslate.dashboard.data.illustration.IllustrationTier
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
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.runTest
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneOffset

/**
 * The offline guarantee: a tablet with no keys and no network still shows a full dashboard.
 *
 * This is the requirement the whole insight and illustration layering exists to satisfy, and
 * the one most likely to regress in silence — nothing crashes when it breaks, a panel simply
 * goes empty, and only a human looking at the device would notice.
 *
 * `InsightChainTest` and `IllustrationTest` already cover how each chain walks its tiers. This
 * file covers the *preconditions* of the guarantee instead — the structural facts that make
 * "the chain always terminates" true, which no component test would catch the loss of:
 *
 *  - the terminal tier is last in chain order, and no policy can filter it out;
 *  - the two chains, which gate on policy through different code, agree about what is allowed;
 *  - the badge the user and `TESTING.md` look for still reads "Offline";
 *  - with every model tier declining, for *every* policy and every entry point, real content
 *    comes back and the reason each tier was skipped is recorded.
 *
 * Phase O. See docs/PROGRESS.md.
 */
class OfflineGuaranteeTest {

    private val sky: SkySnapshot = EphemerisRepository().snapshot(
        LocalDateTime.of(2026, 8, 31, 22, 0).toInstant(ZoneOffset.UTC).toEpochMilli()
    )

    private val writing = WritingRequest(
        prompt = "ignored; no model tier answers in these tests",
        offline = { "Composed on the device from the facts the app already holds." }
    )

    // ------------------------------------------------------------------------------- Fakes

    /** A model tier that declines, as a missing key or an unreachable server would. */
    private class Declines(
        override val tier: InsightTier,
        private val reason: InsightResult.Reason
    ) : InsightProvider {
        override suspend fun horoscope(sign: ZodiacSign, sky: SkySnapshot) =
            InsightResult.Unavailable(reason)

        override suspend fun oracle(question: String, sky: SkySnapshot) =
            InsightResult.Unavailable(reason)

        override suspend fun write(request: WritingRequest) = InsightResult.Unavailable(reason)
    }

    private class PictureFrom(override val tier: IllustrationTier) : IllustrationProvider {
        override suspend fun illustrate(request: IllustrationRequest) =
            IllustrationResult.Image(byteArrayOf(1, 2, 3), tier)
    }

    private class NoPictureFrom(
        override val tier: IllustrationTier,
        private val reason: String
    ) : IllustrationProvider {
        override suspend fun illustrate(request: IllustrationRequest) =
            IllustrationResult.Unavailable(reason)
    }

    /** The chain a tablet with nothing configured effectively has. */
    private fun unconfiguredChain(
        policy: InsightPolicy,
        reason: InsightResult.Reason = InsightResult.Reason.NOT_CONFIGURED
    ) = ChainedInsightProvider(
        listOf(
            Declines(InsightTier.CLOUD, reason),
            Declines(InsightTier.LOCAL, reason),
            TemplateInsightProvider()
        )
    ) { policy }

    // ------------------------------------------------------ Preconditions of the guarantee

    @Test
    fun `no policy can switch off the tier that always answers`() {
        // If a policy is ever added that forbids the terminal tier, the chain reaches its
        // error() and the app crashes where it used to degrade. This is the single assertion
        // that keeps the guarantee true for a policy nobody has written yet.
        assertThat(InsightPolicy.entries).isNotEmpty()
        InsightPolicy.entries.forEach { policy ->
            assertThat(policy.allows(InsightTier.DETERMINISTIC)).isTrue()
        }
    }

    @Test
    fun `the tier that always answers is last in chain order`() {
        // Both chains sort by tier ordinal, so declaration order *is* the fallback order and
        // the terminal tier has to be last. Reordering the enum would silently put a tier
        // that can fail at the end of the chain.
        assertThat(InsightTier.entries.last()).isEqualTo(InsightTier.DETERMINISTIC)
        assertThat(IllustrationTier.entries.last()).isEqualTo(IllustrationTier.DEVICE)
    }

    @Test
    fun `the badges the device test script looks for are unchanged`() {
        // TESTING.md step 16.7 has the tester read these strings off the screen, and a user
        // is entitled to know whether prose came from a cloud model or from their tablet.
        assertThat(InsightTier.DETERMINISTIC.badge).isEqualTo("Offline")
        assertThat(InsightTier.LOCAL.badge).isEqualTo("Local")
        assertThat(InsightTier.CLOUD.badge).isEqualTo("Cloud")
        assertThat(IllustrationTier.DEVICE.label).isEqualTo("On-device")
    }

    @Test
    fun `the two chains agree about what each policy allows`() = runBlocking {
        // The rule used to be written twice, once per chain, and this test compared them. Since
        // 2026-12-06 IllustrationChain calls InsightPolicy.allows through
        // IllustrationTier.policyEquivalent, so there is one rule - and what this now pins is
        // the correspondence itself, end to end through the real chain: that DEVICE answers to
        // DETERMINISTIC and not to CLOUD, and that the chain honours the answer it is given.
        // Repointing any equivalent in that enum still fails here, which is the point.
        // Written out rather than read from policyEquivalent: a test that derives the mapping
        // from the code it is checking asserts nothing about whether the mapping is right.
        val equivalent = mapOf(
            IllustrationTier.LOCAL to InsightTier.LOCAL,
            IllustrationTier.CLOUD to InsightTier.CLOUD,
            IllustrationTier.DEVICE to InsightTier.DETERMINISTIC
        )

        assertThat(InsightPolicy.entries).isNotEmpty()
        assertThat(equivalent.keys).containsExactlyElementsIn(IllustrationTier.entries)
        InsightPolicy.entries.forEach { policy ->
            equivalent.forEach { (pictureTier, writingTier) ->
                // Offer only this tier plus the terminal one, and see whether it was skipped.
                val providers = buildList {
                    add(PictureFrom(pictureTier))
                    if (pictureTier != IllustrationTier.DEVICE) add(PictureFrom(IllustrationTier.DEVICE))
                }
                val outcome = IllustrationChain(providers) { policy }
                    .illustrate(IllustrationRequest(scene = "a quiet harbour", seed = 7L))

                val pictureTierWasAllowed = outcome.skipped.none { it.first == pictureTier }
                assertThat(pictureTierWasAllowed).isEqualTo(policy.allows(writingTier))
            }
        }
    }

    // --------------------------------------------------------------- Nothing configured

    @Test
    fun `with no keys, every entry point still returns real content under every policy`() = runTest {
        assertThat(InsightPolicy.entries).isNotEmpty()
        InsightPolicy.entries.forEach { policy ->
            val chain = unconfiguredChain(policy)

            val outcomes = listOf(
                "horoscope" to chain.horoscope(ZodiacSign.SCORPIO, sky),
                "oracle" to chain.oracle("What is the Moon doing?", sky),
                "write" to chain.write(writing)
            )

            outcomes.forEach { (name, outcome) ->
                assertThat(outcome.tier).isEqualTo(InsightTier.DETERMINISTIC)
                assertThat(outcome.text.isBlank()).isFalse()
                // The UI shows a fallback note; it must know this was one.
                assertThat(outcome.usedFallback).isTrue()
                assertThat(name).isNotEmpty() // keeps the failure message legible
            }
        }
    }

    @Test
    fun `airplane mode falls through exactly as an unconfigured tier does`() = runTest {
        // With a key saved but no network the providers report NO_NETWORK, not NOT_CONFIGURED.
        // The chain must treat it the same way: fall through, record it, still answer.
        val chain = unconfiguredChain(InsightPolicy.AUTO, InsightResult.Reason.NO_NETWORK)
        val outcome = chain.write(writing)

        assertThat(outcome.tier).isEqualTo(InsightTier.DETERMINISTIC)
        assertThat(outcome.text.isBlank()).isFalse()
        assertThat(outcome.attempted.map { it.reason })
            .containsExactly(InsightResult.Reason.NO_NETWORK, InsightResult.Reason.NO_NETWORK)
    }

    @Test
    fun `every skipped tier records why, so Settings can say what to fix`() = runTest {
        // "No key configured" and "your local server is asleep" call for different fixes, and
        // the per-source status line in Settings is built from these reasons.
        val unconfigured = unconfiguredChain(InsightPolicy.AUTO).write(writing)
        assertThat(unconfigured.attempted.map { it.tier })
            .containsExactly(InsightTier.CLOUD, InsightTier.LOCAL).inOrder()
        assertThat(unconfigured.attempted.map { it.reason })
            .containsExactly(
                InsightResult.Reason.NOT_CONFIGURED,
                InsightResult.Reason.NOT_CONFIGURED
            )

        val noAi = unconfiguredChain(InsightPolicy.OFF).write(writing)
        assertThat(noAi.attempted.map { it.reason })
            .containsExactly(
                InsightResult.Reason.DISABLED_BY_POLICY,
                InsightResult.Reason.DISABLED_BY_POLICY
            )
    }

    @Test
    fun `with no PC and no cloud key, a picture is still drawn under every policy`() = runBlocking {
        assertThat(InsightPolicy.entries).isNotEmpty()
        InsightPolicy.entries.forEach { policy ->
            val outcome = IllustrationChain(
                listOf(
                    NoPictureFrom(IllustrationTier.LOCAL, "ComfyUI unreachable"),
                    NoPictureFrom(IllustrationTier.CLOUD, "No key"),
                    PictureFrom(IllustrationTier.DEVICE)
                )
            ) { policy }.illustrate(IllustrationRequest(scene = "a quiet harbour", seed = 7L))

            assertThat(outcome.tier).isEqualTo(IllustrationTier.DEVICE)
            assertThat(outcome.png).isNotEmpty()
        }
    }

    // ------------------------------------------------------------------ The designed failure

    @Test
    fun `a chain without its terminal tier fails loudly rather than inventing content`() {
        // Returning prose no provider produced would be worse than crashing, so both chains
        // call error() here. Pinned because it is a deliberate choice, not an oversight.
        val writingChain = ChainedInsightProvider(
            listOf(Declines(InsightTier.CLOUD, InsightResult.Reason.NOT_CONFIGURED))
        ) { InsightPolicy.AUTO }

        val writingFailure = runCatching { runBlocking { writingChain.write(writing) } }
        assertThat(writingFailure.isFailure).isTrue()
        assertThat(writingFailure.exceptionOrNull()).isInstanceOf(IllegalStateException::class.java)

        val pictureChain = IllustrationChain(
            listOf(NoPictureFrom(IllustrationTier.LOCAL, "unreachable"))
        ) { InsightPolicy.AUTO }

        val pictureFailure = runCatching {
            runBlocking { pictureChain.illustrate(IllustrationRequest("a harbour", 1L)) }
        }
        assertThat(pictureFailure.isFailure).isTrue()
        assertThat(pictureFailure.exceptionOrNull()).isInstanceOf(IllegalStateException::class.java)
    }
}

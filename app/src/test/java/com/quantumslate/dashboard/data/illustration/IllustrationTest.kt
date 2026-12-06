package com.quantumslate.dashboard.data.illustration

import com.quantumslate.dashboard.data.galaxy.GalaxyStory
import com.quantumslate.dashboard.data.insight.InsightPolicy
import com.quantumslate.dashboard.data.remote.LocalCleartextGuard
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class IllustrationTest {

    private class Fake(override val tier: IllustrationTier, private val works: Boolean) : IllustrationProvider {
        var calls = 0
        override suspend fun illustrate(request: IllustrationRequest): IllustrationResult {
            calls++
            return if (works) IllustrationResult.Image(byteArrayOf(tier.ordinal.toByte()), tier)
            else IllustrationResult.Unavailable("down")
        }
    }

    private val request = IllustrationRequest("a scene", 20260914)

    @Test
    fun `the PC is tried first and wins when it works`() = runBlocking {
        val local = Fake(IllustrationTier.LOCAL, true)
        val cloud = Fake(IllustrationTier.CLOUD, true)
        val device = Fake(IllustrationTier.DEVICE, true)
        val outcome = IllustrationChain(listOf(device, cloud, local)) { InsightPolicy.AUTO }.illustrate(request)
        assertEquals(IllustrationTier.LOCAL, outcome.tier)
        assertEquals(0, cloud.calls) // a paid tier is never called when a free one answered
    }

    @Test
    fun `falls through to the device and records why`() = runBlocking {
        val outcome = IllustrationChain(
            listOf(Fake(IllustrationTier.LOCAL, false), Fake(IllustrationTier.CLOUD, false), Fake(IllustrationTier.DEVICE, true))
        ) { InsightPolicy.AUTO }.illustrate(request)
        assertEquals(IllustrationTier.DEVICE, outcome.tier)
        assertEquals(listOf(IllustrationTier.LOCAL to "down", IllustrationTier.CLOUD to "down"), outcome.skipped)
    }

    @Test
    fun `No AI never contacts a model`() = runBlocking {
        val local = Fake(IllustrationTier.LOCAL, true)
        val cloud = Fake(IllustrationTier.CLOUD, true)
        val outcome = IllustrationChain(listOf(local, cloud, Fake(IllustrationTier.DEVICE, true))) { InsightPolicy.OFF }.illustrate(request)
        assertEquals(IllustrationTier.DEVICE, outcome.tier)
        assertEquals(0, local.calls + cloud.calls)
    }

    @Test
    fun `local only skips the cloud and cloud only skips the PC`() = runBlocking {
        val cloud = Fake(IllustrationTier.CLOUD, true)
        val localOnly = IllustrationChain(listOf(Fake(IllustrationTier.LOCAL, false), cloud, Fake(IllustrationTier.DEVICE, true))) { InsightPolicy.LOCAL_ONLY }
        assertEquals(IllustrationTier.DEVICE, localOnly.illustrate(request).tier)
        assertEquals(0, cloud.calls)

        val local = Fake(IllustrationTier.LOCAL, true)
        val cloudOnly = IllustrationChain(listOf(local, Fake(IllustrationTier.CLOUD, true), Fake(IllustrationTier.DEVICE, true))) { InsightPolicy.CLOUD_ONLY }
        assertEquals(IllustrationTier.CLOUD, cloudOnly.illustrate(request).tier)
        assertEquals(0, local.calls)
    }

    @Test
    fun `a provider that throws counts as unavailable`() = runBlocking {
        val thrower = object : IllustrationProvider {
            override val tier = IllustrationTier.LOCAL
            override suspend fun illustrate(request: IllustrationRequest): IllustrationResult = error("boom")
        }
        val outcome = IllustrationChain(listOf(thrower, Fake(IllustrationTier.DEVICE, true))) { InsightPolicy.AUTO }.illustrate(request)
        assertEquals(IllustrationTier.DEVICE, outcome.tier)
        assertEquals("boom", outcome.skipped.single().second)
    }

    @Test
    fun `checkpoint choice prefers SDXL and skips refiners and 3D models`() {
        val info = """{"CheckpointLoaderSimple":{"input":{"required":{"ckpt_name":[[
            "hunyuan_3d_v2.1.safetensors","sd_xl_refiner_1.0.safetensors","v1-5-pruned.safetensors","sd_xl_base_1.0.safetensors"
        ],{}]}}}}"""
        assertEquals("sd_xl_base_1.0.safetensors", ComfyUiIllustrator.pickCheckpoint(info))
        val sd15 = """{"CheckpointLoaderSimple":{"input":{"required":{"ckpt_name":[["v1-5-pruned.safetensors"]]}}}}"""
        assertEquals("v1-5-pruned.safetensors", ComfyUiIllustrator.pickCheckpoint(sd15))
        assertNull(ComfyUiIllustrator.pickCheckpoint("""{"CheckpointLoaderSimple":{"input":{"required":{"ckpt_name":[[]]}}}}"""))
        assertNull(ComfyUiIllustrator.pickCheckpoint("not json"))
    }

    @Test
    fun `the workflow wires every node and sizes the latent for the model`() {
        val xl = ComfyUiIllustrator.workflow("sd_xl_base_1.0.safetensors", IllustrationRequest("A \"quoted\" scene", 7))
        assertEquals(listOf("3", "4", "5", "6", "7", "8", "9"), xl.keySet().sorted())
        val latent = xl.getAsJsonObject("5").getAsJsonObject("inputs")
        assertEquals(1024, latent.get("width").asInt)
        assertEquals(576, latent.get("height").asInt)
        assertTrue(xl.getAsJsonObject("6").getAsJsonObject("inputs").get("text").asString.startsWith("A \"quoted\" scene"))
        assertEquals(7L, xl.getAsJsonObject("3").getAsJsonObject("inputs").get("seed").asLong)
        val sd15 = ComfyUiIllustrator.workflow("v1-5.safetensors", request)
        assertEquals(768, sd15.getAsJsonObject("5").getAsJsonObject("inputs").get("width").asInt)
    }

    @Test
    fun `the scene brief carries the headline`() {
        val scene = WireIllustrationRepository.scene(GalaxyStory("Trade", "Convoy lost in the Veil", "x".repeat(500)))
        assertTrue(scene.contains("Convoy lost in the Veil"))
        assertTrue(scene.length < 340)
    }

    @Test
    fun `plain HTTP is allowed only to your own network`() {
        listOf(
            "localhost", "comfy", "desktop.local", "nas.lan", "pc.home.arpa", "10.0.2.2", "127.0.0.1",
            "172.16.0.5", "172.31.255.1", "192.168.1.20", "169.254.3.4", "::1", "fd12:3456::1", "fe80::1"
        ).forEach { assertTrue(it, LocalCleartextGuard.isLocalHost(it)) }
        listOf(
            "example.com", "api.open-meteo.com", "8.8.8.8", "172.32.0.1", "172.15.0.1", "192.169.1.1",
            "2001:4860::8888", "localhost.evil.com", "evil.local.example.com"
        ).forEach { assertFalse(it, LocalCleartextGuard.isLocalHost(it)) }
    }
}

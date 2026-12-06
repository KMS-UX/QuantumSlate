package com.quantumslate.dashboard

import com.google.common.truth.Truth.assertThat
import com.quantumslate.dashboard.data.remote.flight.FlightAuthFailed
import com.quantumslate.dashboard.data.remote.flight.FlightNotFound
import com.quantumslate.dashboard.data.remote.flight.FlightPollingPolicy
import com.quantumslate.dashboard.data.remote.flight.FlightQuotaExhausted
import org.junit.Test
import java.io.IOException
import java.util.concurrent.TimeUnit

/**
 * A failed lookup caches nothing, and the polling policy reads an uncached flight as never
 * fetched — so before 2026-09-13 a failing flight was retried on every refresh and every
 * background tick. On a 100-request monthly tier that drained the quota for an answer that
 * could not change. Reproduced on the emulator: one request per refresh, indefinitely.
 */
class FlightRetryPolicyTest {

    @Test
    fun `unknown flight numbers back off for hours`() {
        assertThat(FlightPollingPolicy.retryDelayAfter(FlightNotFound("XX1")))
            .isEqualTo(TimeUnit.HOURS.toMillis(6))
    }

    @Test
    fun `a rejected key backs off for hours`() {
        assertThat(FlightPollingPolicy.retryDelayAfter(FlightAuthFailed("bad key")))
            .isEqualTo(TimeUnit.HOURS.toMillis(6))
    }

    @Test
    fun `an exhausted quota backs off longest`() {
        assertThat(FlightPollingPolicy.retryDelayAfter(FlightQuotaExhausted("used up")))
            .isGreaterThan(FlightPollingPolicy.retryDelayAfter(FlightNotFound("XX1")))
    }

    @Test
    fun `transient network failures retry soon`() {
        assertThat(FlightPollingPolicy.retryDelayAfter(IOException("timeout")))
            .isEqualTo(TimeUnit.MINUTES.toMillis(15))
    }

    @Test
    fun `a day of fifteen minute background ticks against a failing flight costs four requests at most`() {
        // Simulate the worker's safety-net interval against a flight the provider does not
        // know. Before the backoff this spent 96 requests; now it spends 4 at most.
        val tick = TimeUnit.MINUTES.toMillis(15)
        var retryAllowedAt = 0L
        var requests = 0
        var now = 0L
        repeat(96) {
            if (now >= retryAllowedAt) {
                requests++
                retryAllowedAt = now + FlightPollingPolicy.retryDelayAfter(FlightNotFound("XX1"))
            }
            now += tick
        }
        assertThat(requests).isAtMost(4)
    }
}

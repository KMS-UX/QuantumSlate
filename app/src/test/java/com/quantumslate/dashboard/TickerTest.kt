package com.quantumslate.dashboard

import com.google.common.truth.Truth.assertThat
import com.quantumslate.dashboard.ui.components.Ticker
import org.junit.Test

/**
 * The arithmetic behind the display tickers.
 *
 * The lifecycle half of `rememberNow` — that it stops below STARTED and keeps running inside the
 * screen saver, which is its own LifecycleOwner — cannot be asserted on the JVM and belongs to
 * the device pass. What can be pinned here is the part that was silently wrong before: a fixed
 * `delay(periodMs)` from an arbitrary start, which left the displayed minute turning over at an
 * arbitrary offset into the real minute.
 */
class TickerTest {

    private val second = 1_000L
    private val halfMinute = 30_000L

    @Test
    fun `the wait lands exactly on the next boundary`() {
        // 12:00:00.250 -> 750ms to the next whole second.
        assertThat(Ticker.millisUntilNextTick(1_700_000_000_250L, second)).isEqualTo(750L)
        // 400ms past a half-minute boundary -> the rest of the half minute. The boundary is
        // derived rather than written down: 1_700_000_000_400 looks like it is 400ms past one
        // and is in fact 20,400ms past, which is the sort of thing a hand-picked literal hides.
        val halfMinuteBoundary = 1_700_000_000_000L / halfMinute * halfMinute
        assertThat(Ticker.millisUntilNextTick(halfMinuteBoundary + 400L, halfMinute))
            .isEqualTo(halfMinute - 400L)
    }

    /**
     * The property that matters, over a span that crosses many boundaries: wherever you start,
     * adding the wait puts you on a boundary. A fixed-period delay satisfies this only at the
     * one instant it happens to start aligned.
     */
    @Test
    fun `adding the wait always lands on a boundary, for every period and every offset`() {
        val periods = listOf(1L, 250L, second, 20_000L, halfMinute, 5 * 60_000L, 30 * 60_000L)
        val base = 1_700_000_000_000L

        periods.forEach { period ->
            (0 until 2_000).forEach { offset ->
                val now = base + offset * 37L // 37 is coprime with the periods above
                val wait = Ticker.millisUntilNextTick(now, period)

                assertThat((now + wait) % period).isEqualTo(0L)
                assertThat(wait).isGreaterThan(0L)
                assertThat(wait).isAtMost(period)
            }
        }
    }

    /**
     * Landing on a boundary waits a whole period rather than returning 0.
     *
     * A zero wait would spin: the loop re-reads the clock, gets the same millisecond, waits zero
     * again. That is a hot loop on a wall-mounted tablet, which is the one thing a ticker must
     * never be.
     */
    @Test
    fun `a wait is never zero, even standing on the boundary`() {
        listOf(1L, second, halfMinute, 60 * 60_000L).forEach { period ->
            val exactly = 1_700_000_000_000L / period * period
            assertThat(exactly % period).isEqualTo(0L) // the fixture really is on a boundary
            assertThat(Ticker.millisUntilNextTick(exactly, period)).isEqualTo(period)
        }
    }

    /** Before 1970 the modulo must still floor, not truncate toward zero. */
    @Test
    fun `instants before the epoch wait forward, not backward`() {
        listOf(-1L, -999L, -1_000L, -86_400_000L - 1).forEach { now ->
            val wait = Ticker.millisUntilNextTick(now, second)
            assertThat(wait).isGreaterThan(0L)
            assertThat(wait).isAtMost(second)
            assertThat(Math.floorMod(now + wait, second)).isEqualTo(0)
        }
    }

    @Test
    fun `a period that cannot tick is rejected rather than dividing by zero`() {
        listOf(0L, -1L, -1_000L).forEach { bad ->
            val thrown = runCatching { Ticker.millisUntilNextTick(0L, bad) }.exceptionOrNull()
            assertThat(thrown).isInstanceOf(IllegalArgumentException::class.java)
        }
    }
}

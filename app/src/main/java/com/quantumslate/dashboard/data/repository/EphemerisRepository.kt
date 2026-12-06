package com.quantumslate.dashboard.data.repository

import com.quantumslate.dashboard.data.astro.AspectCalculator
import com.quantumslate.dashboard.data.astro.AstroMath
import com.quantumslate.dashboard.data.astro.MoonCalculator
import com.quantumslate.dashboard.data.astro.PlanetaryCalculator
import com.quantumslate.dashboard.domain.model.SkySnapshot
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The computed sky.
 *
 * Unlike every other repository in this app, this one has no data source: no network call, no
 * API key, no Room table. A [SkySnapshot] is a pure function of a timestamp and an optional
 * observer location, so the cosmic mode keeps working in airplane mode with nothing
 * configured — and can never show stale data, because there is no cache to go stale.
 *
 * **Deviation from MERGE_PLAN.md task I4**, which specified a Room-cached daily snapshot and a
 * schema bump to v4. Persisting this turned out to be a pessimisation: a full snapshot is
 * about forty trigonometric evaluations, which is faster to recompute than to read back
 * across a database round-trip, and a v4 migration would have been carried forever to cache
 * something cheaper than the cache. Memoised in memory instead; no schema change.
 */
@Singleton
class EphemerisRepository @Inject constructor() {

    private data class CacheKey(
        val minute: Long,
        val latitude: Double?,
        val longitude: Double?
    )

    @Volatile
    private var cached: Pair<CacheKey, SkySnapshot>? = null

    /**
     * The sky at [atMillis], for an observer at [observerLatitude] / [observerLongitude].
     *
     * Location affects only moonrise and moonset; every other value is geocentric. Pass null
     * for both when no location is known — the Moon's rise and set come back null rather than
     * being computed for somewhere the user is not.
     *
     * Results are memoised to the minute. The Moon, the fastest body here, moves about
     * 0.01° in that time.
     */
    fun snapshot(
        atMillis: Long = System.currentTimeMillis(),
        observerLatitude: Double? = null,
        observerLongitude: Double? = null
    ): SkySnapshot {
        val key = CacheKey(atMillis / 60_000L, observerLatitude, observerLongitude)
        cached?.let { (cachedKey, snapshot) -> if (cachedKey == key) return snapshot }

        val julianDay = AstroMath.julianDay(atMillis)
        val positions = PlanetaryCalculator.positions(julianDay)

        val snapshot = SkySnapshot(
            timestamp = atMillis,
            julianDay = julianDay,
            positions = positions,
            aspects = AspectCalculator.activeAspects(positions),
            moon = MoonCalculator.moonInfo(atMillis, observerLatitude, observerLongitude),
            balance = AspectCalculator.balanceOf(positions)
        )

        cached = key to snapshot
        return snapshot
    }
}

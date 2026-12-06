package com.quantumslate.dashboard.data.remote.flight

import com.quantumslate.dashboard.data.local.FlightEntity
import com.quantumslate.dashboard.data.local.PreferencesManager
import javax.inject.Inject
import javax.inject.Singleton

/**
 * The provider chosen in Settings, looked up on every call so switching takes effect at once.
 * The repository, polling policy and widgets see one [FlightDataSource] and never learn which.
 */
@Singleton
class SelectedFlightDataSource @Inject constructor(
    private val preferences: PreferencesManager,
    private val aviationStack: AviationStackDataSource,
    private val aeroDataBox: AeroDataBoxDataSource
) : FlightDataSource {

    val available: List<FlightDataSource> get() = listOf(aviationStack, aeroDataBox)

    private val current: FlightDataSource
        get() = available.firstOrNull { it.id == preferences.getFlightProvider() } ?: aviationStack

    override val id: String get() = current.id
    override val displayName: String get() = current.displayName
    override val freeTierMonthlyRequests: Int? get() = current.freeTierMonthlyRequests

    override suspend fun fetchFlight(flightNumber: String, apiKey: String): Result<FlightEntity> =
        current.fetchFlight(flightNumber, apiKey)
}

package com.quantumslate.dashboard

import com.google.common.truth.Truth.assertThat
import com.google.gson.Gson
import com.google.gson.reflect.TypeToken
import com.quantumslate.dashboard.data.remote.flight.AdbFlight
import com.quantumslate.dashboard.data.remote.flight.AeroDataBoxMapper
import org.junit.Test

/**
 * AeroDataBox flight status mapping. The payload follows the `FlightContract` schema in
 * AeroDataBox's published OpenAPI spec (openapi-rapidapi-v1.yaml, fetched 2026-09-14): times as
 * `{utc, local}` pairs in "yyyy-MM-dd HH:mmZ" form, status as an enum name. No live key was
 * available, so the first real response on the device is the remaining check.
 */
class AeroDataBoxMapperTest {

    private val json = """
        [
          {
            "number": "BA 2490", "status": "Delayed", "codeshareStatus": "IsOperator", "isCargo": false,
            "departure": {
              "airport": {"icao": "EGKK", "iata": "LGW", "name": "London Gatwick"},
              "scheduledTime": {"utc": "2026-09-14 08:15Z", "local": "2026-09-14 09:15+01:00"},
              "revisedTime": {"utc": "2026-09-14 08:55Z", "local": "2026-09-14 09:55+01:00"},
              "terminal": "S", "gate": "34", "quality": ["Basic", "Live"]
            },
            "arrival": {
              "airport": {"icao": "LEPA", "iata": "PMI", "name": "Palma de Mallorca"},
              "scheduledTime": {"utc": "2026-09-14 10:30Z", "local": "2026-09-14 12:30+02:00"},
              "quality": ["Basic"]
            },
            "airline": {"name": "British Airways", "iata": "BA", "icao": "BAW"}
          },
          {
            "number": "IB 7412", "status": "Expected", "codeshareStatus": "IsCodeshared",
            "departure": {"airport": {"iata": "LGW", "name": "London Gatwick"}, "scheduledTime": {"utc": "2026-09-14 08:15Z", "local": "2026-09-14 09:15+01:00"}},
            "arrival": {"airport": {"iata": "PMI", "name": "Palma"}},
            "airline": {"name": "Iberia"}
          }
        ]
    """.trimIndent()

    private val flights: List<AdbFlight> = Gson().fromJson(json, object : TypeToken<List<AdbFlight>>() {}.type)
    private val utc0815 = AeroDataBoxMapper.parseTime("2026-09-14 08:15Z")

    @Test
    fun `times parse from the utc field, with or without a T or seconds`() {
        assertThat(utc0815).isGreaterThan(0L)
        assertThat(AeroDataBoxMapper.parseTime("2026-09-14T08:15:00Z")).isEqualTo(utc0815)
        assertThat(AeroDataBoxMapper.parseTime("2026-09-14 09:15+01:00")).isEqualTo(utc0815)
        assertThat(AeroDataBoxMapper.parseTime("garbage")).isEqualTo(0L)
    }

    @Test
    fun `the operating flight is chosen over its codeshare`() {
        assertThat(AeroDataBoxMapper.pick(flights, utc0815)?.airline?.name).isEqualTo("British Airways")
    }

    @Test
    fun `a record maps to the app's flight with the revised time, gate and terminal`() {
        val e = AeroDataBoxMapper.toEntity(AeroDataBoxMapper.pick(flights, utc0815)!!, "ba 2490", now = 1)
        assertThat(e.flightNumber).isEqualTo("BA2490")
        assertThat(e.departureAirport).isEqualTo("LGW")
        assertThat(e.arrivalAirport).isEqualTo("PMI")
        assertThat(e.scheduledDeparture).isEqualTo(utc0815)
        assertThat(e.estimatedDeparture).isEqualTo(utc0815 + 40 * 60_000)
        assertThat(e.estimatedArrival).isNull()
        assertThat(e.gate).isEqualTo("34")
        assertThat(e.terminal).isEqualTo("S")
        assertThat(e.status).isEqualTo("Delayed")
    }

    @Test
    fun `terminal statuses use the words the polling policy stops on`() {
        assertThat(AeroDataBoxMapper.statusLabel("Arrived").lowercase()).isEqualTo("landed")
        assertThat(AeroDataBoxMapper.statusLabel("Canceled").lowercase()).isEqualTo("cancelled")
        assertThat(AeroDataBoxMapper.statusLabel("Diverted").lowercase()).isEqualTo("diverted")
        assertThat(AeroDataBoxMapper.statusLabel(null)).isEqualTo("Unknown")
        assertThat(AeroDataBoxMapper.statusLabel("EnRoute")).isEqualTo("En route")
    }

    @Test
    fun `a nearest-date pick prefers the flight closest to now`() {
        val twoDays = listOf(
            flights[0].copy(departure = flights[0].departure!!.copy(scheduledTime = flights[0].departure!!.scheduledTime!!.copy(utc = "2026-09-16 08:15Z"))),
            flights[0]
        )
        assertThat(AeroDataBoxMapper.pick(twoDays, utc0815)?.departure?.scheduledTime?.utc).isEqualTo("2026-09-14 08:15Z")
    }
}

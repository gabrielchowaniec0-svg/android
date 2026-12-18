package com.kinetic.launcher.island

import com.kinetic.launcher.island.FlightDayRules.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Finding flights in calendar events, and which part of the day it is. */
class FlightDayTest {
    private val airlines = mapOf("UA" to "UAL", "LO" to "LOT", "AA" to "AAL", "9E" to "EDV")

    @Test
    fun findsFlightsHoweverTheyreWritten() {
        val a = FlightDayRules.parse("Flight to Kraków (LO 4)", null, null, airlines)!!
        assertEquals("LO4", a.shown)
        assertEquals("LOT4", a.callsign)
        assertEquals("Kraków", a.to)

        val b = FlightDayRules.parse("UA1234 ORD → EWR", null, "Terminal 1, Gate B12", airlines)!!
        assertEquals("UA1234", b.shown)
        assertEquals("EWR", b.to)
        assertEquals("B12", b.gate)

        val c = FlightDayRules.parse("Flight to Chicago", "United Airlines UA 2201", null, airlines)!!
        assertEquals("UA2201", c.shown)
        assertEquals("Chicago", c.to)
    }

    @Test
    fun ignoresThingsThatArentFlights() {
        assertNull(FlightDayRules.parse("Math test room B12", null, null, airlines))
        assertNull(FlightDayRules.parse("Dentist", "Suite 300", null, airlines))
        assertNull(FlightDayRules.parse("Polish school", null, "Bring book 2", airlines))
    }

    @Test
    fun phasesThroughTheDay() {
        val h = 3_600_000L
        val dep = 100 * h
        val arr = dep + 2 * h
        assertEquals(Phase.None, FlightDayRules.phase(dep - 7 * h, dep, arr))
        assertEquals(Phase.Soon, FlightDayRules.phase(dep - 2 * h, dep, arr))
        assertEquals(Phase.Boarding, FlightDayRules.phase(dep - 20 * 60_000L, dep, arr))
        assertEquals(Phase.InAir, FlightDayRules.phase(dep + h, dep, arr))
        assertEquals(Phase.Landed, FlightDayRules.phase(arr + 10 * 60_000L, dep, arr))
        assertEquals(Phase.None, FlightDayRules.phase(arr + h, dep, arr))
        assertEquals(0.5f, FlightDayRules.progress(dep + h, dep, arr), 0.001f)
        // No landing time in the event: assume about three hours.
        assertEquals(Phase.InAir, FlightDayRules.phase(dep + 2 * h, dep, null))
    }
}

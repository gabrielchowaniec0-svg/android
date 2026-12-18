package com.kinetic.launcher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class CountdownRulesTest {
    private val today = LocalDate.of(2026, 12, 18)
    private val zone = ZoneId.of("America/Chicago")

    private fun parse(s: String) = CountdownRules.parse(s, today)

    @Test
    fun holidays() {
        assertEquals(CountdownRules.Pin("Christmas", LocalDate.of(2026, 12, 25)), parse("christmas"))
        assertEquals(CountdownRules.Pin("New Year's Day", LocalDate.of(2027, 1, 1)), parse("new year"))
        assertEquals(CountdownRules.Pin("4th of July", LocalDate.of(2027, 7, 4)), parse("the 4th of july"))
        assertEquals(LocalDate.of(2027, 11, 25), parse("thanksgiving")?.date)
    }

    @Test
    fun namedThingWithADate() {
        assertEquals(CountdownRules.Pin("Trip", LocalDate.of(2027, 3, 3)), parse("my trip on march 3"))
        assertEquals(CountdownRules.Pin("Trip", LocalDate.of(2027, 3, 3)), parse("my trip on 3/3"))
        assertEquals(CountdownRules.Pin("Mom's birthday", LocalDate.of(2026, 12, 20)), parse("mom's birthday dec 20"))
        assertEquals(CountdownRules.Pin("Mom's birthday", LocalDate.of(2026, 12, 20)), parse("Mom’s birthday is on December 20th"))
        assertEquals(CountdownRules.Pin("Spring break", LocalDate.of(2027, 3, 22)), parse("spring break march 22 2027"))
        assertEquals(CountdownRules.Pin("Soccer game", LocalDate.of(2026, 12, 20)), parse("soccer game sunday"))
    }

    @Test
    fun withATime() {
        assertEquals(CountdownRules.Pin("Flight", LocalDate.of(2026, 12, 20), 9 * 60 + 30), parse("my flight on dec 20 at 9:30 am"))
        assertEquals(CountdownRules.Pin("Party", LocalDate.of(2026, 12, 19), 15 * 60), parse("party tomorrow at 3"))
    }

    @Test
    fun noDateMeansLookItUp() {
        assertEquals(CountdownRules.Pin("Mom's birthday", null), parse("mom's birthday"))
        assertEquals(CountdownRules.Pin("Trip", null), parse("my trip"))
        assertNull(parse("   "))
    }

    @Test
    fun pastDatesRollToNextYearUnlessTheYearIsSaid() {
        assertEquals(LocalDate.of(2027, 3, 3), CountdownRules.date("march 3", today))
        assertNull(CountdownRules.date("march 3 2026", today))
        assertNull(CountdownRules.date("february 30", today))
        assertNull(CountdownRules.date("on 3", today))
    }

    @Test
    fun dateInText() {
        assertEquals(LocalDate.of(2026, 12, 20), CountdownRules.dateIn("Mom's birthday is December 20", today))
        assertNull(CountdownRules.dateIn("the wifi password is cat123", today))
    }

    @Test
    fun whatTheIslandShows() {
        val xmas = CountdownRules.at(LocalDate.of(2026, 12, 25), null, zone)
        val now = CountdownRules.at(today, 10 * 60, zone)
        assertEquals("7 days", CountdownRules.value(now, xmas, zone))
        val party = xmas + 10 * 3600_000L // 10 am on Christmas
        assertEquals("1 day", CountdownRules.value(party - 25 * 3600_000L, party, zone))
        assertEquals("2 days", CountdownRules.value(xmas - 30 * 3600_000L, xmas, zone))
        assertEquals("5h 20m", CountdownRules.value(xmas - (5 * 60 + 20) * 60_000L, xmas, zone))
        assertEquals("12 min", CountdownRules.value(xmas - 12 * 60_000L, xmas, zone))
        assertEquals("Today!", CountdownRules.value(xmas + 1000, xmas, zone))
    }

    @Test
    fun goneTheDayAfter() {
        val xmas = CountdownRules.at(LocalDate.of(2026, 12, 25), null, zone)
        assertFalse(CountdownRules.expired(xmas + 23 * 3600_000L, xmas, zone))
        assertTrue(CountdownRules.expired(xmas + 25 * 3600_000L, xmas, zone))
    }

    @Test
    fun pickWhichToRemove() {
        val items = listOf("Christmas", "Trip", "Mom's birthday")
        assertEquals("Christmas", CountdownRules.pick(items, { it }, "christmas"))
        assertEquals("Christmas", CountdownRules.pick(items, { it }, "xmas"))
        assertEquals("Mom's birthday", CountdownRules.pick(items, { it }, "mom's birthday"))
        assertEquals("Trip", CountdownRules.pick(items, { it }, "my trip"))
        assertEquals("Mom's birthday", CountdownRules.pick(items, { it }, null))
        assertNull(CountdownRules.pick(items, { it }, "easter"))
    }
}

package com.kinetic.launcher.flights

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class FlightsTest {
    private val today = LocalDate.of(2026, 12, 22)
    private val zone = ZoneId.of("America/Chicago")
    private fun at(day: String, h: Int, m: Int = 0) = LocalDate.parse(day).atTime(h, m).atZone(zone).toInstant().toEpochMilli()

    private fun leg(pnr: String, from: String, to: String, air: String, num: String, day: Int, seat: String, seq: String, extra: String = "") =
        pnr.padEnd(7) + from + to + air.padEnd(3) + num.padEnd(5) + "%03d".format(day) + "Y" + seat.padStart(4, '0') + seq.padEnd(5) + "1" + "%02X".format(extra.length) + extra

    private val one = "M1" + "TESTER/ANNA MARIA MS".take(20).padEnd(20) + "E" + leg("ABC123", "ORD", "KRK", "LO", "0004", 362, "12A", "0045")

    @Test
    fun readsABoardingPass() {
        assertEquals(60, one.length)
        val f = Bcbp.parse(one, today).single()
        assertEquals("LO4", f.shown)
        assertEquals("ORD", f.from)
        assertEquals("KRK", f.to)
        assertEquals("2026-12-28", f.date)
        assertEquals("12A", f.seat)
        assertEquals("45", f.sequence)
        assertEquals("ABC123", f.booking)
        assertEquals("Anna Maria Tester", f.passenger)
    }

    @Test
    fun readsAConnection() {
        val two = "M2" + "TESTER/ANNA".padEnd(20) + "E" +
            leg("ABC123", "ORD", "WAW", "LO", "0002", 362, "12A", "0045", extra = ">60000EXTRA AIRLINE DATA") +
            leg("ABC123", "WAW", "KRK", "LO", "3923", 363, "3C", "0007")
        val (a, b) = Bcbp.parse(two, today)
        assertEquals("LO2 ORD WAW 2026-12-28", "${a.shown} ${a.from} ${a.to} ${a.date}")
        assertEquals("LO3923 WAW KRK 2026-12-29 3C", "${b.shown} ${b.from} ${b.to} ${b.date} ${b.seat}")
    }

    @Test
    fun otherBarcodesAreNotFlights() {
        assertTrue(Bcbp.parse("https://example.com/", today).isEmpty())
        assertTrue(Bcbp.parse("M" + "x".repeat(80), today).isEmpty())
        assertTrue(Bcbp.parse(one.take(40), today).isEmpty())
        // Cut off in the middle of the second leg: keep the first.
        assertEquals(1, Bcbp.parse("M2" + one.drop(2), today).size)
    }

    @Test
    fun theYearIsTheClosestOne() {
        assertEquals(LocalDate.of(2027, 1, 3), Bcbp.date(3, today))
        assertEquals(LocalDate.of(2026, 12, 28), Bcbp.date(362, LocalDate.of(2027, 1, 2)))
    }

    @Test
    fun redrawnBarcodesScanTheSame() {
        for (format in listOf("AZTEC", "PDF_417", "QR_CODE")) {
            val m = PassReader.matrix(format, one, 900, if (PassReader.isWide(format)) 360 else 900)
            // On a bigger white page, like a screenshot.
            val w = m.width + 200
            val h = m.height + 300
            val px = IntArray(w * h) { -1 }
            for (y in 0 until m.height) for (x in 0 until m.width) if (m.get(x, y)) px[(y + 150) * w + x + 100] = 0xFF000000.toInt()
            val r = PassReader.decode(px, w, h)
            assertEquals(format, one, r?.text)
            assertEquals(format, r?.barcodeFormat?.name)
            // And turned sideways.
            val t = IntArray(px.size)
            for (y in 0 until h) for (x in 0 until w) t[x * h + (h - 1 - y)] = px[y * w + x]
            assertEquals("$format sideways", one, PassReader.decode(t, h, w)?.text)
        }
    }

    @Test
    fun readsAWalletPass() {
        val json = """{"relevantDate":"2026-12-28T17:40-06:00","barcode":{"format":"PKBarcodeFormatAztec","message":"$one"},
            "boardingPass":{"headerFields":[{"key":"gate","label":"GATE","value":"M12"}],
            "primaryFields":[{"key":"depart","label":"CHICAGO","value":"ORD"},{"key":"arrive","label":"KRAKOW","value":"KRK"}],
            "auxiliaryFields":[{"key":"boardingTime","label":"BOARDING","value":"5:00 PM"},{"key":"departureTime","label":"DEPARTS","value":"5:40 PM"},
            {"key":"zone","label":"GROUP","value":"2"},{"key":"terminal","label":"TERMINAL","value":"TBD"}]}}"""
        val f = PkPass.parse(json, today).single()
        assertEquals("LO4 M12 2 12A", "${f.shown} ${f.gate} ${f.group} ${f.seat}")
        assertEquals("17:00", f.boards)
        assertEquals("17:40", f.departs)
        assertEquals("", f.terminal)
        assertEquals("AZTEC", f.codeFormat)
        assertEquals(one, f.codeData)
    }

    @Test
    fun upcomingAndPast() {
        val a = Flight(1, "LO", "4", date = "2026-12-28", departs = "17:40")
        val b = Flight(2, "LO", "3", date = "2027-01-05")
        val noDate = Flight(3, "UA", "1")
        val all = listOf(noDate, b, a)
        assertEquals(listOf(1L, 2L, 3L), FlightRules.upcoming(all, at("2026-12-28", 20), zone).map { it.id })
        assertEquals(listOf(2L, 3L), FlightRules.upcoming(all, at("2026-12-28", 22), zone).map { it.id })
        assertFalse(FlightRules.isPast(b, at("2027-01-05", 23), zone))
        assertTrue(FlightRules.isPast(b, at("2027-01-06", 5), zone))
        assertEquals(at("2026-12-28", 17), FlightRules.boardsAt(a, zone))
        assertEquals(at("2026-12-27", 23, 50), FlightRules.boardsAt(a.copy(departs = "00:20", boards = "23:50"), zone))
    }

    @Test
    fun aNewPassUpdatesTheSameFlight() {
        val old = Flight(7, "UA", "12", "ORD", "EWR", "2026-12-28", departs = "09:00", gate = "B1", codeFormat = "AZTEC", codeData = "old")
        val fresh = Flight(0, "UA", "12", "ORD", "EWR", "2026-12-28", seat = "9F", codeFormat = "QR_CODE", codeData = "new")
        assertTrue(FlightRules.same(old, fresh))
        assertFalse("someone else's pass", FlightRules.same(old.copy(passenger = "Anna"), fresh.copy(passenger = "Ben")))
        val m = FlightRules.merge(old, fresh)
        assertEquals("7 09:00 B1 9F QR_CODE new", "${m.id} ${m.departs} ${m.gate} ${m.seat} ${m.codeFormat} ${m.codeData}")
    }

    @Test
    fun typing() {
        assertEquals("UA" to "1234", FlightRules.splitNumber("ua 1234"))
        assertEquals("U2" to "45", FlightRules.splitNumber("U2 0045"))
        assertEquals("LO" to "4", FlightRules.splitNumber("LO4"))
        assertEquals(null, FlightRules.splitNumber("hello"))
        assertEquals("17:40", FlightRules.time("5:40 PM"))
        assertEquals("17:40", FlightRules.time("17:40"))
        assertEquals("00:05", FlightRules.time("12:05 am"))
        assertEquals("", FlightRules.time("soon"))
        assertEquals("5:40 PM", FlightRules.clock("17:40"))
        assertEquals("Tomorrow", FlightRules.dayWords(Flight(1, date = "2026-12-23"), today))
    }

    @Test
    fun savesAndLoads() {
        val f = Flight(5, "LO", "4", "ORD", "KRK", "2026-12-28", "17:40", "17:00", "09:15", "5", "M12", "12A", "2", "Anna Tester", "ABC123", "45", "Window!", "AZTEC", one, "p1.jpg")
        assertEquals(listOf(f, Flight(6)), FlightStore.decode(FlightStore.encode(listOf(f, Flight(6)))))
    }
}

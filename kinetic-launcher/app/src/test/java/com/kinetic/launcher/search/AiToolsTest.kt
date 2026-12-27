package com.kinetic.launcher.search

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId
import java.time.ZonedDateTime

class AiToolsTest {
    private val asked = ArrayList<String>()
    private val phone = object : AiTools.Phone {
        override fun now(): ZonedDateTime = ZonedDateTime.of(2026, 12, 27, 1, 0, 0, 0, ZoneId.of("America/Chicago"))
        override fun where(): AiTools.Place? = null
        override fun fahrenheit() = true
        override fun battery() = "64%, not charging"
        override fun events(from: LocalDate, until: LocalDate) = listOf("$from to $until")
        override fun calculate(sum: String) = if (sum == "17*24") "408" else null
    }

    private fun tools(online: Boolean = true, private: Boolean = false, page: String = "{}") =
        AiTools(phone, { asked += it; page }, online, private = private)

    private fun AiTools.ask(name: String, arg: String = "") =
        JSONObject(all.first { it.name == name }.call(if (arg.isEmpty()) "{}" else JSONObject().put("x", arg).toString())).getString("result")

    @Test
    fun timeWorksWithoutTheInternet() {
        val t = tools(online = false)
        assertEquals("It is 1:00 AM on Sunday, December 27, 2026 here (America/Chicago).", t.ask("get_time", "here"))
        t.fresh()
        val w = t.ask("get_time", "Warsaw")
        assertTrue(w, w.startsWith("It is 8:00 AM on Sunday") && w.endsWith("That is 7 hours ahead of here."))
        t.fresh()
        assertTrue(t.ask("get_time", "New York, USA").endsWith("That is 1 hour ahead of here."))
        assertTrue(asked.isEmpty())
    }

    @Test
    fun offlineHasNoWebTools() {
        assertEquals(listOf("get_time", "calculate", "get_battery", "get_calendar"), tools(online = false).all.map { it.name })
        assertTrue(tools().all.any { it.name == "search_web" })
    }

    @Test
    fun nothingGoesOutAfterTheCalendar() {
        val t = tools()
        assertTrue(t.ask("get_calendar", "tomorrow").contains("2026-12-28 to 2026-12-29"))
        assertTrue(t.sawCalendar)
        t.fresh()
        for (w in listOf("search_web", "get_news", "get_weather", "read_page")) t.ask(w, "Paris")
        t.fresh()
        t.ask("get_time", "Zakopane")
        assertTrue("asked the web: $asked", asked.isEmpty())
        // And it stays that way when the conversation is picked up again.
        tools(private = true).ask("search_web", "dentist")
        assertTrue(asked.isEmpty())
    }

    @Test
    fun aFewLookupsAtMost() {
        val t = tools()
        repeat(4) { t.ask("calculate", "17*24") }
        assertTrue(t.ask("calculate", "17*24").startsWith("No more lookups"))
        t.fresh()
        assertEquals("17*24 = 408", t.ask("calculate", "17*24"))
    }

    @Test
    fun onlyRealWebsites() {
        assertTrue(AiTools.allowed("https://www.bbc.com/news?x=1"))
        for (u in listOf("http://bbc.com", "https://192.168.1.1/", "https://localhost/", "https://router.local/", "https://[::1]/", "file:///sdcard/x", "https://me:pw@bbc.com/", "https://bbc.com:8443/", "content://x/y", "hello")) {
            assertFalse(u, AiTools.allowed(u))
        }
        assertEquals("That link can't be opened.", tools().ask("read_page", "https://10.0.0.1/admin"))
        assertTrue(asked.isEmpty())
    }

    @Test
    fun knowsWhatAQuestionIsAbout() {
        assertEquals("chopin", AiTools.subject("when did chopin die?"))
        assertEquals("willis tower", AiTools.subject("how tall is the willis tower"))
        assertEquals("president of poland", AiTools.subject("who is the president of poland"))
        assertEquals("Boeing 787", AiTools.subject("Boeing 787"))
    }

    @Test
    fun readsPages() {
        val html = "<html><head><title>A &amp; B</title><script>var x = 'no';</script></head><body><nav><p>Menu menu menu menu menu menu menu menu menu</p></nav>" +
            "<p>It&#x27;s a <b>long</b> enough paragraph to be worth reading aloud.</p></body></html>"
        assertEquals("Page \"A & B\":\nIt's a long enough paragraph to be worth reading aloud.", tools(page = html).ask("read_page", "https://example.com/a"))
    }

    @Test
    fun aFailedLookupSaysSo() {
        val t = AiTools(phone, { error("offline") }, true)
        for (n in listOf("search_web", "get_news", "get_weather")) assertTrue(n, t.ask(n, "Poland").contains("couldn't look it up"))
    }

    @Test
    fun describesItself() {
        for (t in tools().all) {
            val o = JSONObject(t.json())
            assertEquals(t.name, o.getString("name"))
            assertTrue("small models want few arguments", o.getJSONObject("parameters").getJSONObject("properties").length() <= 1)
        }
    }
}

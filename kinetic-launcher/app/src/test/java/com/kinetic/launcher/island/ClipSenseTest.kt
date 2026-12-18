package com.kinetic.launcher.island

import com.kinetic.launcher.island.ClipSense.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Smart clipboard: what you copied, and which button the island offers. */
class ClipSenseTest {
    private fun kind(t: String) = ClipSense.classify(t)

    @Test
    fun flights() {
        assertEquals(Kind.Flight("UA123", "UA", "123"), kind("UA123"))
        assertEquals(Kind.Flight("LO3", "LO", "3"), kind("LO 3"))
        assertEquals(Kind.Flight("UAL900", "UAL", "900"), kind("ual900"))
        assertEquals("DL1234", (kind("Flight DL 1234") as Kind.Flight).shown)
        // Not an airline.
        assertNull(kind("XQ12"))
    }

    @Test
    fun parcels() {
        val ups = kind("1Z999AA10123456784") as Kind.Parcel
        assertEquals("UPS", ups.carrier)
        assertTrue(ups.url.startsWith("https://www.ups.com/"))
        assertEquals("USPS", (kind("9400 1000 0000 0000 0000 00") as Kind.Parcel).carrier)
        assertEquals("USPS", (kind("EA123456789US") as Kind.Parcel).carrier)
        assertEquals("FedEx", (kind("123456789012") as Kind.Parcel).carrier)
        assertEquals("DHL", (kind("JJD000390007896543210") as Kind.Parcel).carrier)
        assertEquals("Poczta Polska", (kind("RR123456789PL") as Kind.Parcel).carrier)
    }

    @Test
    fun linksEmailsPhones() {
        assertEquals(Kind.Link("https://chowaniec.net/x?y=1"), kind("https://chowaniec.net/x?y=1"))
        assertEquals(Kind.Link("https://www.example.com"), kind("www.example.com"))
        assertEquals(Kind.Email("someone@example.com"), kind("someone@example.com"))
        assertEquals(Kind.Phone("+48 600 123 456"), kind("+48 600 123 456"))
        assertEquals(Kind.Phone("(555) 123-4567"), kind("(555) 123-4567"))
        assertEquals(Kind.Phone("5551234567"), kind("5551234567"))
        // A date or a big number is not a phone number.
        assertNull(kind("12.05.2024"))
        assertNull(kind("1,234,567"))
    }

    @Test
    fun codes() {
        assertEquals(Kind.Code("482913", "482913"), kind("482913"))
        assertEquals(Kind.Code("G-123456", "123456"), kind("G-123456"))
    }

    @Test
    fun addresses() {
        assertTrue(kind("123 Main St, Springfield, IL 62704") is Kind.Address)
        assertTrue(kind("1600 Amphitheatre Parkway\nMountain View, CA 94043") is Kind.Address)
        assertTrue(kind("ul. Marszałkowska 10, 00-590 Warszawa") is Kind.Address)
        assertTrue(kind("Hauptstraße 5, 10115 Berlin") is Kind.Address)
        assertEquals("1600 Amphitheatre Parkway, Mountain View, CA 94043", (kind("1600 Amphitheatre Parkway\nMountain View, CA 94043") as Kind.Address).text)
    }

    @Test
    fun ordinaryTextIsLeftAlone() {
        assertNull(kind("See you tomorrow at school!"))
        assertNull(kind("I have 3 dogs and a cat"))
        assertNull(kind("hello"))
        assertNull(kind(""))
        assertNull(kind("The quick brown fox jumps over the lazy dog"))
    }
}

/** Signs that something was just copied (toasts, menu buttons). */
class CopySignsTest {
    @Test
    fun copiedToasts() {
        assertTrue(ClipSense.looksCopied("Copied to clipboard"))
        assertTrue(ClipSense.looksCopied("Link copied"))
        assertTrue(ClipSense.looksCopied("Skopiowano do schowka"))
        assertTrue(ClipSense.looksCopied("In die Zwischenablage kopiert"))
        assertTrue(!ClipSense.looksCopied("Kinetic pasted from your clipboard"))
        assertTrue(!ClipSense.looksCopied("Message sent"))
        assertTrue(!ClipSense.looksCopied(null))
    }

    @Test
    fun copyButtons() {
        assertTrue(ClipSense.isCopyButton("Copy"))
        assertTrue(ClipSense.isCopyButton("Copy link"))
        assertTrue(ClipSense.isCopyButton("Kopiuj"))
        assertTrue(ClipSense.isCopyButton("Link kopieren"))
        assertTrue(!ClipSense.isCopyButton("Copyright 2026"))
        assertTrue(!ClipSense.isCopyButton("Share"))
    }
}

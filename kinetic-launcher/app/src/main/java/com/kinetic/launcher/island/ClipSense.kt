package com.kinetic.launcher.island

import java.net.URLEncoder

/**
 * Works out what something you copied is, so the island can offer the right button:
 * a flight (Track), a parcel (Track package), a link (Open), a phone number (Call),
 * an email address (Email), an address (Directions) or a one-time code (Paste).
 * Plain Kotlin, tested on a computer (ClipSenseTest).
 */
internal object ClipSense {

    sealed interface Kind {
        /** "UA123": [airline] is the 2- or 3-letter code, [number] the digits. */
        data class Flight(val shown: String, val airline: String, val number: String) : Kind
        data class Parcel(val number: String, val carrier: String, val url: String) : Kind
        data class Link(val url: String) : Kind
        data class Phone(val number: String) : Kind
        data class Email(val address: String) : Kind
        data class Address(val text: String) : Kind
        data class Code(val shown: String, val copy: String) : Kind
    }

    /** Airlines whose 2-letter codes count as flights (so "AB12" isn't one). */
    private val IATA = setOf(
        "UA", "AA", "DL", "WN", "B6", "AS", "NK", "F9", "HA", "G4", "SY", "MX", "QX", "OO", "YX", "9E", "MQ", "OH", "YV", "ZW", "C5", "G7", "PT",
        "AC", "WS", "PD", "TS", "AM", "Y4", "VB", "CM", "AV", "LA", "JJ", "G3", "AD", "AR", "H2",
        "LO", "LH", "BA", "AF", "KL", "AY", "SK", "LX", "OS", "SN", "EI", "IB", "AZ", "TK", "TP", "A3", "OK", "RO", "BT", "LG", "EN", "EW", "4U",
        "DY", "D8", "FR", "U2", "EC", "W6", "W4", "VY", "V7", "HV", "TO", "BE", "LS", "X3", "DE", "4Y", "OU", "JU", "FB", "PS", "VS", "TOM",
        "EK", "QR", "EY", "GF", "WY", "SV", "MS", "RJ", "ME", "KU", "FZ", "G9", "J9", "XY", "ET", "KQ", "SA", "AT", "WB",
        "AI", "6E", "UK", "SG", "IX", "QP", "CA", "MU", "CZ", "HU", "3U", "ZH", "MF", "HX", "UO", "CX", "BR", "CI", "JX",
        "NH", "JL", "MM", "BC", "GK", "KE", "OZ", "7C", "LJ", "TW", "VN", "VJ", "TG", "FD", "SQ", "TR", "MH", "AK", "D7", "GA", "QZ", "PR", "5J",
        "QF", "JQ", "VA", "NZ", "FJ",
    )

    /** ICAO (3-letter) airline codes that count as flights too ("UAL123", "LOT3"). */
    private val ICAO = setOf(
        "UAL", "AAL", "DAL", "SWA", "JBU", "ASA", "NKS", "FFT", "HAL", "AAY", "SCX", "ACA", "WJA", "AMX", "CMP", "AVA", "LAN",
        "LOT", "DLH", "BAW", "AFR", "KLM", "FIN", "SAS", "SWR", "AUA", "BEL", "EIN", "IBE", "ITY", "THY", "TAP", "AEE", "RYR", "EZY",
        "WZZ", "VLG", "NAX", "NOZ", "VIR", "UAE", "QTR", "ETD", "SVA", "ETH", "AIC", "CCA", "CES", "CSN", "CPA", "EVA", "CAL", "ANA",
        "JAL", "KAL", "AAR", "SIA", "MAS", "GIA", "PAL", "QFA", "ANZ", "VOZ", "THA", "HVN",
    )

    fun classify(raw: String?): Kind? {
        val text = raw?.trim()?.trim('"', '\'', '“', '”') ?: return null
        if (text.isEmpty() || text.length > 500) return null
        val oneLine = !text.contains('\n')

        CodeFinder.bareCode(text)?.let { return Kind.Code(it.shown, it.copy) }
        if (oneLine) {
            flight(text)?.let { return it }
            parcel(text)?.let { return it }
            link(text)?.let { return it }
            email(text)?.let { return it }
            phone(text)?.let { return it }
        }
        if (isAddress(text)) return Kind.Address(text.replace(Regex("\\s*\\n\\s*"), ", "))
        return null
    }

    private fun flight(t: String): Kind.Flight? {
        val m = Regex("^(?:flight\\s+)?([A-Za-z][A-Za-z0-9]|\\d[A-Za-z]|[A-Za-z]{3})\\s?(\\d{1,4})$", RegexOption.IGNORE_CASE).matchEntire(t) ?: return null
        val air = m.groupValues[1].uppercase()
        if (air.length == 2 && air !in IATA) return null
        if (air.length == 3 && air !in ICAO) return null
        val num = m.groupValues[2].trimStart('0').ifEmpty { "0" }
        return Kind.Flight(air + num, air, num)
    }

    private fun enc(s: String) = URLEncoder.encode(s, "UTF-8")

    private fun parcel(raw: String): Kind.Parcel? {
        val t = raw.replace(Regex("[\\s-]"), "").uppercase()
        if (t.length < 10 || t.length > 34) return null
        fun p(carrier: String, url: String) = Kind.Parcel(t, carrier, url)
        val ups = "https://www.ups.com/track?tracknum=${enc(t)}"
        val usps = "https://tools.usps.com/go/TrackConfirmAction?tLabels=${enc(t)}"
        val fedex = "https://www.fedex.com/fedextrack/?trknbr=${enc(t)}"
        val dhl = "https://www.dhl.com/global-en/home/tracking/tracking-express.html?submit=1&tracking-id=${enc(t)}"
        val any = "https://t.17track.net/en#nums=${enc(t)}"
        return when {
            Regex("^1Z[0-9A-Z]{16}$").matches(t) -> p("UPS", ups)
            Regex("^(?:T\\d{10}|K\\d{10})$").matches(t) -> p("UPS", ups)
            Regex("^(?:94|93|92|95|82)\\d{18,20}$").matches(t) -> p("USPS", usps)
            Regex("^420\\d{5}(?:94|93|92|95)\\d{18,20}$").matches(t) -> p("USPS", usps)
            Regex("^[A-Z]{2}\\d{9}US$").matches(t) -> p("USPS", usps)
            Regex("^(?:JJD\\d{18}|JVGL\\d{16}|GM\\d{16,18}|LX\\d{9}DE|3S[A-Z]{4}\\d{7,9})$").matches(t) -> p("DHL", dhl)
            Regex("^TBA\\d{12}$").matches(t) -> p("Amazon", "https://track.amazon.com/tracking/${enc(t)}")
            Regex("^[A-Z]{2}\\d{9}PL$").matches(t) -> p("Poczta Polska", "https://emonitoring.poczta-polska.pl/?numer=${enc(t)}")
            Regex("^[A-Z]{2}\\d{9}[A-Z]{2}$").matches(t) -> p("Post", any)
            // FedEx: 12, 15 or 20/22 digits (96…). Only plain digits, never a phone number shape.
            Regex("^\\d{12}$|^\\d{15}$|^96\\d{20}$|^61\\d{18}$").matches(t) && raw.none { it == '+' || it == '(' } -> p("FedEx", fedex)
            else -> null
        }
    }

    private fun link(t: String): Kind.Link? {
        if (t.contains(' ')) return null
        if (Regex("^https?://[^\\s/$.?#][^\\s]*$", RegexOption.IGNORE_CASE).matches(t)) return Kind.Link(t)
        if (Regex("^www\\.[^\\s]+\\.[a-z]{2,}(?:[/?#][^\\s]*)?$", RegexOption.IGNORE_CASE).matches(t)) return Kind.Link("https://$t")
        return null
    }

    private fun email(t: String): Kind.Email? {
        val a = t.removePrefix("mailto:")
        return if (Regex("^[A-Za-z0-9._%+-]+@[A-Za-z0-9-]+(?:\\.[A-Za-z0-9-]+)*\\.[A-Za-z]{2,}$").matches(a)) Kind.Email(a) else null
    }

    private fun phone(t: String): Kind.Phone? {
        val s = t.removePrefix("tel:")
        if (!Regex("^\\+?[\\d\\s().-]+$").matches(s)) return null
        val digits = s.count(Char::isDigit)
        if (digits < 7 || digits > 15) return null
        // Looks like a date (12.05.2024) or a sum (1.234.567)?
        if (Regex("^\\d{1,2}[./]\\d{1,2}[./]\\d{2,4}$").matches(s)) return null
        if (Regex("^\\d{1,3}(?:[.,]\\d{3})+$").matches(s)) return null
        // A bare run of digits with no separators is a phone number only at normal lengths.
        if (Regex("^\\d+$").matches(s) && digits !in setOf(9, 10, 11)) return null
        return Kind.Phone(s.trim())
    }

    private val STREET = Regex(
        "\\b(?:street|st|avenue|ave|road|rd|boulevard|blvd|drive|dr|lane|ln|way|court|ct|place|pl|parkway|pkwy|highway|hwy|" +
            "circle|cir|terrace|ter|trail|trl|square|sq|plaza|loop|row|crescent|close)\\b\\.?",
        RegexOption.IGNORE_CASE,
    )

    /** "123 Main St, Springfield, IL 62704", "ul. Marszałkowska 10, 00-590 Warszawa"… */
    fun isAddress(t: String): Boolean {
        if (t.length < 8 || t.length > 200) return false
        if (t.count { it == '\n' } > 4) return false
        if (Regex("https?://|@").containsMatchIn(t)) return false
        val words = t.split(Regex("[\\s,]+")).filter { it.isNotBlank() }
        if (words.size < 2 || words.size > 22) return false
        // US / English style: a house number, then a street name ending in Street, Ave…
        if (Regex("^\\s*\\d{1,6}[A-Za-z]?\\s+(?:[NSEW]\\.?\\s+)?[\\p{L}0-9.'-]+(?:\\s+[\\p{L}0-9.'-]+){0,4}?\\s+", RegexOption.IGNORE_CASE).containsMatchIn(t) &&
            STREET.containsMatchIn(t)
        ) return true
        // City, ST 12345 (US state and ZIP).
        if (Regex("\\b[\\p{L} .'-]+,\\s*[A-Z]{2}\\s+\\d{5}(?:-\\d{4})?\\b").containsMatchIn(t) && t.any(Char::isLetter) && words.size >= 3) return true
        // Polish: "ul. Długa 5", "al. Jerozolimskie 100", "os. Tysiąclecia 12", "pl. Bankowy 1".
        if (Regex("(?:^|[\\s,])(?:ul|al|os|pl)\\.\\s*[\\p{Lu}][\\p{L}. -]+\\s\\d{1,4}[A-Za-z]?\\b").containsMatchIn(t)) return true
        if (Regex("(?:^|[\\s,])(?:ulica|aleja|osiedle|plac)\\s+[\\p{Lu}][\\p{L} -]+\\s\\d{1,4}").containsMatchIn(t)) return true
        // Polish / European postcode with a town: "00-590 Warszawa", "Hauptstraße 5, 10115 Berlin".
        if (Regex("\\b\\d{2}-\\d{3}\\s+[\\p{Lu}][\\p{L}-]+").containsMatchIn(t) && Regex("\\p{L}+\\s+\\d{1,4}[A-Za-z]?\\b").containsMatchIn(t)) return true
        if (Regex("\\b[\\p{L}-]*(?:stra(?:ß|ss)e|str\\.|weg|gasse|platz|allee)\\s+\\d{1,4}[a-z]?\\b", RegexOption.IGNORE_CASE).containsMatchIn(t)) return true
        return false
    }

    // ---- signs that something was just copied (from accessibility events) ----------------

    private val COPIED = Regex(
        "(?<![\\p{L}])(?:copied|skopiowano|kopiert|copi[ée]|copiad[oa]|copiat[oa]|gekopieerd|kopioitu|kopierad|kopieret|zkop[íi]rov[áa]no)(?![\\p{L}])" +
            "|clipboard|schowk|zwischenablage|presse-papiers|portapapeles|appunti",
        RegexOption.IGNORE_CASE,
    )
    private val NOT_A_COPY = Regex("pasted|wklei|eingef[üu]gt|coll[ée]|peg[óo]|pegad|incollat|access|dost[ęe]p|cleared|wyczyszcz", RegexOption.IGNORE_CASE)

    /** "Copied to clipboard", "Skopiowano do schowka"… (a toast or announcement). */
    fun looksCopied(text: String?): Boolean {
        val t = text?.trim() ?: return false
        if (t.isEmpty() || t.length > 120) return false
        return COPIED.containsMatchIn(t) && !NOT_A_COPY.containsMatchIn(t)
    }

    private val COPY_BUTTON = Regex(
        "^(?:copy|kopiuj|skopiuj|kopieren|copier|copiar|copia|kopioi|kopiera|kopi[ée]r)(?:\\s.{0,28})?$|^(?:link|text|adresse|code)\\s+kopieren$",
        RegexOption.IGNORE_CASE,
    )

    /** The "Copy" button in a text menu or share sheet ("Copy", "Copy link", "Kopiuj"). */
    fun isCopyButton(text: String?): Boolean {
        val t = text?.trim() ?: return false
        return t.length in 3..40 && COPY_BUTTON.matches(t)
    }
}

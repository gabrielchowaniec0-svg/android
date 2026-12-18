package com.kinetic.launcher.island

/**
 * Finds a one-time code ("Your verification code is 482913", "G-123456 is your Google
 * code", "Twój kod to 4821") in a piece of text. Plain Kotlin, so it's tested on a
 * computer (CodeFinderTest).
 *
 * It needs a code word (code, OTP, verification, kod…) somewhere in the text, and it
 * stays away from things that only look like codes: phone numbers, prices, dates,
 * times, years, order and tracking numbers, and the last digits of a card.
 */
internal object CodeFinder {

    /** [shown] is what the island shows ("G-123456"); [copy] is what goes on the clipboard ("123456"). */
    data class Found(val shown: String, val copy: String)

    /** Words that say "this message has a code in it", in several languages. */
    private val KEYWORDS = Regex(
        listOf(
            // English
            "code", "codes", "otp", "one[- ]?time", "verification", "verify", "verifying", "passcode", "password",
            "login", "log[- ]?in", "sign[- ]?in", "2fa", "two[- ]?factor", "2-step", "authentication", "authenticate",
            "auth", "pin", "is your", "tan",
            // Polish
            "kod", "kodu", "kodem", "has[łl]o", "jednorazow\\w*", "weryfikac\\w*", "weryfikuj\\w*", "logowani\\w*",
            "potwierdz\\w*", "potwierdź\\w*", "uwierzytel\\w*", "autoryzac\\w*", "autoryzuj\\w*", "zaloguj\\w*",
            // German, French, Spanish, Italian, Portuguese, Dutch, Finnish, Swedish
            "best[äa]tigung\\w*", "anmelde\\w*", "einmal\\w*", "sicherheitscode", "code de", "v[ée]rification",
            "c[óo]digo", "clave", "verificaci[óo]n", "codice", "verifica", "verifica[çc][ãa]o", "senha",
            "inlogcode", "verificatiecode", "koodi", "vahvistus\\w*",
        ).joinToString("|", prefix = "(?<![\\p{L}\\d])(?:", postfix = ")(?![\\p{L}\\d])"),
        RegexOption.IGNORE_CASE,
    )

    /** Words right before a number that mean it's NOT a code (order 12345, card ending in 1234…). */
    private val NOT_A_CODE_BEFORE = Regex(
        "(?:order|ord|ref|reference|invoice|account|acct|card|ending(?: in)?|ends? (?:in|with)|tracking|shipment|" +
            "parcel|package|flight|room|gate|seat|ticket|booking|zam[óo]wieni\\w*|nr|no|numer|konto|karta|karty|" +
            "przesy[łl]k\\w*|paczk\\w*|faktur\\w*|rachun\\w*|total|amount|kwota|price|cena|tel|phone|call|zadzwo\\w*|" +
            "telefon\\w*|from|od|ext|year|rok|roku|since|until|do|in|w|at|o|bis|vor|apt|suite|unit|po box|box|zip|kod pocztowy)" +
            "\\s*[:#.]?\\s*$",
        RegexOption.IGNORE_CASE,
    )

    /** A code word, then up to ~3 little words, then the number: the strongest sign. */
    private val RIGHT_AFTER_KEYWORD = Regex(
        "(?<![\\p{L}])(?:code|otp|passcode|password|pin|kod|kodu|has[łl]o|c[óo]digo|codice|koodi|senha|clave|tan)" +
            "[^\\p{L}\\d]{0,4}(?:[\\p{L}]+[^\\p{L}\\d]{1,3}){0,3}$",
        RegexOption.IGNORE_CASE,
    )

    private val PROMO = Regex(
        "promo|coupon|discount|voucher|gift ?card|% off|rabat\\w*|kupon\\w*|zni[żz]k\\w*|promocj\\w*|gutschein|rabattcode|cup[óo]n|descuento|r[ée]duction",
        RegexOption.IGNORE_CASE,
    )

    /** "code: ", "code is ", "kod to " straight before the number (nothing else in between). */
    private val STRICT_AFTER_KEYWORD = Regex(
        "(?<![\\p{L}])(?:code|otp|passcode|pin|kod|has[łl]o|c[óo]digo|codice|koodi)[^\\p{L}\\d]{0,3}(?:is|to|jest|ist|est|es|lautet|e)?[^\\p{L}\\d]{0,3}$",
        RegexOption.IGNORE_CASE,
    )

    private val CURRENCY_AFTER = Regex(
        "^\\s?(?:z[łl]|pln|usd|eur|gbp|chf|sek|nok|dkk|czk|huf|dollars?|euros?|z[łl]otych|%|kg|km|mi|miles|mph|ft|lb|lbs|" +
            "mb|gb|kb|mah|cal|kcal|points|pts|punkt\\w*|steps|krok\\w*)(?![\\p{L}])",
        RegexOption.IGNORE_CASE,
    )

    private val PHONE = Regex("(?<![\\d])(?:\\+\\d{1,3}[\\s.-]?)?(?:\\(\\d{2,4}\\)[\\s.-]?)?\\d{2,4}(?:[\\s.-]\\d{2,4}){2,4}")
    private val DATE = Regex("\\b\\d{1,4}[./-]\\d{1,2}[./-]\\d{1,4}\\b")
    private val TIME = Regex("\\b\\d{1,2}:\\d{2}(?::\\d{2})?\\b")

    /** Digit codes: 4–8 digits, or 3+3 / 4+4 split with a space or dash ("123 456", "1234-5678"). */
    private val DIGITS = Regex("(?<![\\p{L}\\d])(\\d{3}[ -]\\d{3}|\\d{4}[ -]\\d{4}|\\d{4,8})(?![\\p{L}\\d])")

    /** "G-123456", "FB-12345", "M-1234" (a short letter prefix the site already shows). */
    private val PREFIXED = Regex("(?<![\\p{L}\\d-])([A-Z]{1,3})-(\\d{4,8})(?![\\p{L}\\d])")

    /** Letters and digits mixed ("X7KQ2P"), only accepted straight after a code word. */
    private val MIXED = Regex("(?<![\\p{L}\\d])([A-Z0-9]{4,10})(?![\\p{L}\\d])")

    fun hasKeyword(text: String) = KEYWORDS.containsMatchIn(text)

    /** The most likely one-time code in [text], or null. */
    fun find(text: String?): Found? {
        if (text.isNullOrBlank() || text.length > 2000) return null
        if (!hasKeyword(text)) return null
        // Promo and discount codes aren't one-time sign-in codes.
        if (PROMO.containsMatchIn(text)) return null
        // Blank out things that only look like codes, keeping positions the same.
        val masked = StringBuilder(text)
        fun blank(r: IntRange) = r.forEach { masked.setCharAt(it, '~') }
        PHONE.findAll(text).forEach { m -> if (m.value.count(Char::isDigit) >= 9) blank(m.range) }
        DATE.findAll(text).forEach { blank(it.range) }
        TIME.findAll(text).forEach { blank(it.range) }
        val s = masked.toString()

        data class Cand(val found: Found, val score: Int, val at: Int)
        val cands = mutableListOf<Cand>()

        fun near(at: Int, end: Int): Int {
            var best = 0
            KEYWORDS.findAll(text).forEach { k ->
                val dist = if (k.range.last < at) at - k.range.last else if (k.range.first > end) k.range.first - end else 0
                val pts = when {
                    dist <= 25 -> 6
                    dist <= 60 -> 4
                    dist <= 140 -> 2
                    else -> 1
                }
                if (pts > best) best = pts
            }
            return best
        }

        fun rejected(start: Int, endExclusive: Int, value: String): Boolean {
            val before = s.substring(0, start)
            val after = s.substring(endExclusive)
            val prev = before.lastOrNull()
            val next = after.firstOrNull()
            // Prices and money: $1234, 1234 zł, 1,234 or 12.34
            if (prev != null && prev in "$€£¥₹#~/\\:+@" ) return true
            if (next != null && next in "~/\\@%°") return true
            if (Regex("[.,]\\d$").containsMatchIn(before) || Regex("^[.,]\\d").containsMatchIn(after)) return true
            if (CURRENCY_AFTER.containsMatchIn(after)) return true
            // "order 12345678", "card ending in 1234", "call 1234"…
            if (NOT_A_CODE_BEFORE.containsMatchIn(before.takeLast(24)) && !RIGHT_AFTER_KEYWORD.containsMatchIn(before.takeLast(40))) return true
            // A year (1950–2099) unless it comes right after "code".
            val digits = value.filter(Char::isDigit)
            if (digits.length == 4 && value.length == 4) {
                val n = digits.toInt()
                if (n in 1950..2099 && !STRICT_AFTER_KEYWORD.containsMatchIn(before.takeLast(24))) return true
            }
            return false
        }

        PREFIXED.findAll(s).forEach { m ->
            val r = m.range
            if (rejected(r.first, r.last + 1, m.value)) return@forEach
            cands += Cand(Found(m.value, m.groupValues[2]), 8 + near(r.first, r.last), r.first)
        }
        DIGITS.findAll(s).forEach { m ->
            val r = m.range
            // Part of an already-found "G-123456".
            if (r.first > 0 && s[r.first - 1] == '-' && r.first > 1 && s[r.first - 2].isLetter()) return@forEach
            if (rejected(r.first, r.last + 1, m.value)) return@forEach
            val digits = m.value.filter(Char::isDigit)
            val before = s.substring(0, r.first)
            var score = near(r.first, r.last)
            if (RIGHT_AFTER_KEYWORD.containsMatchIn(before.takeLast(40))) score += 6
            if (Regex("(?:is|jest|to|ist|est|es|[ée]:)\\s*$", RegexOption.IGNORE_CASE).containsMatchIn(before.takeLast(8))) score += 1
            if (Regex("^\\s*(?:is|jest|to|ist|est|es)\\s", RegexOption.IGNORE_CASE).containsMatchIn(s.substring(r.last + 1).take(6))) score += 2
            score += when (digits.length) {
                6 -> 3
                4, 5 -> 2
                8 -> 1
                else -> 1
            }
            cands += Cand(Found(digits, digits), score, r.first)
        }
        // Mixed letters + digits: only right after a code word ("code: X7KQ2P").
        MIXED.findAll(s).forEach { m ->
            val v = m.value
            if (!v.any(Char::isDigit) || !v.any(Char::isLetter) || v.all { it.isDigit() }) return@forEach
            val before = s.substring(0, m.range.first)
            if (!RIGHT_AFTER_KEYWORD.containsMatchIn(before.takeLast(30))) return@forEach
            // Looks like a flight number ("UA123"), not a code.
            if (Regex("^(?:[A-Z]{2}|[A-Z]\\d|\\d[A-Z])\\d{1,4}$").matches(v)) return@forEach
            cands += Cand(Found(v, v), 9, m.range.first)
        }
        if (cands.isEmpty()) return null
        val best = cands.maxWith(compareBy<Cand> { it.score }.thenBy { -it.at })
        // Only a weak hint (the code word is far away): not enough.
        if (best.score < 4) return null
        return best.found
    }

    /** True when the WHOLE of [text] is just a code ("482913", "123 456", "G-123456"). */
    fun bareCode(text: String?): Found? {
        val t = text?.trim() ?: return null
        Regex("^(\\d{3})[ -](\\d{3})$").matchEntire(t)?.let { return Found(t, it.groupValues[1] + it.groupValues[2]) }
        Regex("^\\d{4,8}$").matchEntire(t)?.let {
            val n = t.toInt()
            if (t.length == 4 && n in 1950..2099) return null
            return Found(t, t)
        }
        Regex("^[A-Z]{1,3}-(\\d{4,8})$").matchEntire(t)?.let { return Found(t, it.groupValues[1]) }
        return null
    }
}

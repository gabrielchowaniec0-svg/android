package com.kinetic.launcher.island

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** One-time codes in notifications: find the real ones, ignore look-alikes. */
class CodeFinderTest {
    private fun code(text: String) = CodeFinder.find(text)?.copy

    @Test
    fun commonEnglishMessages() {
        assertEquals("482913", code("Your verification code is 482913"))
        assertEquals("482913", code("482913 is your Instagram code. Don't share it."))
        assertEquals("4821", code("Your Uber code: 4821. Never share this code."))
        assertEquals("739201", code("Use 739201 to sign in to your Microsoft account."))
        assertEquals("55120", code("Your OTP is 55120. Valid for 10 minutes."))
        assertEquals("12345678", code("Your one-time passcode: 12345678"))
        assertEquals("907114", code("Amazon: Your 2FA code is 907114"))
        assertEquals("1234", code("Your PIN is 1234"))
    }

    @Test
    fun prefixedAndSplitCodes() {
        val g = CodeFinder.find("G-123456 is your Google verification code.")
        assertEquals("G-123456", g?.shown)
        assertEquals("123456", g?.copy)
        assertEquals("123456", code("Your code: 123 456"))
        assertEquals("123456", code("Login code 123-456"))
    }

    @Test
    fun lettersAndDigitsRightAfterTheWord() {
        assertEquals("X7KQ2P", code("Your verification code: X7KQ2P"))
    }

    @Test
    fun otherLanguages() {
        assertEquals("482913", code("Twój kod weryfikacyjny to 482913"))
        assertEquals("5531", code("Kod jednorazowy: 5531. Nie udostępniaj go nikomu."))
        assertEquals("880214", code("mBank: Kod do logowania: 880214"))
        assertEquals("301977", code("Ihr Bestätigungscode lautet 301977"))
        assertEquals("620441", code("Tu código de verificación es 620441"))
        assertEquals("118003", code("Votre code de vérification est 118003"))
    }

    @Test
    fun picksTheCodeNotThePhoneNumber() {
        assertEquals("482913", code("Your code is 482913. Questions? Call 1-800-555-1234."))
        assertEquals("771203", code("Kod: 771203. Infolinia +48 22 123 45 67"))
    }

    @Test
    fun picksTheCodeNotTheDateOrTime() {
        assertEquals("612390", code("Code 612390 expires at 10:45 on 12/18/2026"))
    }

    @Test
    fun ignoresMessagesWithoutACode() {
        assertNull(code("Your order 12345678 has shipped"))
        assertNull(code("Hey, want to grab lunch at 1230?"))
        assertNull(code("Payment of $1250 received"))
        assertNull(code("Your package 1Z999AA10123456784 is on the way"))
        assertNull(code(""))
        assertNull(code("Your password was changed on 12/05/2026"))
    }

    @Test
    fun ignoresLookAlikesEvenNearTheWordCode() {
        assertNull(code("Use promo code SAVE20 for 20% off orders over $1500"))
        assertNull(code("Card ending in 4321: verification needed, call us at 800-555-0199"))
        assertNull(code("Your code of conduct for 2026 is attached"))
        assertNull(code("Pay 2500 zł with your PIN"))
        assertNull(code("Your PIN for order #88231 changed"))
    }

    @Test
    fun bareCodes() {
        assertEquals("482913", CodeFinder.bareCode("482913")?.copy)
        assertEquals("123456", CodeFinder.bareCode("123 456")?.copy)
        assertEquals("123456", CodeFinder.bareCode("G-123456")?.copy)
        assertNull(CodeFinder.bareCode("2026"))
        assertNull(CodeFinder.bareCode("123"))
        assertNull(CodeFinder.bareCode("hello"))
    }
}

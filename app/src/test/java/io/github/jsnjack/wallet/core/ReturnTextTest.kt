package io.github.jsnjack.wallet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReturnTextTest {
    @Test
    fun `Amazon confirmation leaves deadline and carrier empty even with dates elsewhere in the inbox`() {
        val screenshot = ReturnScreenshot(listOf(
            line("Expected today", 290, 145, 485),
            line("Drop off at a DHL ServicePoint by 30 November 2026", 290, 201, 873),
            line("Amazon", 1100, 290, 1370),
            line("Your return request was accepted. We’ll issue a refund after receiving the items.", 1100, 500, 2170),
            line("View instructions", 1100, 650, 1440),
            line("Return code", 1500, 980, 1780),
        ), 2560)
        val facts = ReturnText.read(screenshot.around(ScreenshotBounds(1110, 844, 1460, 1190), emptyList())!!)!!
        assertEquals("Amazon", facts.shop)
        assertNull(facts.carrier)
        assertNull(facts.deadline)
        assertNull(facts.instructions)
    }

    @Test
    fun `Zalando finds DHL and the packing instruction in the open pane`() {
        val screenshot = ReturnScreenshot(listOf(
            line("Amazon", 315, 360, 540),
            line("Return by 29 November 2026", 315, 420, 820),
            line("Return to Zalando", 1080, 385, 1540),
            line("This is your DHL return code. Show it on your phone when you drop off", 1080, 449, 2310),
            line("the package. Remove or cover the old shipping label.", 1080, 500, 2210),
        ), 2560)
        val facts = ReturnText.read(screenshot.around(ScreenshotBounds(1530, 620, 1880, 970), emptyList())!!)!!
        assertEquals("Zalando", facts.shop)
        assertEquals("DHL", facts.carrier)
        assertNull(facts.deadline)
        assertTrue(facts.instructions!!.contains("old shipping label"))
        assertFalse(facts.instructions.contains("Amazon"))
    }

    @Test
    fun `picks the earlier of the handoff and code expiry including the cutoff time`() {
        val facts = ReturnText.read("""
            Return instructions
            Drop off at a DHL eCommerce ServicePoint by Friday, 4 December 2026 at 6:30 PM.
            Your QR code expires on December 4, 2026 at 8 PM.
            Return reference: EXAMPLE-42
            Item: Headphones
        """.trimIndent())!!
        assertEquals("DHL eCommerce", facts.carrier)
        assertEquals(DayTime.parse("2026-12-04T18:30"), facts.deadline)
        assertEquals("EXAMPLE-42", facts.reference)
        assertEquals("Headphones", facts.item)
    }

    @Test
    fun `reads Dutch deadlines across lines and leaves ambiguous dates and generic windows blank`() {
        val prefix = "Retourinstructies\nRetourneer je pakket uiterlijk\n"
        val precise = ReturnText.read(prefix + "18 december 2026 om 17:00")!!
        assertEquals(DayTime.parse("2026-12-18T17:00"), precise.deadline)
        assertNull(ReturnText.read(prefix + "04/12/2026")?.deadline)
        assertNull(ReturnText.read("Return instructions\nYour code is valid for 30 days\nOrder date: December 4, 2026")?.deadline)
    }

    @Test
    fun `keeps a deadline separate from the refund date on the same line`() {
        val facts = ReturnText.read("Return instructions\nReturn by 4 December 2026. Your refund starts on 2026-12-10.")!!
        assertEquals(DayTime.parse("2026-12-04"), facts.deadline)
        assertNull(ReturnText.read("Amazon\nShow this QR code to pick up your parcel."))
    }

    @Test
    fun `supplemental instructions add fields without replacing edits or the original code`() {
        val draft = CardDraft(
            name = "My return", code = "sample-qr", kind = CardKind.PARCEL_RETURN,
            expires = DayTime.parse("2026-12-04"), note = "Keep the items together.",
        )
        val screenshot = ReturnScreenshot(listOf(
            line("View instructions", 180, 90, 530),
            line("Drop off at a PostNL point by 18 December 2026.", 180, 170, 770),
            line("Return ID:EXAMPLE-78", 180, 245, 590),
        ), 1000)
        val filled = screenshot.instructions()!!.fill(draft) { "$it return" }
        assertEquals(draft.name, filled.name)
        assertEquals(draft.expires, filled.expires)
        assertEquals(draft.code, filled.code)
        assertTrue(filled.note.startsWith(draft.note + "\n"))
        assertTrue(filled.note.contains("Drop off at a PostNL point"))
        assertEquals("PostNL", ParcelReturns.carrier(filled.details))
        assertEquals("EXAMPLE-78", filled.details.first { it.label == "Return reference" }.value)
        assertEquals(filled, ReturnFacts(reference = "OTHER-42", instructions = "Different parcel").fill(filled) { "$it return" })
    }

    @Test
    fun `avoids assigning details when codes share a row in one pane`() {
        val screenshot = ReturnScreenshot(listOf(line("Select a return code for these parcels", 20, 50, 900)), 1000)
        val first = ScreenshotBounds(80, 110, 340, 370)
        val second = ScreenshotBounds(500, 110, 760, 370)
        assertNull(screenshot.around(first, listOf(second)))
        assertNotNull(screenshot.around(first, emptyList()))
    }

    @Test
    fun `recognizes a broken return heading and spaced letters from OCR`() {
        val facts = ReturnText.read("Zalando\nD H L\nReturn QR code\nRemove or cover the old shipping label.")!!
        assertTrue(facts.recognizedReturn)
        assertEquals("DHL", facts.carrier)
        assertTrue(facts.instructions!!.contains("old shipping label"))
    }

    @Test
    fun `preserves a partial screenshot suggestion through state restoration until its code changes`() {
        val text = "Carrier: Post NL\nReturn deadline: 9 December 2026"
        val facts = ReturnText.read(text, explicit = true)!!
        assertFalse(facts.recognizedReturn)
        assertEquals("PostNL", facts.carrier)
        val draft = CardDraft(code = "original", returnSuggestion = facts)
        val restored = DraftJson.decode(DraftJson.encode(listOf(draft))).single()
        assertEquals(facts, restored.returnSuggestion)
        val changedKind = restored.withKind(CardKind.PARCEL_RETURN)
        val filled = restored.returnSuggestion!!.fill(changedKind) { "$it return" }
        assertEquals(DayTime.parse("2026-12-09"), filled.expires)
        assertEquals("PostNL", ParcelReturns.carrier(filled.details))
        assertNull(restored.withCode("different").returnSuggestion)
    }

    private fun line(text: String, left: Int, top: Int, right: Int) = ScreenshotLine(text, ScreenshotBounds(left, top, right, top + 25))
}

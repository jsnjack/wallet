package io.github.jsnjack.wallet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CardTextTest {
    private fun card(code: String, vararg details: Detail) = Card(
        id = "t", name = "Museum", code = code, format = CodeFormat.QR, kind = CardKind.TICKET, color = 0, note = "",
        pinned = false, locked = false, createdAt = 0, updatedAt = 0, details = details.toList(),
    )

    @Test
    fun aShortNoteIsALabel() {
        assertEquals("Alex", CardText.noteLabel(" Alex ", CardKind.LOYALTY))
        assertEquals("x".repeat(24), CardText.noteLabel("x".repeat(24), CardKind.LOYALTY))
        assertNull(CardText.noteLabel("x".repeat(25), CardKind.LOYALTY))
        assertNull(CardText.noteLabel("Alex\nor Sam", CardKind.LOYALTY))
        assertNull(CardText.noteLabel("  ", CardKind.LOYALTY))
        assertNull(CardText.noteLabel("Ring the bell", CardKind.PARCEL_PICKUP))
    }

    @Test
    fun aLockedCardsNoteStaysOffItsTile() {
        assertEquals("Alex", CardText.tileNote("Alex", CardKind.LOYALTY, locked = false))
        assertNull(CardText.tileNote("Alex", CardKind.LOYALTY, locked = true))
    }

    @Test
    fun aReferenceReplacesOnlyACodeTooLongToRead() {
        val reference = Detail("Reference", "AB12CD34")
        assertEquals("AB12CD34", CardText.reference(card("x".repeat(86), Detail("Row", "8"), reference)))
        assertNull(CardText.reference(card("2620048511734", reference)))
        assertNull(CardText.reference(card("x".repeat(86), Detail("Row", "8"))))
    }
}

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
    fun aReferenceReplacesOnlyACodeTooLongToRead() {
        val reference = Detail("Reference", "AB12CD34")
        assertEquals("AB12CD34", CardText.reference(card("x".repeat(86), Detail("Row", "8"), reference)))
        assertNull(CardText.reference(card("2620048511734", reference)))
        assertNull(CardText.reference(card("x".repeat(86), Detail("Row", "8"))))
    }
}

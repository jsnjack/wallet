package io.github.jsnjack.wallet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.time.LocalDate

class ParcelTextTest {
    @Test
    fun amazonConfirmationWorksWithClippedLogoAndNeverUsesTheRefundWindow() {
        val text = """
            We’ve accepted your return request. Once we’ve received the items below, we’ll issue your refund.
            View instructions
            Check return and refund status
            Return summary
            Total estimated refund
            We'll issue your refund within 14 days. It may take up to 7 days to reach your account.
        """.trimIndent()

        assertEquals(ParcelFacts("Amazon", null, null, null), ParcelText.read(text))
    }

    @Test
    fun zalandoConfirmationReadsTheCarrierAndPackingInstructionsAcrossLines() {
        val text = """
            Return to Zalando
            This is your DHL return code. Show it on your
            phone when you drop off the package. Don't forget
            to remove or cover the old shipping label.
            Show code in account
            Package 1 of 1 (to Zalando)
        """.trimIndent()

        assertEquals(
            ParcelFacts("Zalando", "DHL", null, "Show the return code on your phone.\nRemove or cover the old shipping label.\nPackage 1 of 1."),
            ParcelText.read(text),
        )
    }

    @Test
    fun onlyAnExplicitCalendarDateSetsAnExpiry() {
        assertEquals(
            DayTime(LocalDate.of(2026, 12, 12)),
            ParcelText.read("Amazon return code. Drop off by\n12 December 2026. Return code valid until 2026-12-15.")?.deadline,
        )
        assertNull(ParcelText.read("Amazon return code. We'll refund you within 14 days.")?.deadline)
        assertNull(ParcelText.read("Amazon return code. Return by 31 February 2026.")?.deadline)
        assertNull(ParcelText.read("Amazon return code. Return by 12 December.")?.deadline)
    }

    @Test
    fun merchantAloneDoesNotTurnAnotherQrIntoAReturn() {
        assertNull(ParcelText.read("Zalando gift card. Scan the code at checkout."))
        assertNull(ParcelText.read("Amazon parcel arriving tomorrow. DHL tracking code."))
        assertNotNull(ParcelText.read("Your DHL return code. Show it on your phone."))
    }

    @Test
    fun conflictingCarrierMentionsLeaveTheCarrierForTheUser() {
        assertNull(ParcelText.read("Return to Zalando. DHL return code. PostNL return code.")?.carrier)
    }

    @Test
    fun recognizedTextDoesNotReplaceUserEnteredFields() {
        val draft = CardDraft(
            name = "Boots",
            code = "demo-return",
            kind = CardKind.PARCEL_RETURN,
            expires = DayTime(LocalDate.of(2026, 12, 10)),
            details = listOf(Detail(Parcels.CARRIER, "PostNL")),
            note = "Pack separately",
        )
        val text = ParcelFacts("Zalando", "DHL", DayTime(LocalDate.of(2026, 12, 11)), "Show the code")
        assertEquals(draft, text.fill(draft) { "$it return" })
    }
}

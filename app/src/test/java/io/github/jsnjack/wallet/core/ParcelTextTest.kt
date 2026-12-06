package io.github.jsnjack.wallet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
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
        assertEquals(draft, text.fill(draft))
    }

    private val today = LocalDate.of(2026, 12, 6)

    @Test
    fun postnlPickupEmailFillsShopCarrierPlaceDateCodeAndId() {
        val text = """
            PostNL
            Je pakket van Zalando ligt klaar bij Primera
            Centrum, Kerkstraat 12, 3511 AB Utrecht.
            Ophalen vóór vrijdag 11 december.
            Neem een geldig identiteitsbewijs mee.
            Afhaalcode: 482913
        """.trimIndent()

        assertEquals(
            ParcelFacts(
                shop = "Zalando",
                carrier = "PostNL",
                deadline = DayTime(LocalDate.of(2026, 12, 11)),
                instructions = "Bring your ID.",
                pickup = true,
                pickupPoint = "Primera Centrum, Kerkstraat 12, 3511 AB Utrecht",
                pin = "482913",
            ),
            ParcelText.read(text, today = today),
        )
    }

    @Test
    fun amazonLockerEmailIsAPickupWithTheLockerAsCarrier() {
        val text = """
            amazon
            Your package is ready for pickup at Amazon Locker - Lisa
            Stationsplein 1, 3511 ED Utrecht
            Pick up by Friday, December 11
            Your pickup code is 123 456
        """.trimIndent()

        val facts = ParcelText.read(text, today = today)!!
        assertTrue(facts.pickup)
        assertEquals("Amazon", facts.shop)
        assertEquals("Amazon Locker", facts.carrier)
        assertEquals("Amazon Locker - Lisa Stationsplein 1, 3511 ED Utrecht", facts.pickupPoint)
        assertEquals(DayTime(LocalDate.of(2026, 12, 11)), facts.deadline)
        assertEquals("123456", facts.pin)
    }

    @Test
    fun anAddressBlockUnderALabelJoinsWithCommasAndStopsAtThePostcode() {
        val text = """
            Your DHL parcel is ready for collection.
            Collection point
            AH to go Centraal
            Stationsplein 10
            3511 ED Utrecht
            Opening hours
            Mon - Fri 07:00 - 22:00
            Available until 15-12-2026
        """.trimIndent()

        val facts = ParcelText.read(text, today = today)!!
        assertEquals("DHL", facts.carrier)
        assertEquals("AH to go Centraal, Stationsplein 10, 3511 ED Utrecht", facts.pickupPoint)
        assertEquals(DayTime(LocalDate.of(2026, 12, 15)), facts.deadline)
        assertNull(facts.pin)
    }

    @Test
    fun aPickupDateWithoutAYearIsTheNearestOneAndOnlyIfItIsClose() {
        val newYear = LocalDate.of(2026, 12, 28)
        assertEquals(
            DayTime(LocalDate.of(2027, 1, 3)),
            ParcelText.read("PostNL: je pakket ligt klaar. Ophalen vóór 3 januari.", today = newYear)?.deadline,
        )
        assertNull(ParcelText.read("PostNL: je pakket ligt klaar. Uiterlijk 11 december.", today = LocalDate.of(2026, 6, 1))?.deadline)
        assertNull(ParcelText.read("PostNL: je pakket ligt klaar. Ophalen vóór 31 februari.", today = today)?.deadline)
    }

    @Test
    fun returnWordingWinsOverPickupWording() {
        val facts = ParcelText.read("Your DHL return code. Show it on your phone. Pick up the box from the hallway.", today = today)
        assertFalse(facts!!.pickup)
        assertEquals("DHL", facts.carrier)
    }

    @Test
    fun pickupWordingAloneIsNotEnoughAndPaymentWordsAreNotACode() {
        assertNull(ParcelText.read("Your order is ready for pickup.", today = today))
        val facts = ParcelText.read("Je pakket ligt klaar bij de PostNL-punt. Betaal met pin of contant.", today = today)!!
        assertEquals("PostNL", facts.carrier)
        assertNull(facts.pin)
        // "pick-ups" is not UPS.
        assertNull(ParcelText.read("Pick-ups are ready for collection at the depot.", today = today)?.carrier)
    }

    @Test
    fun aPickupCodeThatRepeatsTheQrCodeIsNotStoredTwice() {
        val draft = CardDraft(code = "482913", kind = CardKind.PARCEL_PICKUP)
        val facts = ParcelFacts(null, "PostNL", null, null, pickup = true, pickupPoint = "Primera", pin = "482913")
        val filled = facts.fill(draft)
        assertEquals("", filled.pin)
        assertEquals("Primera", Parcels.pickupPoint(filled.details))
        assertEquals("Elsewhere", Parcels.pickupPoint(facts.fill(draft.copy(details = Parcels.withPickupPoint(emptyList(), "Elsewhere"))).details))
    }
}

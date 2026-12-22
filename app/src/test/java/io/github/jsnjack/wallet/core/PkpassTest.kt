package io.github.jsnjack.wallet.core

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PkpassTest {
    private val today = LocalDate.of(2026, 11, 19)

    private fun pkpass(json: String, vararg translations: Pair<String, String>): ByteArray {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { zip ->
            zip.putNextEntry(ZipEntry("icon.png"))
            zip.write(byteArrayOf(1, 2, 3))
            zip.putNextEntry(ZipEntry("pass.json"))
            zip.write(json.encodeToByteArray())
            translations.forEach { (language, strings) ->
                zip.putNextEntry(ZipEntry("$language.lproj/pass.strings"))
                zip.write(strings.encodeToByteArray())
            }
        }
        return out.toByteArray()
    }

    // SYNTH: shaped like a museum's timed ticket: translated, with its date only in a field.
    private val museumJson = """{"formatVersion":1,"organizationName":"Example Museum","voided":false,
        "barcodes":[{"format":"PKBarcodeFormatQR","message":"!1|${"Ab3".repeat(28)}","altText":"AB12CD34","messageEncoding":"iso-8859-1"}],
        "locations":[{"latitude":52.0917,"longitude":5.1131}],
        "eventTicket":{"headerFields":[{"key":"tickets","label":"tickets_label","value":"tickets_value"}],
        "primaryFields":[{"key":"product","label":"product_label","value":"product_value"}],
        "secondaryFields":[{"key":"name","label":"name_label","value":"A. Visitor"},{"key":"order_date","label":"Ordered","value":"2026-11-01T09:00:00+01:00"}],
        "auxiliaryFields":[{"key":"date_time","label":"date_time_label","value":"2026-12-26T10:40:00+01:00","ignoresTimeZone":true}]}}"""
    private val english = "en" to """"date_time_label" = "DATE TIME"; "tickets_label" = "TICKETS"; "tickets_value" = "2 Adults";
        "product_label" = "PRODUCT"; "product_value" = "Museum entry"; "name_label" = "NAME";"""
    private val dutch = "nl" to """"tickets_label" = "TICKETS"; "tickets_value" = "2 Volwassenen"; "product_label" = "PRODUCT";
        "product_value" = "Museumbezoek"; "name_label" = "NAAM";"""

    @Test
    fun aTranslatedTicketShowsItsWordsAndTakesItsDateFromAField() {
        val draft = Pkpass.read(pkpass(museumJson, dutch, english), today, 0, ZoneId.of("Asia/Tokyo"), listOf("en-GB", "nl-NL"))
        assertEquals(DayTime(LocalDate.of(2026, 12, 26), LocalTime.of(10, 40)), draft.event)
        assertEquals(
            listOf(
                Detail("PRODUCT", "Museum entry"), Detail("TICKETS", "2 Adults"), Detail("NAME", "A. Visitor"),
                Detail("Ordered", "2026-11-01 09:00"), Detail("Reference", "AB12CD34"), Detail("Location", "52.09170, 5.11310"),
            ),
            draft.details,
        )
    }

    @Test
    fun theTranslationFollowsThePhoneThenEnglish() {
        fun product(vararg languages: String) =
            Pkpass.read(pkpass(museumJson, dutch, english), today, 0, ZoneOffset.UTC, languages.toList()).details.first().value
        assertEquals("Museumbezoek", product("nl-BE", "en-GB"))
        assertEquals("Museum entry", product("fr-FR"))
        assertEquals("Museumbezoek", Pkpass.read(pkpass(museumJson, dutch), today, 0, ZoneOffset.UTC, listOf("fr-FR")).details.first().value)
    }

    @Test
    fun aTicketsOwnDateWinsOverAField() {
        fun event(dates: String) = Pkpass.read(pkpass(museumJson.replaceFirst("{", "{$dates,")), today, 0, ZoneOffset.UTC).event
        val evening = DayTime(LocalDate.of(2026, 12, 27), LocalTime.of(20, 0))
        assertEquals(evening, event(""""relevantDate":"2026-12-27T20:00:00+01:00""""))
        assertEquals(evening, event(""""relevantDates":[{"startDate":"2026-12-27T20:00:00+01:00","endDate":"2026-12-27T23:00:00+01:00"}]"""))
        assertEquals(evening, event(""""semantics":{"eventStartDate":"2026-12-27T20:00:00+01:00"}"""))
    }

    @Test
    fun anOrderOrValidityDateIsNotTheEvent() {
        val draft = Pkpass.read(
            pkpass(
                """{"organizationName":"Venue","barcodes":[{"format":"PKBarcodeFormatQR","message":"T-1"}],"eventTicket":{"primaryFields":[
                {"key":"a","label":"Order date","value":"2026-11-01T09:00:00+01:00"},{"key":"valid_until","label":"Until","value":"2026-12-31"}]}}""",
            ),
            today, 0, ZoneOffset.UTC,
        )
        assertNull(draft.event)
        assertEquals(2, draft.details.size)
    }

    @Test
    fun textUnderTheCodeIsAReferenceOnlyWhenItAddsANumber() {
        fun details(altText: String) = Pkpass.read(
            pkpass("""{"organizationName":"Shop","barcodes":[{"format":"PKBarcodeFormatQR","message":"26200485","altText":"$altText"}],"storeCard":{}}"""),
            today, 0, ZoneOffset.UTC,
        ).details
        assertEquals(listOf(Detail("Reference", "AB12CD34")), details("AB12CD34"))
        assertEquals(emptyList<Detail>(), details("2620 0485"))
        assertEquals(emptyList<Detail>(), details("Scan at the entrance"))
    }

    @Test
    fun aBrokenTranslationStillImportsThePass() {
        val whole = pkpass(museumJson, english)
        // Cut inside the translation, after a complete pass.json.
        val cut = whole.copyOf(whole.toString(Charsets.ISO_8859_1).indexOf("en.lproj/pass.strings") + 40)
        assertEquals("Example Museum", Pkpass.read(cut, today, 0, ZoneOffset.UTC).name)
    }

    @Test
    fun storeCardBecomesLoyaltyCard() {
        // SYNTH: shaped like a supermarket loyalty pass.
        val draft = Pkpass.read(
            pkpass(
                """{"formatVersion":1,"organizationName":"Example Market","logoText":"Market Bonus",
                "backgroundColor":"rgb(0, 160, 226)","barcodes":[{"format":"PKBarcodeFormatCode128","message":"2620048511734",
                "messageEncoding":"iso-8859-1"}],"storeCard":{"primaryFields":[{"key":"points","label":"Points","value":120}]}}""",
            ),
            today, 0, ZoneOffset.UTC,
        )
        assertEquals("Market Bonus", draft.name)
        assertEquals(CardKind.LOYALTY, draft.kind)
        assertEquals(CodeFormat.CODE_128, draft.format)
        assertEquals("2620048511734", draft.code)
        assertEquals(0xFF00A0E2.toInt(), draft.color)
        assertEquals(listOf(Detail("Points", "120")), draft.details)
        assertNull(draft.problem())
    }

    @Test
    fun aPassLocationBecomesCoordinatesForTheMap() {
        // SYNTH: an event ticket with the venue's location.
        val draft = Pkpass.read(
            pkpass(
                """{"formatVersion":1,"organizationName":"Venue","barcodes":[{"format":"PKBarcodeFormatQR","message":"T-1",
                "messageEncoding":"iso-8859-1"}],"locations":[{"latitude":52.0917,"longitude":5.1131}],"eventTicket":{}}""",
            ),
            today, 0, ZoneOffset.UTC,
        )
        assertEquals(Detail("Location", "52.09170, 5.11310"), draft.details.last())
    }

    @Test
    fun boardingPassUsesTheBcbpBarcode() {
        val draft = Pkpass.read(
            pkpass(
                """{"description":"Boarding pass","relevantDate":"2026-11-20T07:05+01:00",
                "barcode":{"format":"PKBarcodeFormatAztec","message":"${BcbpTest.ONE_LEG}"},
                "boardingPass":{"transitType":"PKTransitTypeAir","auxiliaryFields":[{"key":"gate","label":"Gate","value":"D7"}]}}""",
            ),
            today, 0, ZoneOffset.UTC,
        )
        assertEquals(CardKind.BOARDING_PASS, draft.kind)
        assertEquals("KL 1691", draft.name)
        assertEquals(DayTime(LocalDate.of(2026, 11, 20), LocalTime.of(7, 5)), draft.event)
        assertEquals("LIS", draft.flight?.to)
        assertEquals(listOf(Detail("Gate", "D7")), draft.details)
    }

    @Test
    fun voidedCouponIsAlreadyUsedAndKeepsItsExpiry() {
        val draft = Pkpass.read(
            pkpass(
                """{"organizationName":"Shop","voided":true,"expirationDate":"2026-12-31T23:59:00Z",
                "barcodes":[{"format":"PKBarcodeFormatQR","message":"COUPON-1"}],"coupon":{}}""",
            ),
            today, 42, ZoneOffset.UTC,
        )
        assertEquals(CardKind.VOUCHER, draft.kind)
        assertEquals(42L, draft.usedAt)
        assertEquals(LocalDate.of(2026, 12, 31), draft.expires?.date)
    }

    @Test(expected = IOException::class)
    fun passWithoutDrawableBarcodeIsRejected() {
        Pkpass.read(pkpass("""{"organizationName":"Shop","generic":{}}"""), today, 0, ZoneOffset.UTC)
    }

    @Test(expected = IOException::class)
    fun zipWithoutPassJsonIsRejected() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out).use { it.putNextEntry(ZipEntry("other.txt")); it.write(1) }
        Pkpass.read(out.toByteArray(), today, 0, ZoneOffset.UTC)
    }

    @Test(expected = IOException::class)
    fun zipWithLatin1FileNameIsRejectedAsUnreadable() {
        val out = ByteArrayOutputStream()
        ZipOutputStream(out, Charsets.ISO_8859_1).use { it.putNextEntry(ZipEntry("café.txt")); it.write(1) }
        Pkpass.read(out.toByteArray(), today, 0, ZoneOffset.UTC)
    }

    @Test
    fun utcDatesAreReadInThePhonesZoneAndOtherOffsetsKeepTheirClock() {
        val amsterdam = ZoneId.of("Europe/Amsterdam")
        // A show at 00:30 on 21 Nov in Amsterdam, written in UTC: not 23:30 on the 20th.
        assertEquals(DayTime(LocalDate.of(2026, 11, 21), LocalTime.of(0, 30)), Pkpass.dayTime("2026-11-20T23:30:00Z", amsterdam))
        // A venue's own offset keeps the time printed on the ticket, wherever the phone is.
        assertEquals(DayTime(LocalDate.of(2026, 11, 20), LocalTime.of(19, 30)), Pkpass.dayTime("2026-11-20T19:30:00-05:00", amsterdam))
    }

    @Test
    fun recognisesZipHeaderAndColours() {
        assertTrue(Pkpass.looksLikePkpass(pkpass("{}")))
        assertFalse(Pkpass.looksLikePkpass("%PDF-1.7".encodeToByteArray()))
        assertEquals(0xFF0B1F3A.toInt(), Pkpass.color("#0B1F3A"))
        assertNull(Pkpass.color("blue"))
    }
}

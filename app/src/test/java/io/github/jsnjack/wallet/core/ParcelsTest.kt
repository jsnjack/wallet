package io.github.jsnjack.wallet.core

import com.google.zxing.qrcode.decoder.Decoder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneOffset

class ParcelsTest {
    private val now = LocalDate.of(2026, 12, 4).atTime(10, 0)
    private val deadline = DayTime(now.toLocalDate().plusDays(1))
    private val agenda = Agenda(ZoneOffset.UTC)
    private val draft = CardDraft(
        name = "Zalando · Running shoes",
        code = "  0123-4567  ",
        format = CodeFormat.QR,
        formatChosen = true,
        kind = CardKind.PARCEL_RETURN,
    )

    @Test
    fun `orders the Drop-offs row by cutoff then shows undated returns`() {
        val saved = draft.toCard("return", 1)
        val undated = saved.copy(id = "undated")
        val dayOnly = saved.copy(id = "end-of-day", expires = deadline)
        val cutoff = saved.copy(id = "earlier", expires = DayTime(deadline.date, LocalTime.of(17, 0)))
        val voucher = cutoff.copy(id = "voucher", kind = CardKind.VOUCHER)
        assertEquals(listOf(cutoff, dayOnly, undated), Parcels.pending(listOf(undated, voucher, dayOnly, cutoff)))
    }

    @Test
    fun `keeps the original contents and format when saving and drawing the code`() {
        val edited = draft.withCode(draft.code)
        val saved = edited.toCard("return", 1)
        assertEquals(draft.code, saved.code)
        assertEquals(CodeFormat.QR, saved.format)
        assertEquals(draft.code, Decoder().decode(CodeMatrix.encode(saved.code, saved.format)).text)
    }

    @Test
    fun `does not inherit a ticket's inferred deadline or details when chosen as a return`() {
        val ticket = draft.copy(
            kind = CardKind.TICKET,
            event = DayTime(now.toLocalDate()),
            expires = deadline,
            details = listOf(Detail("Seat", "4")),
            altFormat = CodeFormat.CODE_128,
            usedAt = 1,
        )
        val saved = ticket.withKind(CardKind.PARCEL_RETURN).toCard("return", 1)
        assertEquals(CardKind.PARCEL_RETURN, saved.kind)
        assertEquals(draft.code, saved.code)
        assertNull(saved.event)
        assertNull(saved.expires)
        assertNull(saved.altFormat)
        assertNull(saved.usedAt)
        assertTrue(saved.details.isEmpty())
    }

    @Test
    fun `keeps the carrier and drop-off time through draft restoration and export`() {
        val note = Detail("Box", "2")
        val details = Parcels.withCarrier(listOf(note, Detail("carrier", "PostNL")), "DHL eCommerce")
        val original = draft.copy(details = details, expires = deadline, usedAt = 2L)
        val restored = DraftJson.decode(DraftJson.encode(listOf(original))).single()
        val saved = restored.toCard("return", 1)
        val imported = CardJson.decodeExport(CardJson.encodeExport(listOf(saved), 3)).single()
        assertEquals(original, restored)
        assertEquals(saved, imported)
        assertEquals("DHL eCommerce", Parcels.carrier(imported.details))
        assertEquals(listOf(note), Parcels.withCarrier(imported.details, ""))
    }

    @Test
    fun `finds the same archived code without matching another parcel or format`() {
        val archived = draft.copy(usedAt = 0).toCard("archived", 1)
        val candidate = draft.toCard("candidate", 1)
        val differentCode = candidate.copy(id = "other", code = "another code")
        val differentFormat = candidate.copy(id = "barcode", format = CodeFormat.CODE_128)
        val deleted = candidate.tombstone(2)
        assertEquals(archived, Parcels.matching(listOf(differentCode, differentFormat, deleted, archived), candidate))
        assertNull(Parcels.matching(listOf(candidate, differentCode, differentFormat, deleted), candidate))
        assertEquals(listOf(candidate, differentCode), CardGroups.collapse(listOf(candidate, differentCode)))
    }

    @Test
    fun `searches the carrier and keeps returns out of automatic quick access`() {
        val saved = draft.copy(pinned = true, details = Parcels.withCarrier(emptyList(), "DHL eCommerce")).toCard("return", 1)
        val voucher = saved.copy(id = "voucher", kind = CardKind.VOUCHER)
        assertTrue(CardList.matches(saved, "dhl"))
        assertFalse(CardList.matches(voucher, "dhl"))
        assertEquals(listOf(voucher), CardList.quickAccess(listOf(saved, voucher), mapOf(saved.id to Usage(8, 2)), 3))
    }

    @Test
    fun `lists pickups with returns and keeps them out of quick access`() {
        val pickup = draft.copy(kind = CardKind.PARCEL_PICKUP, expires = deadline, details = Parcels.withPickupPoint(emptyList(), "Primera Centrum"))
            .toCard("pickup", 1)
        val undatedReturn = draft.toCard("return", 2)
        assertEquals(listOf(pickup, undatedReturn), Parcels.pending(listOf(undatedReturn, pickup)))
        assertTrue(CardList.matches(pickup, "primera"))
        assertTrue(CardList.quickAccess(listOf(pickup), mapOf(pickup.id to Usage(5, 1)), 3).isEmpty())
        assertNull(Parcels.matching(listOf(undatedReturn), pickup.copy(id = "same code")))
    }

    @Test
    fun `estimates a pickup date from the carrier and leaves a return undated`() {
        val today = LocalDate.of(2026, 12, 6)
        assertEquals(DayTime(today.plusDays(3)), Parcels.estimatedPickupBy("Amazon Locker", today))
        assertEquals(DayTime(today.plusDays(7)), Parcels.estimatedPickupBy("PostNL", today))
        assertEquals(DayTime(today.plusDays(9)), Parcels.estimatedPickupBy("DHL eCommerce", today))
        assertEquals(DayTime(today.plusDays(14)), Parcels.estimatedPickupBy("Vinted Go", today))
        assertEquals(DayTime(today.plusDays(7)), Parcels.estimatedPickupBy(null, today))

        val name = { kind: CardKind, source: String? -> "${source ?: "?"} ${kind.name}" }
        assertEquals(
            ParcelGuess("Zalando PARCEL_PICKUP", DayTime(today.plusDays(7))),
            Parcels.guess(CardKind.PARCEL_PICKUP, "Zalando", "PostNL", null, today, name),
        )
        assertEquals(DayTime(today), Parcels.guess(CardKind.PARCEL_PICKUP, null, "PostNL", DayTime(today), today, name).expires)
        assertEquals(ParcelGuess("DHL PARCEL_RETURN", null), Parcels.guess(CardKind.PARCEL_RETURN, null, "DHL", null, today, name))
        assertEquals(ParcelGuess(), Parcels.guess(CardKind.LOYALTY, "Zalando", null, null, today, name))
    }

    @Test
    fun `a better guess replaces only what the user has not changed`() {
        val first = ParcelGuess("Parcel", DayTime(LocalDate.of(2026, 12, 13)))
        val better = ParcelGuess("Zalando parcel", DayTime(LocalDate.of(2026, 12, 11)))
        val guessed = CardDraft(code = "x", kind = CardKind.PARCEL_PICKUP).withGuess(ParcelGuess(), first)
        assertEquals("Parcel", guessed.name)
        assertEquals(better.expires, guessed.withGuess(first, better).expires)
        assertEquals("Zalando parcel", guessed.withGuess(first, better).name)

        val typed = guessed.copy(name = "Shoes", expires = null)
        assertEquals(typed, typed.withGuess(first, better))
        // Leaving parcels drops the guesses that would archive a loyalty card.
        assertEquals(CardDraft(code = "x", kind = CardKind.PARCEL_PICKUP), guessed.withGuess(first, ParcelGuess()))
    }

    @Test
    fun `switching between pick up and drop off keeps everything filled in`() {
        val pickup = draft.copy(
            kind = CardKind.PARCEL_PICKUP,
            expires = deadline,
            pin = "4821",
            details = Parcels.withCarrier(Parcels.withPickupPoint(emptyList(), "Primera"), "PostNL"),
        )
        assertEquals(pickup.copy(kind = CardKind.PARCEL_RETURN), pickup.withKind(CardKind.PARCEL_RETURN))
        assertEquals(pickup, pickup.withKind(CardKind.PARCEL_RETURN).withKind(CardKind.PARCEL_PICKUP))
        val fromTicket = draft.copy(kind = CardKind.TICKET, pin = "1", event = DayTime(now.toLocalDate())).withKind(CardKind.PARCEL_PICKUP)
        assertEquals("", fromTicket.pin)
        assertNull(fromTicket.event)
    }

    @Test
    fun `surfaces the deadline and archives after drop-off or the end of the last day`() {
        val saved = draft.copy(expires = deadline).toCard("return", 1)
        assertEquals(listOf(saved), agenda.remindersDue(listOf(saved), now))
        assertEquals(listOf(saved), agenda.upNext(listOf(saved), now).map { it.card })
        assertFalse(agenda.isArchived(saved, deadline.date.atTime(LocalTime.MAX)))
        assertEquals(deadline.end, agenda.archivedAt(saved, deadline.end))

        val droppedOff = saved.copy(usedAt = now.toInstant(ZoneOffset.UTC).toEpochMilli())
        assertEquals(now, agenda.archivedAt(droppedOff, now))
        assertTrue(agenda.remindersDue(listOf(droppedOff), now).isEmpty())
        assertTrue(agenda.upNext(listOf(droppedOff), now).isEmpty())
        assertFalse(agenda.isArchived(droppedOff.copy(usedAt = null), now))
        assertFalse(agenda.isArchived(saved.copy(expires = null), deadline.end.plusDays(30)))
    }
}

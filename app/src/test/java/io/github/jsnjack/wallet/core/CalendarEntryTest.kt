package io.github.jsnjack.wallet.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class CalendarEntryTest {
    private val zone = ZoneId.of("Europe/Amsterdam")
    private val date = LocalDate.of(2026, 12, 25)

    private fun card(kind: CardKind, event: DayTime?) = Card(
        id = "1", name = "Concert", code = "secret", format = CodeFormat.QR, kind = kind, color = 0, note = "", pinned = false,
        locked = false, createdAt = 0, updatedAt = 0, event = event, details = listOf(Detail("Venue", "Paradiso")),
    )

    @Test
    fun aTimeIsTakenInThePhonesZone() {
        val entry = CalendarEntry.of(card(CardKind.TICKET, DayTime(date, LocalTime.of(20, 30))), zone)
        assertEquals(CalendarEntry("Concert", Instant.parse("2026-12-25T19:30:00Z").toEpochMilli(), false, "Paradiso"), entry)
    }

    @Test
    fun aDateAloneIsAnAllDayEventAtMidnightUtc() {
        val entry = CalendarEntry.of(card(CardKind.TICKET, DayTime(date)), zone)
        assertEquals(Instant.parse("2026-12-25T00:00:00Z").toEpochMilli(), entry?.begin)
        assertEquals(true, entry?.allDay)
    }

    @Test
    fun onlyDatedTicketsHaveOne() {
        assertNull(CalendarEntry.of(card(CardKind.TICKET, null), zone))
        assertNull(CalendarEntry.of(card(CardKind.VOUCHER, DayTime(date)), zone))
    }
}

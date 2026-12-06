package io.github.jsnjack.wallet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

class ParcelRemindersTest {
    private val zone = ZoneId.of("Europe/Amsterdam")
    private val firstDay = LocalDate.of(2026, 12, 1)
    private val parcel = CardDraft(name = "Shoes", code = "return", kind = CardKind.PARCEL_RETURN)
        .toCard("return", firstDay.atTime(16, 0).atZone(zone).toInstant().toEpochMilli())

    private fun schedule(day: Long, hour: Int = 9) = ParcelReminders(firstDay.plusDays(day).atTime(hour, 0), zone)

    @Test
    fun `reminds on days three six and nine in local time even without a cutoff`() {
        assertEquals(firstDay.plusDays(3).atTime(9, 0), schedule(0, 16).next(parcel, muted = false))
        assertNull(schedule(3, 8).due(parcel, false, 0, emptySet()))
        assertEquals(ParcelReminders.Due(repeatAge = 3), schedule(3).due(parcel, false, 0, emptySet()))
        assertEquals(ParcelReminders.Due(repeatAge = 6), schedule(6, 14).due(parcel, false, 3, emptySet()))
        assertEquals(ParcelReminders.Due(repeatAge = 9), schedule(9).due(parcel, false, 6, emptySet()))
    }

    @Test
    fun `missed days and worker retries do not post old alerts`() {
        assertNull(schedule(4).due(parcel, false, 0, emptySet()))
        assertEquals(firstDay.plusDays(6).atTime(9, 0), schedule(4).next(parcel, muted = false))
        assertNull(schedule(6, 13).due(parcel, false, 6, emptySet()))
        assertNull(schedule(3, 13).due(parcel, false, 6, emptySet()))
    }

    @Test
    fun `the label age uses its save date and ignores changes to the card`() {
        assertEquals(0, schedule(0, 16).ageDays(parcel))
        assertEquals(1, schedule(1, 0).ageDays(parcel))
        assertEquals(3, schedule(3).ageDays(parcel.copy(name = "Different title", updatedAt = Long.MAX_VALUE)))
    }

    @Test
    fun `a pickup reminds every morning and knows its last day`() {
        val pickup = parcel.copy(id = "pickup", kind = CardKind.PARCEL_PICKUP, expires = DayTime(firstDay.plusDays(3)))
        assertEquals(firstDay.plusDays(1).atTime(9, 0), schedule(0, 16).next(pickup, muted = false))
        assertEquals(ParcelReminders.Due(repeatAge = 1), schedule(1).due(pickup, false, 0, emptySet()))
        assertEquals(ParcelReminders.Due(repeatAge = 2, deadlineKey = "pickup@${firstDay.plusDays(3)}"), schedule(2).due(pickup, false, 1, emptySet()))
        assertEquals(ParcelReminders.Due(repeatAge = 3), schedule(3).due(pickup, false, 2, emptySet()))
        assertTrue(schedule(3).lastDay(pickup))
        assertFalse(schedule(3).lastDay(parcel.copy(expires = pickup.expires)))
        // After the last day it is archived, so nothing more is scheduled.
        assertNull(schedule(3, 10).next(pickup, muted = false))
        assertNull(schedule(1).due(pickup, true, 0, emptySet()))
    }

    @Test
    fun `a clock change does not shift the scheduled morning`() {
        val saved = LocalDate.of(2026, 3, 27).atTime(16, 0)
        val card = parcel.copy(createdAt = saved.atZone(zone).toInstant().toEpochMilli())
        val clock = ParcelReminders(saved, zone)
        assertEquals(LocalDate.of(2026, 3, 30).atTime(9, 0), clock.next(card, muted = false))
    }

    @Test
    fun `a deadline on the next day takes priority over a repeat`() {
        val dated = parcel.copy(expires = DayTime(firstDay.plusDays(4)))
        val key = ParcelReminders.deadlineKey(dated)
        assertEquals(ParcelReminders.Due(repeatAge = 3, deadlineKey = key), schedule(3).due(dated, false, 0, emptySet()))
        assertNull(schedule(3, 14).due(dated, false, 0, setOf(requireNotNull(key))))
        assertEquals(ParcelReminders.Due(deadlineKey = key), schedule(3).due(dated, true, 0, emptySet()))
    }

    @Test
    fun `drop-off deletion and expiry prevent delivery`() {
        val clock = schedule(3)
        val cutoff = parcel.copy(expires = DayTime(firstDay.plusDays(3), LocalTime.of(9, 0)))
        assertNull(schedule(3, 8).next(cutoff, muted = false))
        for (closed in listOf(cutoff, parcel.copy(usedAt = parcel.createdAt), parcel.tombstone(1))) {
            assertFalse(clock.isPending(closed))
            assertNull(clock.due(closed, false, 0, emptySet()))
            assertNull(clock.next(closed, muted = false))
        }
    }

    @Test
    fun `resuming after a muted or dropped-off slot starts with the next eligible morning`() {
        assertNull(schedule(3).due(parcel, true, 0, emptySet()))
        assertNull(schedule(3).next(parcel, muted = true))
        val before = schedule(3, 8).elapsedSlot(parcel)
        val after = schedule(3, 10).elapsedSlot(parcel)
        assertEquals(0, before)
        assertEquals(3, after)
        assertEquals(ParcelReminders.Due(repeatAge = 3), schedule(3).due(parcel, false, before, emptySet()))
        assertNull(schedule(3, 10).due(parcel, false, after, emptySet()))
        assertEquals(ParcelReminders.Due(repeatAge = 6), schedule(6).due(parcel, false, after, emptySet()))
    }
}

package io.github.jsnjack.wallet.core

import java.time.Instant
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.ZoneId
import java.time.temporal.ChronoUnit

/** Repeating reminders follow the date a label was first saved, even when it has no deadline. */
class ReturnReminders(private val now: LocalDateTime, private val zone: ZoneId) {
    val today: LocalDate = now.toLocalDate()
    private val agenda = Agenda(zone)

    data class Due(val repeatAge: Int? = null, val deadlineKey: String? = null)

    fun isPending(card: Card): Boolean =
        card.kind == CardKind.PARCEL_RETURN && !card.deleted && !agenda.isArchived(card, now)

    fun ageDays(card: Card): Int = ChronoUnit.DAYS.between(savedDate(card), today).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt()

    /** The most recent scheduled age, also used to skip today's slot when resuming reminders. */
    fun elapsedSlot(card: Card): Int {
        val age = ageDays(card)
        val slot = age - age % INTERVAL
        val beforeSlot = age == slot && now.toLocalTime().isBefore(Agenda.REMINDER_TIME)
        return (slot - if (beforeSlot) INTERVAL else 0).coerceAtLeast(0)
    }

    fun next(card: Card, muted: Boolean): LocalDateTime? {
        if (muted || !isPending(card)) return null
        val next = savedDate(card).plusDays(elapsedSlot(card).toLong() + INTERVAL).atTime(Agenda.REMINDER_TIME)
        return next.takeUnless { card.expires?.end?.isAfter(it) == false }
    }

    /** A slot can post later the same day. A due cutoff takes priority over a repeat that day. */
    fun due(card: Card, muted: Boolean, lastSlot: Int, postedDeadlines: Set<String>): Due? {
        if (!isPending(card) || now.toLocalTime().isBefore(Agenda.REMINDER_TIME)) return null
        val age = ageDays(card)
        val repeat = age.takeIf { !muted && it >= INTERVAL && it % INTERVAL == 0 && it > lastSlot }
        val deadline = deadlineKey(card)?.takeIf { card.expires?.date == today.plusDays(1) }
        if (deadline != null && deadline in postedDeadlines) return null
        return if (repeat != null || deadline != null) Due(repeat, deadline) else null
    }

    private fun savedDate(card: Card): LocalDate = Instant.ofEpochMilli(card.createdAt).atZone(zone).toLocalDate()

    companion object {
        private const val INTERVAL = 3

        fun deadlineKey(card: Card): String? = card.expires?.let { "${card.id}@$it" }
    }
}

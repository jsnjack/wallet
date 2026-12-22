package io.github.jsnjack.wallet.core

import java.time.LocalDate
import java.time.LocalDateTime

/** Which of a card's dates a chip is about. */
enum class DateKind { EVENT, STARTS, ENDS }

/** How a chip looks: [NOW] an event today, [WARN] ending within a week, [WAIT] not valid yet, [PLAIN] the rest. */
enum class DateTone { NOW, WARN, WAIT, PLAIN }

/** How near a date is, which decides its wording: "Today", "Tomorrow", a weekday, or a date with or without the year. */
enum class Nearness { TODAY, TOMORROW, WEEKDAY, DATE, DATE_WITH_YEAR }

/** The date a card's chip shows. */
data class CardDate(val kind: DateKind, val at: DayTime, val tone: DateTone)

/** The "Coming up" cards of one day, under one heading; [date] is null for tickets with no date to show. */
data class ComingUpDay(val date: LocalDate?, val cards: List<Card>)

/**
 * The dates that put a card in "Coming up" at the top of the grid, and the
 * one its chip shows: an event from today on, a start date still ahead, or
 * an end date within [HORIZON_DAYS]. Tickets and boarding passes are there
 * with or without a date.
 */
object CardDates {
    /** End and start dates further away than this are not news. */
    const val HORIZON_DAYS = 30L

    private const val WARN_DAYS = 7L
    private const val WEEKDAY_DAYS = 6L

    /** The date that matters next for [card] at [now], or null when none is worth a chip. */
    fun next(card: Card, now: LocalDateTime): CardDate? {
        val today = now.toLocalDate()
        val starts = card.validFrom?.takeIf { it.start.isAfter(now) }?.let { CardDate(DateKind.STARTS, it, DateTone.WAIT) }
        val event = card.event?.takeIf { card.kind in Agenda.DATED_KINDS && !it.date.isBefore(today) }
            ?.let { CardDate(DateKind.EVENT, it, if (it.date == today) DateTone.NOW else DateTone.PLAIN) }
        val ends = card.expires?.takeIf { it.end.isAfter(now) && !it.date.isAfter(today.plusDays(HORIZON_DAYS)) }
            ?.let { CardDate(DateKind.ENDS, it, if (it.date.isAfter(today.plusDays(WARN_DAYS))) DateTone.PLAIN else DateTone.WARN) }
        return listOfNotNull(starts, event, ends).minByOrNull { it.at.start }
    }

    /**
     * The cards for "Coming up", soonest first: every ticket and boarding
     * pass, and other cards with a start or end date within [HORIZON_DAYS].
     * Tickets with no date to sort by come last. A start date further away
     * still gets its chip on the card's own tile.
     */
    fun comingUp(cards: List<Card>, now: LocalDateTime): List<Card> {
        val horizon = now.toLocalDate().plusDays(HORIZON_DAYS)
        return cards.map { card -> card to next(card, now)?.at }
            .filter { (card, at) -> card.kind in Agenda.DATED_KINDS || (at != null && !at.date.isAfter(horizon)) }
            // A flight delayed past midnight is still current after its event date, so that date puts it first.
            .sortedWith(
                compareBy<Pair<Card, DayTime?>> { (card, at) -> (at ?: card.event)?.start ?: LocalDateTime.MAX }
                    .thenBy(String.CASE_INSENSITIVE_ORDER) { it.first.name },
            )
            .map { it.first }
    }

    /**
     * [comingUp] cards split by the day of the date their chip shows, in the
     * order given. A delayed flight from an earlier day counts as today.
     */
    fun byDay(comingUp: List<Card>, now: LocalDateTime): List<ComingUpDay> {
        val today = now.toLocalDate()
        return comingUp.groupBy { card -> (next(card, now)?.at ?: card.event)?.date?.let { maxOf(it, today) } }
            .map { (date, cards) -> ComingUpDay(date, cards) }
    }

    /** The ticket or boarding pass with the soonest event from today on, for the widget when nothing is "Up next" yet. */
    fun nextEvent(cards: List<Card>, now: LocalDateTime): Card? = cards
        .filter { card -> card.kind in Agenda.DATED_KINDS && card.event?.date?.isBefore(now.toLocalDate()) == false }
        .minByOrNull { it.event?.start ?: LocalDateTime.MAX }

    /** True for a ticket or boarding pass with no date at all: nothing reminds of it or archives it. */
    fun needsDate(card: Card): Boolean =
        card.kind in Agenda.DATED_KINDS && card.event == null && card.expires == null && card.validFrom == null

    /** How near [date] is to [today]. */
    fun nearness(date: LocalDate, today: LocalDate): Nearness = when {
        date == today -> Nearness.TODAY
        date == today.plusDays(1) -> Nearness.TOMORROW
        date.isAfter(today) && !date.isAfter(today.plusDays(WEEKDAY_DAYS)) -> Nearness.WEEKDAY
        date.year == today.year -> Nearness.DATE
        else -> Nearness.DATE_WITH_YEAR
    }
}

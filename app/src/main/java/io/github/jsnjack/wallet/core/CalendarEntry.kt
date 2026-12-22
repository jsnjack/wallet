package io.github.jsnjack.wallet.core

import java.time.ZoneId
import java.time.ZoneOffset

/** What a calendar app needs to add a ticket's event; never the card's number. [begin] is in epoch milliseconds. */
data class CalendarEntry(val title: String, val begin: Long, val allDay: Boolean, val place: String?) {
    companion object {
        /**
         * The entry for [card]'s event, or null for a card that is not a
         * dated ticket. The time is taken in [zone]. Without a time it is an
         * all-day event, which Android's calendar expects at midnight UTC.
         */
        fun of(card: Card, zone: ZoneId): CalendarEntry? {
            val event = card.event?.takeIf { card.kind == CardKind.TICKET } ?: return null
            val begin = event.start.atZone(if (event.time == null) ZoneOffset.UTC else zone).toInstant().toEpochMilli()
            return CalendarEntry(card.name, begin, event.time == null, CardPlace.query(card))
        }
    }
}

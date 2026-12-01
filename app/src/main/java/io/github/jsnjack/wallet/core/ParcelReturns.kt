package io.github.jsnjack.wallet.core

import java.time.LocalDateTime

/** Parcel return metadata and the identity of a code issued for drop-off. */
object ParcelReturns {
    /** Pending returns by deadline, with undated returns newest first at the end. */
    fun pending(current: List<Card>): List<Card> = current.filter { it.kind == CardKind.PARCEL_RETURN }
        .sortedWith(compareBy<Card, LocalDateTime?>(nullsLast(naturalOrder())) { it.expires?.end }
            .thenByDescending { it.createdAt }.thenBy { it.id })

    /** Label stored in the existing card details so backups can carry the carrier. */
    const val CARRIER = "Carrier"

    /** The carrier entered for this return, if any. */
    fun carrier(details: List<Detail>): String? = details.firstOrNull { isCarrier(it) && it.value.isNotBlank() }?.value

    /** Replaces any existing carrier detail, keeping the other details. */
    fun withCarrier(details: List<Detail>, carrier: String): List<Detail> =
        details.filterNot(::isCarrier) + listOfNotNull(carrier.takeIf { it.isNotBlank() }?.let { Detail(CARRIER, it) })

    /** True when a detail is the return's carrier field. */
    fun isCarrier(detail: Detail): Boolean = detail.label.equals(CARRIER, ignoreCase = true)

    /** An existing return with the same code and format, including an archived one. */
    fun matching(cards: Iterable<Card>, candidate: Card): Card? = cards.firstOrNull {
        !it.deleted && it.id != candidate.id && it.kind == CardKind.PARCEL_RETURN &&
            it.code == candidate.code && it.format == candidate.format
    }
}

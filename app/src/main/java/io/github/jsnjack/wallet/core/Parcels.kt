package io.github.jsnjack.wallet.core

import java.time.LocalDate
import java.time.LocalDateTime
import java.util.Locale

/**
 * Parcel metadata: the carrier and pickup point stored as card details, the
 * pickup date Wallet estimates when the email gives none, and the identity
 * of a code issued for one parcel.
 */
object Parcels {
    /** Pending parcels by deadline, with undated ones newest first at the end. */
    fun pending(current: List<Card>): List<Card> = current.filter { it.kind.parcel }
        .sortedWith(compareBy<Card, LocalDateTime?>(nullsLast(naturalOrder())) { it.expires?.end }
            .thenByDescending { it.createdAt }.thenBy { it.id })

    /** Label stored in the existing card details so backups can carry the carrier. */
    const val CARRIER = "Carrier"

    /** Label for where a pickup waits; [CardPlace] reads it for the Map button. */
    const val PICKUP_POINT = "Pickup point"

    /** The carrier entered for this parcel, if any. */
    fun carrier(details: List<Detail>): String? = value(details, CARRIER)

    /** Replaces any existing carrier detail, keeping the other details. */
    fun withCarrier(details: List<Detail>, carrier: String): List<Detail> = with(details, CARRIER, carrier)

    /** True when a detail is the parcel's carrier field. */
    fun isCarrier(detail: Detail): Boolean = detail.label.equals(CARRIER, ignoreCase = true)

    /** Where the parcel waits for pickup, if entered. */
    fun pickupPoint(details: List<Detail>): String? = value(details, PICKUP_POINT)

    /** Replaces any existing pickup point, keeping the other details. */
    fun withPickupPoint(details: List<Detail>, place: String): List<Detail> = with(details, PICKUP_POINT, place)

    /** True when a detail is the pickup point field. */
    fun isPickupPoint(detail: Detail): Boolean = detail.label.equals(PICKUP_POINT, ignoreCase = true)

    /** An existing parcel of the same kind with the same code and format, including an archived one. */
    fun matching(cards: Iterable<Card>, candidate: Card): Card? = cards.firstOrNull {
        !it.deleted && it.id != candidate.id && it.kind.parcel && it.kind == candidate.kind &&
            it.code == candidate.code && it.format == candidate.format
    }

    /**
     * How many days [carrier] usually keeps a parcel for pickup. Published
     * periods: Amazon Locker and Budbee 3 days, PostNL a week, DHL
     * ServicePoints 7 working days (9 calendar days), Vinted Go 14 days;
     * a week for anyone else. Too long is safer than too short, because a
     * passed date moves the parcel to the archive.
     */
    fun holdDays(carrier: String?): Int {
        val name = carrier?.lowercase(Locale.ROOT).orEmpty()
        return when {
            "amazon" in name || "budbee" in name || "inpost" in name -> 3
            "dhl" in name -> 9
            "vinted" in name || "homerr" in name -> 14
            else -> 7
        }
    }

    /** The pickup date Wallet fills in when the email gives none: [holdDays] after [from]. */
    fun estimatedPickupBy(carrier: String?, from: LocalDate): DayTime = DayTime(from.plusDays(holdDays(carrier).toLong()))

    /**
     * What Wallet fills in for a new parcel by itself: a name after the shop
     * or carrier ([name] gives the wording) and, for a pickup, the email's
     * date or else an estimate from the carrier's usual hold time.
     */
    fun guess(
        kind: CardKind,
        shop: String?,
        carrier: String?,
        deadline: DayTime?,
        today: LocalDate,
        name: (kind: CardKind, source: String?) -> String,
    ): ParcelGuess {
        if (!kind.parcel) return ParcelGuess()
        return ParcelGuess(
            name = name(kind, shop ?: carrier),
            expires = deadline ?: estimatedPickupBy(carrier, today).takeIf { kind == CardKind.PARCEL_PICKUP },
        )
    }

    private fun value(details: List<Detail>, label: String): String? =
        details.firstOrNull { it.label.equals(label, ignoreCase = true) && it.value.isNotBlank() }?.value

    private fun with(details: List<Detail>, label: String, value: String): List<Detail> =
        details.filterNot { it.label.equals(label, ignoreCase = true) } +
            listOfNotNull(value.takeIf { it.isNotBlank() }?.let { Detail(label, it) })
}

/**
 * The name and date Wallet filled into a parcel's form by itself. A later,
 * better guess replaces a field only while it still holds the earlier
 * guess, so nothing the user typed or cleared is overwritten.
 */
data class ParcelGuess(val name: String? = null, val expires: DayTime? = null)

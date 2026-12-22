package io.github.jsnjack.wallet.core

/**
 * Which of a card's own words stand out: a short note, such as whose card
 * it is, and the reference a ticket prints under its code.
 */
object CardText {
    /** The detail label for the short text a pass prints under its code. */
    const val REFERENCE = "Reference"

    // Longer notes are sentences, which stay under the code.
    private const val MAX_NOTE_LABEL = 24

    // Nobody reads out or types a code longer than this.
    private const val MAX_READABLE_CODE = 40

    /** The note to show under the name: one short line, but never a parcel's, which holds instructions. */
    fun noteLabel(note: String, kind: CardKind): String? =
        note.trim().takeIf { it.isNotEmpty() && it.length <= MAX_NOTE_LABEL && '\n' !in it && !kind.parcel }

    /** [noteLabel] for a tile, which anyone near the phone can see: null for a [locked] card. */
    fun tileNote(note: String, kind: CardKind, locked: Boolean): String? = if (locked) null else noteLabel(note, kind)

    /** The reference to show under [card]'s code in place of a code too long to read; null when the code itself is shown. */
    fun reference(card: Card): String? =
        if (card.code.length <= MAX_READABLE_CODE) null else card.details.firstOrNull(::isReference)?.value?.trim()

    /** True for the detail that [reference] shows. */
    fun isReference(detail: Detail): Boolean = detail.label.trim().equals(REFERENCE, ignoreCase = true) && detail.value.isNotBlank()
}

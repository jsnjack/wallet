package io.github.jsnjack.wallet.core

/** The reference a ticket prints under its code. */
object CardText {
    /** The detail label for the short text a pass prints under its code. */
    const val REFERENCE = "Reference"

    // Nobody reads out or types a code longer than this.
    private const val MAX_READABLE_CODE = 40

    /** The reference to show under [card]'s code in place of a code too long to read; null when the code itself is shown. */
    fun reference(card: Card): String? =
        if (card.code.length <= MAX_READABLE_CODE) null else card.details.firstOrNull(::isReference)?.value?.trim()

    /** True for the detail that [reference] shows. */
    fun isReference(detail: Detail): Boolean = detail.label.trim().equals(REFERENCE, ignoreCase = true) && detail.value.isNotBlank()
}

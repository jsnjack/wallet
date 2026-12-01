package io.github.jsnjack.wallet.core

/** Details that the shop printed next to a parcel's drop-off code. */
data class ReturnFacts(
    val shop: String? = null,
    val item: String? = null,
    val carrier: String? = null,
    val deadline: DayTime? = null,
    val instructions: String? = null,
    val reference: String? = null,
    val recognizedReturn: Boolean = false,
) {
    /** Fills empty fields so an instructions screenshot can extend a draft with user edits. */
    fun fill(draft: CardDraft, shopReturnName: (String) -> String): CardDraft {
        var details = draft.details
        val savedReference = details.firstOrNull { it.label.equals(REFERENCE, ignoreCase = true) }?.value
        if (reference != null && !savedReference.isNullOrBlank() && !savedReference.equals(reference, ignoreCase = true)) return draft
        if (carrier != null && ParcelReturns.carrier(details) == null) details = ParcelReturns.withCarrier(details, carrier)
        if (reference != null && savedReference.isNullOrBlank()) {
            details = details.filterNot { it.label.equals(REFERENCE, ignoreCase = true) } + Detail(REFERENCE, reference)
        }
        val suggestedName = when {
            shop != null && item != null -> "$shop · $item"
            shop != null -> shopReturnName(shop)
            else -> item.orEmpty()
        }
        val name = draft.name.ifBlank { suggestedName }
        if (item != null && !name.contains(item, ignoreCase = true) && details.none { it.label.equals(ITEM, ignoreCase = true) }) {
            details = details + Detail(ITEM, item)
        }
        val existingNotes = draft.note.lineSequence().map(String::trim).toSet()
        val extraNotes = instructions.orEmpty().lineSequence().filter { it.isNotBlank() && it.trim() !in existingNotes }.toList()
        return draft.copy(
            name = name,
            expires = draft.expires ?: deadline,
            note = (listOf(draft.note).filter(String::isNotBlank) + extraNotes).joinToString("\n"),
            details = details,
        )
    }

    private companion object {
        const val REFERENCE = "Return reference"
        const val ITEM = "Item"
    }
}

/** Reads explicit drop-off metadata from the open email or instructions, in English or Dutch. */
object ReturnText {
    private val RETURN = Regex("""(?i)\b(return\s+(?:request|(?:QR\s+)?code|instructions|by|label|to (?:Amazon|Zalando))|retour[ -]?(?:code|aanvraag|zending|instructies|label)|retour\s+(?:naar|afgeven)|drop[ -]?off (?:by|deadline|method|point)|(?:send|ship|return)\b[^.!?]{0,40}\bback by)\b""")
    private val SHOP = Regex("""(?i)\b(Amazon(?:\.[a-z.]+)?|Zalando)\b""")
    private val ITEM = Regex("""(?i)^(?:items?|products?|artikel(?:en)?|product(?:en)?)\s*[:·–]\s*(.{2,80})$""")
    private val REFERENCE = Regex("""(?i)^(?:return (?:reference|id|number)|retour(?:referentie|nummer)|RMA)(?:\s*[:·–]\s*|\s+)([a-z0-9][a-z0-9-]{2,39})\s*\.?$""")
    private val CARRIER = Regex("""(?i)\b(D\s*H\s*L(?:\s+(?:eCommerce|Express|Parcel))?|Post\s?NL|DPD|UPS|GLS|FedEx|bpost|Mondial Relay|InPost)\b""")
    private val CARRIER_LABEL = Regex("""(?i)^(?:carrier|courier|vervoerder|drop[ -]?off method|afgiftemethode)\s*(?:[:·–]|$)""")
    private val CARRIER_CONTEXT = Regex("""(?i)\b(return (?:code|QR code|barcode)|retour[ -]?code|service\s?point|pakketautomaat|pakketpunt|drop[ -]?off|drop (?:it|your|the)|afgiftepunt|(?:afgeven|inleveren) bij)\b""")
    private val CARRIER_EXCLUSION = Regex("""(?i)\b(?:do not use|cannot use|old shipping label|oude verzendlabel)\b""")
    private val DEADLINE = Regex("""(?i)\b(?:drop[ -]?off deadline|drop[ -]?off\b[^.!?]{0,80}?\bby|drop\b[^.!?]{1,60}?\boff by|(?:return|send|ship|post|bring)\b[^.!?]{0,70}?\bby|(?:return|shipping) deadline|retourdeadline|laatste (?:inlever|retour)datum|(?:retourneer|retourzending|geef|verstuur|stuur|breng)\b[^.!?]{0,85}?\buiterlijk|(?:qr[ -]?code|return code|retourcode|code)\b[^.!?]{0,34}?\b(?:expires(?: on)?|valid (?:until|through)|vervalt(?: op)?|geldig (?:tot en met|t/m|tot)))\s*""")
    private val DATE_EXCLUSION = Regex("""(?i)\b(refund(?:ed)?|terugbetal\w*|order date|purchase date|besteld op|gekocht op|issued on|aangemaakt op)\b""")
    private val INSTRUCTION = Regex("""(?i)\b(?:show (?:it|this|the|your)\b|remove or cover|remove\b[^.!?]{0,65}\blabel|cover\b[^.!?]{0,65}\blabel|pack (?:the|your)\b|seal (?:the|your)\b|(?:bring|take|drop off) (?:at|it|a|one|the|your)\b|\d+ parcels?|geen verpakking|toon (?:de|je)\b|laat\b[^.!?]{0,55}\bscannen|verwijder\b[^.!?]{0,55}\b(?:label|etiket)|(?:plak|dek)\b[^.!?]{0,40}\b(?:label|etiket)|verpak\b|lever\b[^.!?]{0,60}\bin)""")
    private val SENTENCES = Regex("""(?<=[!?])\s+|(?<=[\p{L}\d.)])\.\s+(?=[\p{Lu}])""")
    private val CONTINUATION = Regex("""^(?:\p{Ll}|\d)""")

    /** Reads details from the chosen message. [explicit] also accepts a follow-up screen without a return heading. */
    fun read(text: String, explicit: Boolean = false): ReturnFacts? {
        val lines = text.lineSequence().map { it.trim().replace(WHITESPACE, " ") }.filter(String::isNotEmpty).toList()
        val running = lines.fold(mutableListOf<String>()) { joined, line ->
            val previous = joined.lastOrNull()
            val labelContinues = previous != null && (
                CARRIER_LABEL.matches(previous.trimEnd()) || DEADLINE.find(previous)?.let { previous.substring(it.range.last + 1).trim() in setOf("", ":", "·", "–") } == true
            )
            if (previous != null && previous.last() !in ".!?" && (labelContinues || CONTINUATION.containsMatchIn(line))) {
                joined[joined.lastIndex] = "$previous $line"
            } else {
                joined.add(line)
            }
            joined
        }
        val recognized = RETURN.containsMatchIn(running.joinToString("\n"))
        if (!explicit && !recognized) return null
        val phrases = running.flatMap { it.split(SENTENCES) }
        val shop = SHOP.findAll(text).map { if (it.value.startsWith("Amazon", ignoreCase = true)) "Amazon" else "Zalando" }
            .distinct().toList().singleOrNull()
        val carrierMentions = phrases.filterNot(CARRIER_EXCLUSION::containsMatchIn)
            .filter { CARRIER_LABEL.containsMatchIn(it) || CARRIER_CONTEXT.containsMatchIn(it) }
            .flatMap { phrase -> CARRIER.findAll(phrase).map { it.value }.toList() }
        val carrierHeadings = lines.mapIndexedNotNull { index, line ->
            CARRIER.matchEntire(line)?.value?.takeIf {
                listOfNotNull(lines.getOrNull(index - 1), lines.getOrNull(index + 1)).any(CARRIER_CONTEXT::containsMatchIn)
            }
        }
        val carrier = (carrierMentions + carrierHeadings).map(::carrierName).distinctBy(String::lowercase).let { names ->
            names.filterNot { name -> names.any { other -> other.startsWith("$name ", ignoreCase = true) } }.singleOrNull()
        }
        val deadline = phrases.filterNot(DATE_EXCLUSION::containsMatchIn).flatMap { phrase ->
            DEADLINE.findAll(phrase).mapNotNull { TicketText.deadlineValue(phrase.substring(it.range.last + 1)) }.toList()
        }.minByOrNull(DayTime::end)
        val instructions = phrases.filter { it.length <= 240 && !it.contains('@') && INSTRUCTION.containsMatchIn(it) }
            .distinct().take(4).joinToString("\n").ifBlank { null }
        val facts = ReturnFacts(
            shop = shop,
            item = lines.firstNotNullOfOrNull { ITEM.matchEntire(it)?.groupValues?.get(1) },
            carrier = carrier,
            deadline = deadline,
            instructions = instructions,
            reference = lines.firstNotNullOfOrNull { REFERENCE.matchEntire(it)?.groupValues?.get(1) },
            recognizedReturn = recognized,
        )
        return facts.takeUnless { explicit && it == ReturnFacts() }
    }

    private fun carrierName(value: String): String = when (value.replace(" ", "").lowercase()) {
        "dhl" -> "DHL"
        "dhlecommerce" -> "DHL eCommerce"
        "dhlexpress" -> "DHL Express"
        "dhlparcel" -> "DHL Parcel"
        "postnl" -> "PostNL"
        else -> value
    }

    private val WHITESPACE = Regex("""[\s\p{Zs}]+""")
}

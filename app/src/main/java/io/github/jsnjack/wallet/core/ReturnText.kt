package io.github.jsnjack.wallet.core

import java.time.LocalDate
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.ResolverStyle
import java.util.Locale

/** Details the message identifies as belonging to its return. */
data class ReturnFacts(
    val shop: String?,
    val carrier: String?,
    val deadline: DayTime?,
    val instructions: String?,
) {
    fun fill(draft: CardDraft, shopName: (String) -> String): CardDraft = draft.copy(
        name = draft.name.ifBlank { shop?.let(shopName).orEmpty() },
        details = if (carrier != null && ParcelReturns.carrier(draft.details) == null)
            ParcelReturns.withCarrier(draft.details, carrier) else draft.details,
        expires = draft.expires ?: deadline,
        note = draft.note.ifBlank { instructions.orEmpty() },
    )
}

object ReturnText {
    private val SPACE = Regex("""[\s\p{Zs}]+""")
    private val RETURN = Regex("""(?i)\b(?:return (?:request|(?:QR )?code|summary|instructions)|retour[ -]?(?:code|aanvraag|instructies|zending)|return to zalando)\b""")
    private val AMAZON = Regex("""(?i)\bamazon\b""")
    private val ZALANDO = Regex("""(?i)\bzalando\b""")
    // The Amazon logo can be partly outside the screenshot. Its return confirmation also has distinctive wording.
    private val AMAZON_CONFIRMATION = listOf("accepted your return request", "check return and refund status", "view instructions", "return summary")
    private const val CARRIERS = """DHL(?:\s+(?:eCommerce|Express|Parcel))?|Post\s?NL|UPS|DPD|GLS|Mondial\s+Relay|FedEx|bpost"""
    private val CARRIER_BEFORE = Regex("""(?i)\b($CARRIERS)\s+(?:return (?:QR\s+)?(?:code|barcode)|retourcode|service\s?point|pakketpunt)\b""")
    private val CARRIER_AFTER = Regex("""(?i)\b(?:carrier\s*:|vervoerder\s*:|retourcode van|drop[ -]?off (?:at|with)|afgeven bij)\s*($CARRIERS)\b""")
    private val EXCLUDED_CARRIER = Regex("""(?i)\b(?:do not use|cannot use|gebruik geen)\b""")
    private val DATE_LABEL = Regex("""(?i)\b(?:return by|drop[ -]?off by|return deadline|drop[ -]?off deadline|return code (?:expires(?: on)?|valid until)|uiterste retourdatum|retourdeadline|retourcode geldig (?:tot en met|t/m|tot))\s*:?\s*""")
    private val DATE = Regex("""^(\d{4}-\d{2}-\d{2}|\d{1,2}\s+\p{L}+\.?\s+\d{4}|\p{L}+\.?\s+\d{1,2},?\s+\d{4})\b""")
    private val DATE_FORMATS = listOf(Locale.ENGLISH, Locale.forLanguageTag("nl")).flatMap { locale ->
        listOf("d MMM uuuu", "d MMMM uuuu", "MMM d uuuu", "MMMM d uuuu").map { pattern ->
            DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(pattern).toFormatter(locale)
                .withResolverStyle(ResolverStyle.STRICT)
        }
    } + DateTimeFormatter.ISO_LOCAL_DATE

    /** A template, return wording or explicit carrier context is required before classifying a screenshot. */
    fun read(text: String, explicit: Boolean = false): ReturnFacts? {
        val flat = text.replace(SPACE, " ").trim()
        val lower = flat.lowercase(Locale.ROOT)
        val amazon = AMAZON.containsMatchIn(flat) || AMAZON_CONFIRMATION.all { it in lower }
        val zalando = ZALANDO.containsMatchIn(flat)
        val shop = when {
            amazon && !zalando -> "Amazon"
            zalando && !amazon -> "Zalando"
            else -> null
        }
        val phrases = flat.split(Regex("""(?<=[.!?])\s+"""))
        val carriers = phrases.filterNot(EXCLUDED_CARRIER::containsMatchIn)
            .flatMap { phrase -> (CARRIER_BEFORE.findAll(phrase) + CARRIER_AFTER.findAll(phrase)).map { carrierName(it.groupValues[1]) }.toList() }
            .distinctBy { it.lowercase(Locale.ROOT) }
        val carrier = carriers.singleOrNull()
        if (!explicit && (!RETURN.containsMatchIn(flat) || (shop == null && carrier == null))) return null

        val deadline = DATE_LABEL.findAll(flat).mapNotNull { label ->
            val date = DATE.find(flat.substring(label.range.last + 1))?.value ?: return@mapNotNull null
            parseDate(date.replace(".", "").replace(",", ""))?.let { DayTime(it) }
        }.minByOrNull(DayTime::end)
        val instructions = buildList {
            if ("show it on your phone" in lower) add("Show the return code on your phone.")
            if ("remove or cover the old shipping label" in lower) add("Remove or cover the old shipping label.")
            Regex("""(?i)\bpackage (\d{1,2}) of (\d{1,2})\b""").find(flat)?.let {
                add("Package ${it.groupValues[1]} of ${it.groupValues[2]}.")
            }
        }.joinToString("\n").ifBlank { null }
        return ReturnFacts(shop, carrier, deadline, instructions).takeIf {
            shop != null || carrier != null || deadline != null || instructions != null
        }
    }

    private fun parseDate(date: String): LocalDate? = DATE_FORMATS.firstNotNullOfOrNull { formatter ->
        runCatching { LocalDate.parse(date, formatter) }.getOrNull()
    }

    private fun carrierName(value: String): String = when (value.lowercase(Locale.ROOT).replace(SPACE, "")) {
        "dhl" -> "DHL"
        "dhlecommerce" -> "DHL eCommerce"
        "dhlexpress" -> "DHL Express"
        "dhlparcel" -> "DHL Parcel"
        "postnl" -> "PostNL"
        "mondialrelay" -> "Mondial Relay"
        "fedex" -> "FedEx"
        "bpost" -> "bpost"
        else -> value.uppercase(Locale.ROOT)
    }
}

package io.github.jsnjack.wallet.core

import java.time.DateTimeException
import java.time.LocalDate
import java.time.Month
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeFormatterBuilder
import java.time.format.ResolverStyle
import java.time.format.TextStyle
import java.time.temporal.ChronoUnit
import java.util.Locale
import kotlin.math.abs

/**
 * Details the message identifies as belonging to one parcel. [pickup] is
 * true when the parcel waits to be collected rather than dropped off; then
 * [pickupPoint] is where, and [pin] a code to type at a locker or counter.
 */
data class ParcelFacts(
    val shop: String?,
    val carrier: String?,
    val deadline: DayTime?,
    val instructions: String?,
    val pickup: Boolean = false,
    val pickupPoint: String? = null,
    val pin: String? = null,
) {
    /**
     * Fills the carrier, pickup point, PIN and notes the user left empty.
     * The name and date come from [Parcels.guess], which can replace its
     * own earlier guess.
     */
    fun fill(draft: CardDraft): CardDraft = draft.copy(
        details = draft.details
            .let { if (carrier != null && Parcels.carrier(it) == null) Parcels.withCarrier(it, carrier) else it }
            .let { if (pickupPoint != null && Parcels.pickupPoint(it) == null) Parcels.withPickupPoint(it, pickupPoint) else it },
        note = draft.note.ifBlank { instructions.orEmpty() },
        // A PIN that only repeats the code adds nothing: the code screen shows short codes as text.
        pin = draft.pin.ifBlank { pin?.takeUnless { it == draft.code }.orEmpty() },
    )
}

/** Reads a parcel email (as text read from a screenshot) for a return to drop off or a parcel to pick up. */
object ParcelText {
    private val SPACE = Regex("""[\s\p{Zs}]+""")
    private val RETURN = Regex("""(?i)\b(?:return (?:request|(?:QR )?code|summary|instructions)|retour[ -]?(?:code|aanvraag|instructies|zending)|return to zalando)\b""")
    private val PICKUP = Regex(
        """(?i)\b(?:ready (?:for (?:pick[ -]?up|collection)|to (?:be )?(?:collected|picked up))|pick[ -]?up (?:code|pin|point|location)|""" +
            """collection (?:code|point)|pick (?:it|them|your (?:parcel|package|order)) up|collect (?:it|them|your (?:parcel|package|order))|""" +
            """available for (?:pick[ -]?up|collection)|(?:parcel|amazon) locker|amazon hub|ligt (?:vanaf \S+ )?(?:voor (?:je|u) )?klaar|""" +
            """afhaalcode|ophaalcode|afhaalpunt|ophaalpunt|afhalen|ophalen|pakketautomaat|pakketkluis|abholbereit|abholcode|abholen|""" +
            """zur abholung|packstation|code de retrait)\b""",
    )
    private val AMAZON = Regex("""(?i)\bamazon\b""")
    private val AMAZON_LOCKER = Regex("""(?i)\bamazon (?:locker|hub locker)\b""")
    private val ZALANDO = Regex("""(?i)\bzalando\b""")
    // The Amazon logo can be partly outside the screenshot. Its return confirmation also has distinctive wording.
    private val AMAZON_CONFIRMATION = listOf("accepted your return request", "check return and refund status", "view instructions", "return summary")
    private const val CARRIERS =
        """DHL(?:\s+(?:eCommerce|Express|Parcel))?|Post\s?NL|UPS|DPD|GLS|Mondial\s+Relay|FedEx|bpost|InPost|Budbee|Vinted\s+Go|Homerr"""
    private val CARRIER_BEFORE = Regex("""(?i)\b($CARRIERS)\s+(?:return (?:QR\s+)?(?:code|barcode)|retourcode|service\s?point|pakketpunt)\b""")
    private val CARRIER_AFTER = Regex("""(?i)\b(?:carrier\s*:|vervoerder\s*:|retourcode van|drop[ -]?off (?:at|with)|afgeven bij)\s*($CARRIERS)\b""")
    // Case-sensitive, so "pick-ups" is not UPS; a pickup email names its carrier plainly.
    private val CARRIER_MENTION = Regex("""(?<![\p{L}-])($CARRIERS|POSTNL)\b""")
    private val EXCLUDED_CARRIER = Regex("""(?i)\b(?:do not use|cannot use|gebruik geen)\b""")
    private val DATE_LABEL = Regex("""(?i)\b(?:return by|drop[ -]?off by|return deadline|drop[ -]?off deadline|return code (?:expires(?: on)?|valid until)|uiterste retourdatum|retourdeadline|retourcode geldig (?:tot en met|t/m|tot))\s*:?\s*""")
    private val DATE = Regex("""^(\d{4}-\d{2}-\d{2}|\d{1,2}\s+\p{L}+\.?\s+\d{4}|\p{L}+\.?\s+\d{1,2},?\s+\d{4})\b""")
    private val DATE_FORMATS = listOf(Locale.ENGLISH, Locale.forLanguageTag("nl")).flatMap { locale ->
        listOf("d MMM uuuu", "d MMMM uuuu", "MMM d uuuu", "MMMM d uuuu").map { pattern ->
            DateTimeFormatterBuilder().parseCaseInsensitive().appendPattern(pattern).toFormatter(locale)
                .withResolverStyle(ResolverStyle.STRICT)
        }
    } + DateTimeFormatter.ISO_LOCAL_DATE

    // Pickup emails name the last day in many ways, often without a year.
    private val PICKUP_DATE_LABEL = Regex(
        """(?i)\b(?:pick(?:[ -]?up| (?:it|them|your (?:parcel|package|order)) up) (?:by|before|until)|collect (?:it |them |your (?:parcel|package|order) )?(?:by|before|until)|""" +
            """available (?:for (?:pick[ -]?up|collection) )?until|(?:held|kept) until|(?:op|af)halen (?:vóór|voor|tot(?: en met)?|t/m|uiterlijk(?: op)?)|""" +
            """uiterlijk(?: op)?|tot en met|t/m|until|abholen bis(?: zum)?|bis zum|bis)\s*:?\s*""",
    )
    private val MONTHS: Map<String, Month> = buildMap {
        for (locale in listOf(Locale.ENGLISH, Locale.forLanguageTag("nl"), Locale.GERMAN)) {
            for (month in Month.entries) {
                for (style in listOf(TextStyle.FULL, TextStyle.SHORT)) put(month.getDisplayName(style, locale).lowercase(locale).trimEnd('.'), month)
            }
        }
        put("sept", Month.SEPTEMBER)
    }
    // Longest first, so "december" is not read as "dec"; a weekday before the date is skipped.
    private val MONTH = MONTHS.keys.sortedByDescending { it.length }.joinToString("|", "(", ")(?!\\p{L})") { Regex.escape(it) }
    private val FLEX_DATE = Regex(
        """(?iu)^(?:\p{L}{2,10}\.?,?\s+){0,2}?(?:(\d{4})-(\d{2})-(\d{2})|(\d{1,2})[-/.](\d{1,2})[-/.](\d{4})|""" +
            """(\d{1,2})\.?\s+$MONTH\.?(?:\s+(\d{4}))?|$MONTH\.?\s+(\d{1,2})(?:st|nd|rd|th)?\b(?:,?\s+(\d{4}))?)""",
    )
    // A year-less date is the nearest such day; one further than this from today is not a pickup date.
    private const val PICKUP_DATE_RANGE_DAYS = 120L

    private val SENDER = Regex(
        """\b(?i:pakket|parcel|package|order|bestelling|zending|paket|sendung|shipment)\s+(?i:van|from|von)\s+""" +
            """([\p{Lu}\d][\p{L}\p{N}.&'+-]*(?:\s+[\p{Lu}][\p{L}\p{N}.&'+-]*){0,2})""",
    )
    private val PIN = Regex(
        """\b(?i:pick[ -]?up (?:code|pin)|collection code|locker code|unlock code|afhaalcode|ophaalcode|pin[ -]?code|pin|abholcode|code de retrait)\b""" +
            """\s*(?i:is)?\s*:?\s*(\d{2,6}(?:[ -]\d{2,6}){0,3}(?!\d)|[A-Z0-9]{4,12}\b)""",
    )
    private val PLACE_LABEL = Regex(
        """(?i)(?:^\s*(?:pick[ -]?up (?:point|location|address)|collection point|afhaalpunt|ophaalpunt|afhaallocatie|ophaallocatie|afhaaladres|ophaaladres|""" +
            """pakketpunt|PostNL[- ]punt|service ?point|abholstelle|abholort|filiale)\b|""" +
            """\b(?:ligt (?:vanaf \S+ )?(?:voor (?:je|u) )?klaar (?:bij|in|op)|(?:kun(?:t)? (?:je|u) (?:het |hem )?)?(?:op|af)halen bij|""" +
            """is (?:now )?(?:ready|waiting|available) (?:for (?:pick[ -]?up|collection) )?(?:at|in)|liegt (?:zur abholung )?bereit (?:in|bei|an))\b)\s*:?\s*""",
    )
    // Generic words that can also label the sender's own address in the footer, so they count only when nothing better is found.
    private val PLACE_LABEL_GENERIC = Regex("""(?i)^\s*(?:locatie|adres|address|location)\b\s*:?\s*""")
    private val PLACE_STOP = Regex(
        """(?i)^(?:openingstijden|opening ?hours|open\b|öffnungszeiten|(?:op|af)halen|pick|collect|neem|bring|bekijk|view|track|volg|code|pin|afhaalcode|""" +
            """ophaalcode|abhol|uiterlijk|tot en met|until)|:\s*$|\b\d{1,2}[:.]\d{2}\b""",
    )
    private val POSTCODE = Regex("""\b\d{4}\s?[A-Z]{2}\b|\b\d{4,5}\s+\p{Lu}\p{L}+""")
    private val PLACE_CUT = Regex("""(?i)\s+(?:tot(?: en met)?|t/m|vóór|until|before|by|bis)\s+.*$""")
    private const val MAX_PLACE = 120
    private val ID = Regex("""(?i)\b(?:identiteitsbewijs|legitimatie|legitimeren|id[- ]?bewijs|photo id|valid id|identification|ausweis|pièce d'identité)\b""")

    /**
     * The facts in [text], or null when it does not read like a parcel
     * email. A template, return or pickup wording or explicit carrier
     * context is required, unless [explicit] (the user chose a parcel).
     * [today] places a pickup date written without a year.
     */
    fun read(text: String, explicit: Boolean = false, today: LocalDate = LocalDate.now()): ParcelFacts? {
        val flat = text.replace(SPACE, " ").trim()
        val lower = flat.lowercase(Locale.ROOT)
        val returnWords = RETURN.containsMatchIn(flat)
        val pickup = !returnWords && PICKUP.containsMatchIn(flat)
        val amazon = AMAZON.containsMatchIn(flat) || AMAZON_CONFIRMATION.all { it in lower }
        val zalando = ZALANDO.containsMatchIn(flat)
        val knownShop = when {
            amazon && !zalando -> "Amazon"
            zalando && !amazon -> "Zalando"
            else -> null
        }
        val phrases = flat.split(Regex("""(?<=[.!?])\s+"""))
        val carriers = phrases.filterNot(EXCLUDED_CARRIER::containsMatchIn)
            .flatMap { phrase -> (CARRIER_BEFORE.findAll(phrase) + CARRIER_AFTER.findAll(phrase)).map { carrierName(it.groupValues[1]) }.toList() }
            .distinctBy { it.lowercase(Locale.ROOT) }
        val carrier = carriers.singleOrNull() ?: if (pickup && carriers.isEmpty()) pickupCarrier(flat) else null

        if (!pickup) {
            if (!explicit && (!returnWords || (knownShop == null && carrier == null))) return null
            val deadline = DATE_LABEL.findAll(flat).mapNotNull { label ->
                val date = DATE.find(flat.substring(label.range.last + 1))?.value ?: return@mapNotNull null
                parseDate(date.replace(".", "").replace(",", ""))?.let { DayTime(it) }
            }.minByOrNull(DayTime::end)
            val instructions = buildList {
                if ("show it on your phone" in lower) add("Show the return code on your phone.")
                if ("remove or cover the old shipping label" in lower) add("Remove or cover the old shipping label.")
                packageCount(flat)?.let(::add)
            }.joinToString("\n").ifBlank { null }
            return ParcelFacts(knownShop, carrier, deadline, instructions).takeIf {
                knownShop != null || carrier != null || deadline != null || instructions != null
            }
        }

        val sender = SENDER.find(flat)?.groupValues?.get(1)?.trimEnd('.', ',')?.takeUnless { CARRIER_MENTION.matches(it) }
        val shop = sender ?: knownShop
        val pin = PIN.findAll(flat).map { it.groupValues[1].replace(Regex("""[ -]"""), "") }
            .firstOrNull { it.length in 4..12 && it.any(Char::isDigit) }
        val place = pickupPoint(text.lines(), PLACE_LABEL) ?: pickupPoint(text.lines(), PLACE_LABEL_GENERIC)
        val deadline = PICKUP_DATE_LABEL.findAll(flat).mapNotNull { label ->
            flexibleDate(flat.substring(label.range.last + 1), today)?.let { DayTime(it) }
        }.minByOrNull(DayTime::end)
        val instructions = buildList {
            if (ID.containsMatchIn(flat)) add("Bring your ID.")
            packageCount(flat)?.let(::add)
        }.joinToString("\n").ifBlank { null }
        val facts = ParcelFacts(shop, carrier, deadline, instructions, pickup = true, pickupPoint = place, pin = pin)
        return facts.takeIf { explicit || shop != null || carrier != null || pin != null || place != null }
    }

    // The one carrier a pickup email names; an Amazon Locker counts as one.
    private fun pickupCarrier(flat: String): String? {
        val named = CARRIER_MENTION.findAll(flat).map { mention -> carrierName(mention.groupValues[1]).let { if (it.startsWith("DHL")) "DHL" else it } }
            .distinct().toList()
        return named.singleOrNull() ?: if (named.isEmpty() && AMAZON_LOCKER.containsMatchIn(flat)) "Amazon Locker" else null
    }

    private fun packageCount(flat: String): String? =
        Regex("""(?i)\bpackage (\d{1,2}) of (\d{1,2})\b""").find(flat)?.let { "Package ${it.groupValues[1]} of ${it.groupValues[2]}." }

    /**
     * Where the parcel waits: the rest of a line that names it ("ligt klaar
     * bij …", "Pickup point: …"), continued on the next lines while the
     * sentence or the address block goes on, up to a postcode.
     */
    private fun pickupPoint(lines: List<String>, labels: Regex): String? {
        for ((i, line) in lines.withIndex()) {
            val label = labels.find(line) ?: continue
            val rest = line.substring(label.range.last + 1).trim()
            val parts = mutableListOf<String>()
            // A sentence that runs on joins with spaces; an address block under a label joins with commas.
            val sentence = rest.isNotEmpty()
            if (sentence) parts += rest
            var next = i + 1
            while (parts.size < 4 && next < lines.size) {
                val last = parts.lastOrNull()
                if (last != null && (last.trimEnd().endsWith('.') || POSTCODE.containsMatchIn(last))) break
                val candidate = lines[next].trim()
                if (candidate.isEmpty() || PLACE_STOP.containsMatchIn(candidate)) break
                // A wrapped sentence goes on with the street and number; a line without digits starts something else.
                if (sentence && last != null && !last.endsWith(',') && candidate.none(Char::isDigit)) break
                parts += candidate
                next++
            }
            val place = parts.joinToString(if (sentence) " " else ", ")
                .substringBefore(". ")
                .replace(PLACE_CUT, "")
                .trim().trimEnd('.', ',', ':').trim()
            if (place.length in 3..MAX_PLACE) return place
        }
        return null
    }

    // A date at the start of [after], with an optional weekday; a missing year is the one nearest [today].
    private fun flexibleDate(after: String, today: LocalDate): LocalDate? {
        val m = FLEX_DATE.find(after.trimStart())?.groupValues ?: return null
        fun month(name: String) = MONTHS[name.lowercase(Locale.ROOT).trimEnd('.')]
        return try {
            when {
                m[1].isNotEmpty() -> LocalDate.of(m[1].toInt(), m[2].toInt(), m[3].toInt())
                m[4].isNotEmpty() -> LocalDate.of(m[6].toInt(), m[5].toInt(), m[4].toInt())
                m[7].isNotEmpty() -> month(m[8])?.let { dated(m[9], it, m[7].toInt(), today) }
                else -> month(m[10])?.let { dated(m[12], it, m[11].toInt(), today) }
            }
        } catch (e: DateTimeException) {
            null
        }
    }

    private fun dated(year: String, month: Month, day: Int, today: LocalDate): LocalDate? {
        if (year.isNotEmpty()) return LocalDate.of(year.toInt(), month, day)
        val nearest = (today.year - 1..today.year + 1).mapNotNull { runCatching { LocalDate.of(it, month, day) }.getOrNull() }
            .minByOrNull { abs(ChronoUnit.DAYS.between(today, it)) } ?: return null
        return nearest.takeIf { abs(ChronoUnit.DAYS.between(today, it)) <= PICKUP_DATE_RANGE_DAYS }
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
        "inpost" -> "InPost"
        "budbee" -> "Budbee"
        "vintedgo" -> "Vinted Go"
        "homerr" -> "Homerr"
        else -> value.uppercase(Locale.ROOT)
    }
}

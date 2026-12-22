package io.github.jsnjack.wallet.core

import kotlinx.serialization.SerializationException
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.JsonPrimitive
import java.io.ByteArrayInputStream
import java.io.IOException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.time.ZoneOffset
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Reads Apple Wallet pass files (.pkpass): a zip whose `pass.json` holds the
 * barcode, colours, dates and labelled fields, and whose [PassStrings] files
 * hold their translations. Images are not imported.
 */
object Pkpass {
    private const val PASS_JSON = "pass.json"
    private const val MAX_PASS_JSON_BYTES = 1 shl 20
    private const val MAX_STRINGS_BYTES = 1 shl 18
    private const val MAX_ENTRIES = 200
    private const val MAX_DETAILS = 8
    private const val MAX_REFERENCE = 40
    private val FIELD_GROUPS = listOf("headerFields", "primaryFields", "secondaryFields", "auxiliaryFields")

    // A ticket's primary field is the event itself, which Apple Wallet draws largest.
    private val TICKET_FIELD_GROUPS = listOf("primaryFields", "headerFields", "secondaryFields", "auxiliaryFields")
    private val STYLES = mapOf(
        "boardingPass" to CardKind.BOARDING_PASS,
        "eventTicket" to CardKind.TICKET,
        "coupon" to CardKind.VOUCHER,
        "storeCard" to CardKind.LOYALTY,
        "generic" to CardKind.OTHER,
    )
    private val FORMATS = mapOf(
        "PKBarcodeFormatQR" to CodeFormat.QR,
        "PKBarcodeFormatPDF417" to CodeFormat.PDF_417,
        "PKBarcodeFormatAztec" to CodeFormat.AZTEC,
        "PKBarcodeFormatCode128" to CodeFormat.CODE_128,
    )
    private val RGB = Regex("""rgba?\(\s*(\d{1,3})\s*,\s*(\d{1,3})\s*,\s*(\d{1,3}).*\)""")

    /** True when [bytes] start like a zip file, which a .pkpass is. */
    fun looksLikePkpass(bytes: ByteArray): Boolean =
        bytes.size > 4 && bytes[0] == 'P'.code.toByte() && bytes[1] == 'K'.code.toByte() && bytes[2] == 3.toByte() && bytes[3] == 4.toByte()

    /**
     * A form draft for the pass in [bytes]. Throws [IOException] when it is not
     * a readable pass or has no barcode the app can draw. [now] marks a voided
     * pass as used; [today] places a boarding pass date in its year. A
     * translated pass is read in the first of the phone's [languages]
     * (language tags) it has, else in English.
     */
    fun read(bytes: ByteArray, today: LocalDate, now: Long, zone: ZoneId, languages: List<String> = emptyList()): CardDraft {
        val files = unzip(bytes, languages)
        val strings = files.strings?.let(PassStrings::parse).orEmpty()
        val pass = try {
            Json.parseToJsonElement(files.pass.decodeToString()) as? JsonObject
        } catch (e: SerializationException) {
            throw IOException("pass.json is not valid JSON", e)
        } ?: throw IOException("pass.json is not a JSON object")

        val (code, format) = barcode(pass) ?: throw IOException("pass has no barcode the app can draw")
        val styleKey = STYLES.keys.firstOrNull { it in pass } ?: "generic"
        val kind = STYLES.getValue(styleKey)
        val style = pass[styleKey] as? JsonObject
        val boarding = if (kind == CardKind.BOARDING_PASS) Bcbp.parse(code, today) else null
        val leg = boarding?.legs?.firstOrNull()
        val fields = fields(style, if (kind == CardKind.TICKET) TICKET_FIELD_GROUPS else FIELD_GROUPS, strings, zone)
        val relevant = dayTime(pass.string("relevantDate"), zone)
        val ticketDate = if (kind == CardKind.TICKET) relevant ?: eventDate(pass, zone) else null
        // Many tickets have no date of their own and only show one as a field.
        val dateField = if (kind == CardKind.TICKET && ticketDate == null) dateField(fields) else null
        val event = when {
            leg != null -> DayTime(leg.date, relevant?.takeIf { it.date == leg.date }?.time)
            kind == CardKind.TICKET -> ticketDate ?: dateField?.at
            kind in Agenda.DATED_KINDS -> relevant
            else -> null
        }
        val name = leg?.flight?.code
            ?: listOf("logoText", "organizationName", "description")
                .firstNotNullOfOrNull { key -> pass.string(key)?.let { strings[it] ?: it }?.takeIf(String::isNotBlank) }
            ?: ""
        // The event's date shows under the name, so its field is not repeated.
        val details = fields.filter { it !== dateField }.map { it.detail }.take(MAX_DETAILS)
        return CardDraft(
            name = name.trim(),
            code = code,
            format = format,
            formatChosen = true,
            kind = kind,
            color = color(pass.string("backgroundColor")),
            expires = dayTime(pass.string("expirationDate"), zone),
            event = event,
            details = details + listOfNotNull(if (leg == null) reference(pass, code, strings) else null, location(pass)),
            flight = leg?.flight,
            usedAt = if ((pass["voided"] as? JsonPrimitive)?.content == "true") now else null,
        )
    }

    private class Files(val pass: ByteArray, val strings: ByteArray?)

    // pass.json and the translation that suits [languages] best.
    private fun unzip(bytes: ByteArray, languages: List<String>): Files {
        var pass: ByteArray? = null
        var strings: ByteArray? = null
        var best = Int.MAX_VALUE
        try {
            ZipInputStream(ByteArrayInputStream(bytes)).use { zip ->
                var entries = 0
                while (true) {
                    val entry = zip.nextEntry ?: break
                    if (++entries > MAX_ENTRIES) throw IOException("pass has too many files")
                    if (entry.name == PASS_JSON) {
                        val data = zip.readNBytes(MAX_PASS_JSON_BYTES + 1)
                        if (data.size > MAX_PASS_JSON_BYTES) throw IOException("pass.json is too large")
                        pass = data
                        continue
                    }
                    val rank = PassStrings.language(entry.name)?.let { PassStrings.rank(it, languages) } ?: continue
                    if (rank >= best) continue
                    val data = zip.readNBytes(MAX_STRINGS_BYTES + 1)
                    if (data.size > MAX_STRINGS_BYTES) continue
                    strings = data
                    best = rank
                }
            }
        } catch (e: IOException) {
            // A file after pass.json that cannot be read costs at most the translation.
            if (pass == null) throw e
        } catch (e: IllegalArgumentException) {
            // ZipInputStream throws this for a file name that is not UTF-8, as in zips made by older Windows tools.
            if (pass == null) throw IOException("zip has an unreadable file name", e)
        }
        return Files(pass ?: throw IOException("file has no pass.json"), strings)
    }

    private fun barcode(pass: JsonObject): Pair<String, CodeFormat>? {
        val candidates = (pass["barcodes"] as? JsonArray).orEmpty() + listOfNotNull(pass["barcode"])
        return candidates.firstNotNullOfOrNull { element ->
            val barcode = element as? JsonObject ?: return@firstNotNullOfOrNull null
            val format = FORMATS[barcode.string("format")] ?: return@firstNotNullOfOrNull null
            barcode.string("message")?.takeIf { it.isNotEmpty() }?.let { it to format }
        }
    }

    // One labelled value on the front of the pass; [at] is its date when the value is one.
    private class Field(val key: String, val detail: Detail, val at: DayTime?)

    private fun fields(style: JsonObject?, groups: List<String>, strings: Map<String, String>, zone: ZoneId): List<Field> = groups
        .flatMap { (style?.get(it) as? JsonArray).orEmpty() }
        .mapNotNull { element ->
            val field = element as? JsonObject ?: return@mapNotNull null
            val raw = (field["value"] as? JsonPrimitive)?.content ?: return@mapNotNull null
            val value = (strings[raw] ?: raw).trim().ifEmpty { return@mapNotNull null }
            val label = field.string("label").orEmpty().let { strings[it] ?: it }.trim()
            // "ignoresTimeZone" asks for the clock time as written, even for a time in UTC.
            val ownClock = (field["ignoresTimeZone"] as? JsonPrimitive)?.content == "true"
            val at = dayTime(value, if (ownClock) ZoneOffset.UTC else zone)
            val text = at?.let { it.time?.let { time -> "${it.date} $time" } ?: it.date.toString() } ?: value
            Field(field.string("key").orEmpty(), Detail(label, text), at)
        }

    // The dates newer passes give instead of relevantDate: iOS 18's list, and the event's start for poster tickets.
    private fun eventDate(pass: JsonObject, zone: ZoneId): DayTime? =
        (pass["relevantDates"] as? JsonArray).orEmpty().firstNotNullOfOrNull { element ->
            (element as? JsonObject)?.let { dayTime(it.string("startDate") ?: it.string("date"), zone) }
        } ?: dayTime((pass["semantics"] as? JsonObject)?.string("eventStartDate"), zone)

    // The first field with a time, else with a date, that is not about the order or how long the ticket is valid.
    private fun dateField(fields: List<Field>): Field? {
        val dates = fields.filter { it.at != null && !TicketText.isNotEventDate(it.key) && !TicketText.isNotEventDate(it.detail.label) }
        return dates.firstOrNull { it.at?.time != null } ?: dates.firstOrNull()
    }

    // The text printed under the code when it is a number to read out, not the code itself or an instruction.
    private fun reference(pass: JsonObject, code: String, strings: Map<String, String>): Detail? {
        val barcodes = (pass["barcodes"] as? JsonArray).orEmpty() + listOfNotNull(pass["barcode"])
        val text = barcodes.firstNotNullOfOrNull { (it as? JsonObject)?.takeIf { barcode -> barcode.string("message") == code }?.string("altText") }
            ?.let { strings[it] ?: it }?.trim().orEmpty()
        val isNumber = text.none(Char::isWhitespace) || text.any(Char::isDigit)
        val repeatsCode = text.filter(Char::isLetterOrDigit) == code.filter(Char::isLetterOrDigit)
        return if (text.isEmpty() || text.length > MAX_REFERENCE || !isNumber || repeatsCode) null else Detail(CardText.REFERENCE, text)
    }

    /** The colour for `rgb(r, g, b)` or `#RRGGBB`, or null. */
    internal fun color(text: String?): Int? {
        if (text == null) return null
        RGB.matchEntire(text.trim())?.let { m ->
            val (r, g, b) = m.destructured.toList().map { it.toInt().coerceIn(0, 255) }
            return (0xFF shl 24) or (r shl 16) or (g shl 8) or b
        }
        return CardLooks.parseHex(text.trim())
    }

    /**
     * The wall-clock date and time in an ISO 8601 value. An offset other
     * than zero is the venue's own, so its clock time is kept; a UTC time
     * ("Z") says nothing about the venue and is read in [zone], the phone's.
     */
    internal fun dayTime(text: String?, zone: ZoneId): DayTime? {
        if (text.isNullOrBlank() || text.length < DATE_LENGTH || !text[0].isDigit()) return null
        val local: LocalDateTime = try {
            OffsetDateTime.parse(text).let { if (it.offset == ZoneOffset.UTC) it.atZoneSameInstant(zone).toLocalDateTime() else it.toLocalDateTime() }
        } catch (e: DateTimeParseException) {
            try {
                LocalDateTime.parse(text)
            } catch (e: DateTimeParseException) {
                return try {
                    DayTime(LocalDate.parse(text))
                } catch (e: DateTimeParseException) {
                    null
                }
            }
        }
        return DayTime(local.toLocalDate(), local.toLocalTime().truncatedTo(ChronoUnit.MINUTES))
    }

    private const val DATE_LENGTH = 10

    // The first of the pass's locations, for a map; Apple Wallet uses them to show the pass nearby.
    private fun location(pass: JsonObject): Detail? {
        val place = (pass["locations"] as? JsonArray)?.firstOrNull() as? JsonObject ?: return null
        val latitude = (place["latitude"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: return null
        val longitude = (place["longitude"] as? JsonPrimitive)?.content?.toDoubleOrNull() ?: return null
        if (latitude !in -90.0..90.0 || longitude !in -180.0..180.0) return null
        return Detail(CardPlace.LOCATION, String.format(Locale.ROOT, "%.5f, %.5f", latitude, longitude))
    }

    private fun JsonObject.string(key: String): String? = (this[key] as? JsonPrimitive)?.takeIf { it.isString }?.content
}

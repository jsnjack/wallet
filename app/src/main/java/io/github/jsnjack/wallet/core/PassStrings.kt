package io.github.jsnjack.wallet.core

import java.util.Locale

/**
 * The translations inside a .pkpass: `en.lproj/pass.strings` and the like,
 * with lines such as `"date_label" = "Date";`. A translated pass holds only
 * the keys in its `pass.json`.
 */
object PassStrings {
    private val PATH = Regex("""([^/]+)\.lproj/pass\.strings""")
    private const val FALLBACK = "en"
    private const val UNICODE_DIGITS = 4
    private const val HEX = 16

    /** The language of the translation file at [path], such as "en" or "zh-CN"; null for any other file. */
    fun language(path: String): String? = PATH.matchEntire(path)?.groupValues?.get(1)?.replace('_', '-')

    /**
     * How well [language] suits a phone set to [wanted] (language tags, best
     * first); lower is better. English comes after those, then anything else,
     * because any translation reads better than its keys.
     */
    fun rank(language: String, wanted: List<String>): Int {
        val base = base(language)
        wanted.forEachIndexed { i, tag ->
            if (tag.equals(language, ignoreCase = true)) return 2 * i
            if (base(tag) == base) return 2 * i + 1
        }
        return 2 * wanted.size + if (base == FALLBACK) 0 else 1
    }

    private fun base(tag: String) = tag.substringBefore('-').lowercase(Locale.ROOT)

    /** The keys and their translations in a file's [bytes], which are UTF-8 or UTF-16. */
    fun parse(bytes: ByteArray): Map<String, String> {
        val text = decode(bytes)
        val out = mutableMapOf<String, String>()
        var key: String? = null
        var i = 0
        while (i < text.length) {
            when {
                text.startsWith("/*", i) -> i = after(text, "*/", i + 2)
                text.startsWith("//", i) -> i = after(text, "\n", i + 2)
                text[i] == '"' -> {
                    val value = StringBuilder()
                    i = quoted(text, i + 1, value)
                    val known = key
                    if (known == null) {
                        key = value.toString()
                    } else {
                        out[known] = value.toString()
                        key = null
                    }
                }
                else -> {
                    if (text[i] == ';') key = null
                    i++
                }
            }
        }
        return out
    }

    private fun after(text: String, mark: String, from: Int): Int = text.indexOf(mark, from).let { if (it < 0) text.length else it + mark.length }

    // Reads up to the closing quote into [out] and returns the position after it.
    private fun quoted(text: String, start: Int, out: StringBuilder): Int {
        var i = start
        while (i < text.length && text[i] != '"') {
            if (text[i] != '\\' || i + 1 >= text.length) {
                out.append(text[i++])
                continue
            }
            val escaped = text[i + 1]
            i += 2
            when (escaped) {
                'n' -> out.append('\n')
                't' -> out.append('\t')
                'r' -> out.append('\r')
                'u', 'U' -> {
                    val digits = text.substring(i, minOf(i + UNICODE_DIGITS, text.length))
                    val char = digits.takeIf { it.length == UNICODE_DIGITS }?.toIntOrNull(HEX)
                    if (char != null) {
                        out.append(char.toChar())
                        i += UNICODE_DIGITS
                    } else {
                        out.append(escaped)
                    }
                }
                else -> out.append(escaped)
            }
        }
        return i + 1
    }

    // Apple's tools write UTF-16 with a byte order mark; most pass generators write UTF-8.
    private fun decode(bytes: ByteArray): String {
        fun at(i: Int) = bytes.getOrNull(i)?.toInt()?.and(0xFF)
        val charset = when {
            at(0) == 0xFF && at(1) == 0xFE -> Charsets.UTF_16LE
            at(0) == 0xFE && at(1) == 0xFF -> Charsets.UTF_16BE
            // No mark: the files start with a quote, a slash or a space, so a zero byte tells which half comes first.
            bytes.size > 1 && at(1) == 0 -> Charsets.UTF_16LE
            bytes.size > 1 && at(0) == 0 -> Charsets.UTF_16BE
            else -> Charsets.UTF_8
        }
        return bytes.toString(charset).removePrefix("\uFEFF")
    }
}

package io.github.jsnjack.wallet.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PassStringsTest {
    @Test
    fun readsKeysCommentsAndEscapes() {
        val text = """
            /* "not" = "read"; */
            // "nor" = "this";
            "a" = "One \"two\"\nthree";
            "b"="Caf\u00e9 \\ bar";
            "alone";
            "c" = "last"
        """
        assertEquals(mapOf("a" to "One \"two\"\nthree", "b" to "Café \\ bar", "c" to "last"), PassStrings.parse(text.encodeToByteArray()))
    }

    @Test
    fun readsUtf16WithAndWithoutAByteOrderMark() {
        val text = "\"naam\" = \"Één\";"
        val expected = mapOf("naam" to "Één")
        assertEquals(expected, PassStrings.parse(text.toByteArray(Charsets.UTF_16)))
        assertEquals(expected, PassStrings.parse(text.toByteArray(Charsets.UTF_16LE)))
        assertEquals(expected, PassStrings.parse(text.toByteArray(Charsets.UTF_16BE)))
        assertEquals(expected, PassStrings.parse("\uFEFF$text".toByteArray(Charsets.UTF_16LE)))
        assertEquals(expected, PassStrings.parse("\uFEFF$text".encodeToByteArray()))
    }

    @Test
    fun unfinishedFilesGiveWhatTheyHold() {
        assertEquals(emptyMap<String, String>(), PassStrings.parse(ByteArray(0)))
        assertEquals(mapOf("a" to "b"), PassStrings.parse("\"a\" = \"b".encodeToByteArray()))
        assertEquals(mapOf("a" to "bu12"), PassStrings.parse("\"a\" = \"b\\u12".encodeToByteArray()))
    }

    @Test
    fun picksThePhonesLanguageThenEnglish() {
        assertEquals("zh-CN", PassStrings.language("zh_CN.lproj/pass.strings"))
        assertNull(PassStrings.language("en.lproj/logo.png"))
        val wanted = listOf("pt-BR", "nl-NL")
        val files = listOf("fr", "en", "nl", "pt-PT", "pt-BR")
        assertEquals(files.reversed(), files.sortedBy { PassStrings.rank(it, wanted) })
        assertTrue(PassStrings.rank("en", emptyList()) < PassStrings.rank("fr", emptyList()))
    }
}

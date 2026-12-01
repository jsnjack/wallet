package io.github.jsnjack.wallet.core

/** Bounds in a screenshot, shared by recognized lines and decoded codes. */
data class ScreenshotBounds(val left: Int, val top: Int, val right: Int, val bottom: Int) {
    internal val x: Int get() = (left + right) / 2
    internal val y: Int get() = (top + bottom) / 2
}

/** One line of recognized text and its location. */
data class ScreenshotLine(val text: String, val bounds: ScreenshotBounds)

/** Associates text with the open email, and then with the chosen code in that email. */
class ReturnScreenshot(private val lines: List<ScreenshotLine>, width: Int) {
    private val gutter = (width / 24).coerceAtLeast(8)

    /** A wide split-pane screen has multiple lines wholly in each side of the divide. */
    fun hasSplitAt(divide: Int): Boolean = lines.count { it.bounds.right < divide } >= 3 &&
        lines.count { it.bounds.left > divide } >= 2 &&
        lines.count { it.bounds.left < divide - gutter && it.bounds.right > divide + gutter } <= 1

    /** Returns the code's own region. Side-by-side codes in one region require manual selection of details. */
    fun around(code: ScreenshotBounds, otherCodes: List<ScreenshotBounds>): String? {
        val panes = panes()
        val pane = panes.firstOrNull { code.x in (it.left - gutter)..(it.right + gutter) } ?: panes.singleOrNull() ?: return null
        val neighbours = otherCodes.filter { it.x in (pane.left - gutter)..(pane.right + gutter) }
        if (neighbours.any { it.top <= code.bottom && it.bottom >= code.top }) return null
        val above = neighbours.filter { it.y < code.y }.maxOfOrNull { (it.bottom + code.top) / 2 } ?: Int.MIN_VALUE
        val below = neighbours.filter { it.y > code.y }.minOfOrNull { (code.bottom + it.top) / 2 } ?: Int.MAX_VALUE
        return orderedText(pane.lines.filter { it.bounds.y in above..below })
    }

    /** Reads an instructions screenshot with no matching barcode, when exactly one pane has drop-off details. */
    fun instructions(): ReturnFacts? = panes().mapNotNull { pane ->
        ReturnText.read(orderedText(pane.lines), explicit = true)
            ?.takeIf { it.carrier != null || it.deadline != null || it.instructions != null || it.reference != null || it.item != null }
    }.singleOrNull()

    private fun panes(): List<Pane> {
        val panes = mutableListOf<Pane>()
        for (line in lines.sortedBy { it.bounds.left }) {
            val pane = panes.lastOrNull()?.takeIf { line.bounds.left <= it.right + gutter }
            if (pane == null) {
                panes.add(Pane(line.bounds.left, line.bounds.right, mutableListOf(line)))
            } else {
                pane.right = maxOf(pane.right, line.bounds.right)
                pane.lines.add(line)
            }
        }
        return panes
    }

    private fun orderedText(lines: List<ScreenshotLine>): String = lines
        .sortedWith(compareBy<ScreenshotLine> { it.bounds.top }.thenBy { it.bounds.left })
        .joinToString("\n") { it.text }

    private data class Pane(val left: Int, var right: Int, val lines: MutableList<ScreenshotLine>)
}

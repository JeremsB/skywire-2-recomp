package fr.jerem.skywire2.platform

/** Glyph outline to draw at (x, y) of the text's own space. */
class PlacedGlyph(val glyph: Glyph, val size: Double, val x: Double, val y: Double, val color: Rgba)

private const val SPACE = ' '.code
private const val GUTTER = 2

fun layout(char: TextChar, library: Library): List<PlacedGlyph> = char.runs.flatMap { run ->
    val font = library.font(run.font)
    run.glyphs.mapNotNull { (code, x) -> font.glyphs[code.toInt()]?.let { PlacedGlyph(it, run.size, x, run.y, run.color) } }
}

private class Letter(val code: Int, val color: Rgba)

fun layout(char: EditChar, text: List<List<TextRun>>, library: Library): List<PlacedGlyph> {
    val font = library.font(char.font)
    val size = char.size
    val width = char.bounds.x1 - char.bounds.x0 - 2 * GUTTER
    fun advance(letter: Letter) = (font.glyphs[letter.code]?.advance ?: 0.0) * size

    val lines = text.flatMap { runs -> wrap(runs.flatMap { r -> r.text.map { Letter(it.code, r.color) } }, if (char.wrap) width else null, ::advance) }
    val out = ArrayList<PlacedGlyph>()
    var y = char.bounds.y0 + GUTTER + font.ascent * size
    for (line in lines) {
        val letters = line.dropLastWhile { it.code == SPACE }
        val slack = width - letters.sumOf(::advance)
        var x = char.bounds.x0 + GUTTER + when (char.align) {
            1 -> slack
            2 -> slack / 2
            else -> 0.0
        }
        for (letter in letters) {
            font.glyphs[letter.code]?.let { out += PlacedGlyph(it, size, x, y, letter.color) }
            x += advance(letter)
        }
        y += (font.ascent + font.descent) * size + char.leading
    }
    return out
}

/** Breaks a paragraph at spaces so that lines fit [width]; a word longer than a line overflows. */
private fun wrap(letters: List<Letter>, width: Double?, advance: (Letter) -> Double): List<List<Letter>> {
    if (width == null) return listOf(letters)
    val lines = ArrayList<List<Letter>>()
    var line = ArrayList<Letter>()
    var used = 0.0
    for (letter in letters) {
        line += letter
        used += advance(letter)
        if (used <= width || letter.code == SPACE) continue
        val cut = line.indexOfLast { it.code == SPACE } + 1
        if (cut == 0) continue
        lines += line.subList(0, cut)
        line = ArrayList(line.subList(cut, line.size))
        used = line.sumOf(advance)
    }
    lines += line
    return lines
}

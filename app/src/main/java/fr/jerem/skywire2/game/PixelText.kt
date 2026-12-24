package fr.jerem.skywire2.game

import fr.jerem.skywire2.platform.MovieClip
import fr.jerem.skywire2.platform.Script
import fr.jerem.skywire2.platform.TextParams
import fr.jerem.skywire2.platform.TextTarget

private val SYMBOLS = mapOf(' ' to "space", '.' to "stop", ',' to "comma", '?' to "question", '!' to "exclamation", '-' to "hyphen")
private val LINE_BREAK = Regex("[|\r\n]")

/** Text drawn with one clip per letter. Lines are separated by "|" or a line break. */
class PixelText(clip: MovieClip, private val font: String) : Script(clip), TextTarget {
    private var centered = false
    private var tracking = 1.0
    private var lineSpacing = 9.0
    private var base: MovieClip? = null

    override var text = ""
        set(v) {
            field = v
            layout()
        }

    init {
        clip.clip("boundingBox_mc").visible = false
    }

    override fun configure(params: TextParams) {
        centered = params.centered
        tracking = params.tracking
        lineSpacing = params.lineSpacing
        text = params.text
    }

    private fun layout() {
        base?.removeMovieClip()
        val base = clip.createEmptyMovieClip("base", 0).also { base = it }
        text.lowercase().split(LINE_BREAK).forEachIndexed { row, text ->
            val line = base.createEmptyMovieClip("line_$row", row)
            var x = 0.0
            text.forEachIndexed { i, ch ->
                val letter = line.attachMovie("${font}_${SYMBOLS[ch] ?: ch}", "letter_$i", i, x)
                if (letter != null) x += tracking + (letter.child("kerning")?.x ?: letter.width)
            }
            line.y = row * lineSpacing
            if (centered) line.x = -Math.round(line.width / 2).toDouble()
        }
    }
}

package fr.jerem.skywire2.game

import fr.jerem.skywire2.platform.MouseTarget
import fr.jerem.skywire2.platform.MovieClip

private const val PAGE = 10
private const val MAX_NAME = 10

class HiscoreBoard(game: Game, clip: MovieClip) : GameScript(game, clip) {
    private var first = 0

    override fun onLoad() = show(0)

    private fun show(from: Int) {
        val scores = game.progress.scores
        first = from
        for (i in 0 until PAGE) clip.clip("score_line_${i + 1}").scriptAs<HiscoreLine>().display(from + i + 1, scores.getOrNull(from + i))
        clip.clip("prev_arrow").visible = from > 0
        clip.clip("next_arrow").visible = from + PAGE < scores.size
        clip.gotoAndPlay("reveal")
    }

    fun turnPage(step: Int) {
        clip.gotoAndStop("loading")
        show((first + step * PAGE).coerceAtLeast(0))
    }
}

class HiscoreLine(game: Game, clip: MovieClip) : GameScript(game, clip) {
    fun display(rank: Int, entry: Score?) {
        clip.visible = entry != null
        if (entry == null) return
        clip.text("rank_text").text = "$rank."
        clip.text("name_text").text = entry.name
        clip.text("score_text").text = entry.score.toString()
    }
}

/** Button that acts as soon as it is pressed. */
class PressButton(game: Game, clip: MovieClip, private val action: (MovieClip) -> Unit) : GameScript(game, clip), MouseTarget {
    override fun onRollOver() = clip.gotoAndStop("over")
    override fun onRollOut() = clip.gotoAndStop("up")
    override fun onPress() = action(clip)
}

class ScoreSubmitPanel(game: Game, clip: MovieClip) : GameScript(game, clip) {
    var name = ""
        private set(v) {
            field = v
            clip.text("name_text").text = v
            clip.clip("submit_button").scriptAs<SubmitButton>().setEnabled(v.isNotEmpty())
        }

    override fun onLoad() {
        clip.text("score_text").text = "YOUR SCORE IS ${game.score}"
        name = ""
    }

    fun addLetter(letter: String) {
        if (name.length < MAX_NAME) name += letter
    }
    fun clear() {
        name = ""
    }
}

class LetterButton(game: Game, clip: MovieClip) : GameScript(game, clip), MouseTarget {
    override fun onLoad() = show("up")

    private fun show(state: String) {
        clip.gotoAndStop(state)
        // The letter clip is rebuilt when the frame changes: label it once it is constructed.
        game.player.queue(clip) { clip.clip("letter_holder").text("letter").text = clip.name }
    }
    override fun onRollOver() = show("over")
    override fun onRollOut() = show("up")
    override fun onPress() = clip.parentClip.scriptAs<ScoreSubmitPanel>().addLetter(clip.name)
}

class SubmitButton(game: Game, clip: MovieClip) : GameScript(game, clip), MouseTarget {
    private var enabled = false
    private var submitted = false

    fun setEnabled(on: Boolean) {
        enabled = on
        show("up")
    }
    private fun show(state: String) = clip.gotoAndStop(if (enabled) state else "disabled")

    override fun onRollOver() = show("over")
    override fun onRollOut() = show("up")
    override fun onRelease() {
        if (!enabled || submitted) return
        submitted = true
        clip.parentClip.clip("loading_clip").gotoAndPlay(2)
    }

    /** Called when the "submitting" animation ends. */
    fun submitScore() {
        game.progress.addScore(clip.parentClip.scriptAs<ScoreSubmitPanel>().name, game.score)
        game.goTo("scores")
    }
}

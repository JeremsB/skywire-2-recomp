package fr.jerem.skywire2.game

import fr.jerem.skywire2.platform.MouseTarget
import fr.jerem.skywire2.platform.MovieClip

const val TOTAL_LEVELS = 50

/** Levels above this one come from the first Skywire. */
const val LAST_NEW_LEVEL = 30

// ---------------------------------------------------------------- navigation

/** Curtain between screens; the root frame changes while it covers the stage. */
class Transition(game: Game, clip: MovieClip) : GameScript(game, clip) {
    private var nextScreen = ""

    fun doTween(screen: String) {
        nextScreen = screen
        clip.gotoAndPlay(2)
    }
    fun performTask() = game.root.gotoAndStop(nextScreen)
}

/** Assets are loaded before the movie starts, so this only hands over to the intro. */
class Preloader(game: Game, clip: MovieClip) : GameScript(game, clip) {
    private var done = false

    override fun onEnterFrame() {
        if (done) return
        done = true
        clip.text("loading_text").text = "100%"
        game.goTo("nitrome")
    }
}

/** Button that lights up under the finger. */
open class HoverButton(game: Game, clip: MovieClip, private val action: (MovieClip) -> Unit = {}) : GameScript(game, clip), MouseTarget {
    override fun onRollOver() = clip.gotoAndStop("over")
    override fun onRollOut() = clip.gotoAndStop("up")
    override fun onRelease() = action(clip)
}

class SubmitScoreButton(game: Game, clip: MovieClip) : HoverButton(game, clip) {
    init {
        if (game.progress.lastSavedScore >= game.score) clip.visible = false
    }

    override fun onRelease() {
        game.progress.lastSavedScore = game.score
        game.leaveLevel("submit_score")
    }
}

/** Reloads the level once [prepare] has run; also with the space bar. */
class ReloadButton(game: Game, clip: MovieClip, private val prepare: Game.() -> Unit) : HoverButton(game, clip) {
    private var done = false

    override fun onLoad() = game.player.listenToKeys(clip) { if (it == Keys.SPACE) onRelease() }

    override fun onRelease() {
        if (done) return
        done = true
        game.prepare()
        game.popups.hidePopUp()
        game.goTo("reload")
        game.root.clip("loading_clip").gotoAndPlay("in")
    }
}

class Toggle(game: Game, clip: MovieClip, private val isOn: () -> Boolean, private val toggle: () -> Unit) : GameScript(game, clip), MouseTarget {
    init {
        show("up")
    }

    private fun show(state: String) = clip.gotoAndStop("_${if (isOn()) "on" else "off"}_$state")
    override fun onRollOver() = show("over")
    override fun onRollOut() = show("up")
    override fun onPress() {
        toggle()
        show("over")
    }
}

/** Invisible cover that swallows clicks. */
class NoClicks(game: Game, clip: MovieClip) : GameScript(game, clip), MouseTarget

// ---------------------------------------------------------------- level select

/** @param firstLevel level shown as number 1 */
class LevelButton(game: Game, clip: MovieClip, private val firstLevel: Int) : GameScript(game, clip), MouseTarget {
    private val level = clip.name.removePrefix("level_").toInt()
    private val active = game.progress.isUnlocked(level)
    private val prefix = if (firstLevel == 1 && level % 10 == 0) "boss_" else ""

    init {
        if (active) show("up")
        // The levels of the first Skywire are unlocked by finishing this one.
        if (firstLevel > 1 && !game.progress.isUnlocked(firstLevel)) {
            clip.visible = false
            game.root.clip("skywire_1_level_text").visible = false
        }
    }

    private fun show(state: String) = clip.gotoAndStop(if (active) prefix + state else "off")

    /** Called by the timeline once the number clip exists. */
    fun doDisplay() {
        clip.clip("level_text_clip").text("level_text").text = pad(level - firstLevel + 1, 2)
    }

    override fun onRollOver() = show("over")
    override fun onRollOut() = show("up")
    override fun onDragOver() = show("over")
    override fun onDragOut() = show("up")
    override fun onRelease() {
        if (!active) return
        game.selectedLevel = level
        game.score = 0
        game.goTo("load_game")
    }
}

class CableCarSelector(game: Game, clip: MovieClip) : GameScript(game, clip) {
    private val playerId = clip.name.removePrefix("car_selector_").toInt()
    private val carCount = if (game.progress.isUnlocked(TOTAL_LEVELS + 1)) 10 else if (game.progress.isUnlocked(LAST_NEW_LEVEL + 1)) 9 else 8

    init {
        show()
        setUpArrow("arrow_1", -1)
        setUpArrow("arrow_2", 1)
    }

    private fun setUpArrow(name: String, step: Int) {
        val arrow = clip.clip(name)
        arrow.mouseTarget = object : MouseTarget {
            override fun onRollOver() = arrow.gotoAndStop("over")
            override fun onRollOut() = arrow.gotoAndStop("up")
            override fun onRelease() {
                val car = game.progress.getCar(playerId)
                game.progress.setCar(playerId, (car - 1 + step + carCount) % carCount + 1)
                show()
            }
        }
    }

    private fun show() = clip.clip("car_clip").gotoAndStop(game.progress.getCar(playerId))
}

// ---------------------------------------------------------------- in-game display

class LevelDisplay(game: Game, clip: MovieClip) : GameScript(game, clip) {
    init {
        clip.gotoAndStop(if (game.selectedLevel > LAST_NEW_LEVEL) 2 else 1)
    }

    fun displayLevel() {
        val level = game.selectedLevel
        clip.text("level_text").text = "level ${pad(if (level > LAST_NEW_LEVEL) level - LAST_NEW_LEVEL else level, 2)}"
    }
}

class MessageDisplay(game: Game, clip: MovieClip) : GameScript(game, clip) {
    /** The message stays on screen. */
    var fixed = false
        private set

    fun displayMessage(text: String, fixed: Boolean) {
        this.fixed = fixed
        clip.clip("message_clip").text("message_text").text = text
        clip.gotoAndPlay(2)
    }
}

class PopUpHolder(game: Game, clip: MovieClip) : GameScript(game, clip) {
    /** Id of the popup on screen, or null. */
    var shown: String? = null
        private set

    fun displayPopUp(id: String) {
        shown = id
        game.engine.pauseGame()
        clip.gotoAndPlay(2)
    }
    fun hidePopUp() {
        shown = null
        clip.gotoAndPlay("out")
    }
}

private const val FRAMES_PER_TICK = 8

/** Counts down from 999; what is left multiplies the passengers saved. */
class Timer(game: Game, clip: MovieClip) : GameScript(game, clip) {
    var timeLeft = 999
        private set
    private var frames = 0
    private var running = false
    private var stopped = false

    fun startTimer() {
        running = true
    }
    fun stopTimer() {
        running = false
        stopped = true
    }
    fun setPaused(paused: Boolean) {
        running = !paused && !stopped && timeLeft > 0
    }

    override fun onEnterFrame() {
        if (!running || ++frames < FRAMES_PER_TICK) return
        frames = 0
        timeLeft--
        clip.text("timer_text").text = pad(timeLeft, 3)
        if (timeLeft == 0) running = false
    }
}

private const val FULL_OXYGEN = 125
private const val FRAMES_PER_BREATH = 5

class OxygenMeter(game: Game, clip: MovieClip) : GameScript(game, clip) {
    var active = false
        private set
    private var oxygen = FULL_OXYGEN
    private var frames = 0
    private var empty = false

    fun showMeter() {
        oxygen = FULL_OXYGEN
        active = true
        clip.gotoAndPlay("show")
    }
    fun hideMeter() {
        active = false
        clip.gotoAndPlay("hide")
    }

    fun main() {
        if (empty) return
        if (++frames == FRAMES_PER_BREATH) {
            frames = 0
            oxygen--
        }
        val gauge = clip.clip("clip")
        if (oxygen <= 0) {
            empty = true
            game.engine.suddenDrown(viewId(clip.parentClip))
            for (part in listOf("bar", "end", "left_end")) gauge.clip(part).visible = false
            return
        }
        gauge.clip("bar").width = oxygen.toDouble()
        gauge.clip("end").x = oxygen + 6.0
        gauge.clip("text_mask").width = oxygen + 7.0
    }
}

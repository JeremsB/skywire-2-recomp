package fr.jerem.skywire2.game

import fr.jerem.skywire2.platform.AudioOutput
import fr.jerem.skywire2.platform.Behaviours
import fr.jerem.skywire2.platform.Movie
import fr.jerem.skywire2.platform.MovieClip
import fr.jerem.skywire2.platform.Player
import fr.jerem.skywire2.platform.Script
import kotlin.random.Random

object Keys {
    const val SPACE = 32
    const val UP = 38
    const val DOWN = 40
    const val W = 87
    const val S = 83
}

private const val INTRO_BUTTON = 2349
private val NITROME_BUTTONS = listOf(2327, 2381, 2407)

/** One session of the game: state shared by the screens and the running level, plus the player that hosts them. */
class Game(
    movie: Movie,
    private val levels: Map<Int, LevelData>,
    private val trackShapes: Map<String, DoubleArray>,
    audio: AudioOutput,
    val progress: Progress,
    private val random: Random = Random.Default,
    openNitrome: () -> Unit = {},
) {
    var playerNum = 1
    var selectedLevel = 1
    lateinit var level: Level
        private set
    var paused = false
    var score = 0

    /** Outcome of the last level, for its result popup. */
    var livesLeft = 0
    var timeLeft = 0
    var winner = 0

    /** Two-player victories, by player id. */
    val wins = mutableMapOf(1 to 0, 2 to 0)

    val player: Player = Player(
        movie,
        Behaviours(
            scripts = symbolScripts(this),
            frameScripts = timelineScripts(this),
            // Crumbling wire animations all end the same way.
            otherFrames = { c ->
                c.parentClip.scriptAs<TrackClip>().finishBreak()
                c.stop()
            },
            // The full-screen button of the intro skips it; the others are links to Nitrome.
            buttonActions = mapOf(INTRO_BUTTON to { goTo("pre_title_screen") }) + NITROME_BUTTONS.associateWith { openNitrome },
        ),
        audio,
    )

    val root: MovieClip get() = player.root
    val engine get() = root.clip("game_holder").scriptAs<GameEngine>()
    val music get() = root.clip("mc").scriptAs<MusicController>()
    val sfx get() = root.clip("sfx").scriptAs<SfxManager>()
    val popups get() = root.clip("popup_holder").scriptAs<PopUpHolder>()
    fun timer(playerId: Int) = root.clip("timer_$playerId").scriptAs<Timer>()

    /** Players to control on the current screen; 0 outside a level. */
    val controlledPlayers get() = if (root.clipOrNull("game_holder") != null) playerNum else 0

    fun loadLevel() {
        level = Level(levels.getValue(selectedLevel), trackShapes)
    }

    fun randomInt(n: Int) = (random.nextDouble() * n).toInt()

    /** Changes screen behind the curtain. */
    fun goTo(screen: String) = root.clip("tt").scriptAs<Transition>().doTween(screen)

    fun leaveLevel(screen: String) {
        music.startMenuMusic()
        popups.hidePopUp()
        goTo(screen)
    }

    fun resumeLevel() {
        engine.unpauseGame()
        popups.hidePopUp()
    }

    /** Opens the pause popup if a level is in play. */
    fun interrupt() {
        if (controlledPlayers > 0 && !paused) popups.displayPopUp("game_paused")
    }

    /** Android's back action. False when there is no screen to go back to. */
    fun back(): Boolean {
        if (root.clipOrNull("tt")?.frame != 1) return true
        if (controlledPlayers > 0) {
            when (popups.shown) {
                null -> interrupt()
                "game_paused", "game_help" -> resumeLevel()
                else -> leaveLevel("level_select")
            }
            return true
        }
        val previous = PREVIOUS_SCREENS.entries.find { (screen) -> player.library.frame(root.id, screen) == root.frame } ?: return false
        goTo(previous.value)
        return true
    }

    private companion object {
        val PREVIOUS_SCREENS = mapOf(
            "level_select" to "game_select",
            "game_select" to "title_screen",
            "help" to "title_screen",
            "credits" to "title_screen",
            "scores" to "title_screen",
            "submit_score" to "title_screen",
        )
    }
}

abstract class GameScript(protected val game: Game, clip: MovieClip) : Script(clip)

fun pad(n: Int, size: Int) = n.toString().padStart(size, '0')

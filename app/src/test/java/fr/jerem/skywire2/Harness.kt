package fr.jerem.skywire2

import fr.jerem.skywire2.game.CableCar
import fr.jerem.skywire2.game.Game
import fr.jerem.skywire2.game.LevelData
import fr.jerem.skywire2.game.Progress
import fr.jerem.skywire2.game.Store
import fr.jerem.skywire2.platform.AudioOutput
import fr.jerem.skywire2.platform.Movie
import fr.jerem.skywire2.platform.MovieClip
import fr.jerem.skywire2.platform.Node
import fr.jerem.skywire2.platform.Voice
import java.io.File
import kotlin.random.Random

private fun asset(name: String) = File("src/main/assets/$name").readText()
private val movie by lazy { Movie.parse(asset("movie.json")) }
private val levels by lazy { Movie.json.decodeFromString<Map<Int, LevelData>>(asset("levels.json")) }
private val tracks by lazy { Movie.json.decodeFromString<Map<String, DoubleArray>>(asset("tracks.json")) }

object Silence : AudioOutput, Voice {
    override fun play(id: String, loop: Boolean, volume: Double) = this
    override fun stop() = Unit
    override fun setVolume(volume: Double) = Unit
}

class MemoryStore(private var document: String? = null) : Store {
    override fun read() = document
    override fun write(document: String) {
        this.document = document
    }
}

/** A booted game without a device. */
fun boot(store: Store = MemoryStore(), random: Random = Random(1), openNitrome: () -> Unit = {}) =
    Game(movie, levels, tracks, Silence, Progress(store), random, openNitrome).also { it.player.start() }

fun Game.run(frames: Int) = repeat(frames) { player.tick() }

fun Game.until(what: String, frames: Int, condition: () -> Boolean) {
    repeat(frames) {
        if (condition()) return
        player.tick()
    }
    error("$what not reached in $frames frames")
}

/** Boots straight into a level and runs until the players have control. */
fun startLevel(level: Int, playerNum: Int = 1, random: Random = Random(1)): Game {
    val game = boot(random = random)
    game.run(60)
    game.selectedLevel = level
    game.playerNum = playerNum
    game.root.gotoAndStop("load_game")
    game.run(1)
    game.until("go", 400) { !game.paused }
    return game
}

val Game.car: CableCar get() = engine.cars[0]

fun Game.isOn(screen: String) = root.frame == player.library.frame(root.id, screen) && root.clip("tt").frame == 1
fun Game.reach(screen: String) = until(screen, 500) { isOn(screen) }

fun MovieClip.symbol(linkage: String) = clips().first { player.library.linkageOf(it.id) == linkage }

/** Clicks the first point of a node that the mouse can actually reach. */
fun Game.click(node: Node) {
    val box = node.bounds(node.world())
    var y = box.y0 + 2
    while (y < box.y1) {
        var x = box.x0 + 2
        while (x < box.x1) {
            if (root.pick(x, y) === node) {
                player.mouseDown(x, y)
                player.mouseUp(x, y)
                return
            }
            x += 4
        }
        y += 4
    }
    error("${node.name} cannot be clicked")
}

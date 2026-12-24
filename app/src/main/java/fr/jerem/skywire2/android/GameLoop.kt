package fr.jerem.skywire2.android

import android.content.Context
import android.graphics.BitmapFactory
import android.view.SurfaceHolder
import fr.jerem.skywire2.game.Game
import fr.jerem.skywire2.game.LevelData
import fr.jerem.skywire2.game.Progress
import fr.jerem.skywire2.platform.Movie
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.locks.LockSupport
import kotlin.concurrent.thread

private const val MAX_CATCH_UP = 5
private const val MS = 1_000_000.0

/**
 * Owns the game and the only thread that touches it. The thread lives between [start] and [stop], which belong to
 * the main thread; the game itself is loaded once and survives in between.
 *
 * @param onLoaded called on the game thread before the first frame
 * @param onPlayersChanged called on the game thread with the number of players to control, 0 outside a level
 */
class GameLoop(
    private val context: Context,
    private val openNitrome: () -> Unit,
    private val onLoaded: () -> Unit,
    private val onPlayersChanged: (Int) -> Unit,
) {
    private data class Session(val game: Game, val sounds: SoundPlayer, val renderer: Renderer)

    private val inputs = ConcurrentLinkedQueue<(Game) -> Unit>()
    private var session: Session? = null
    private var thread: Thread? = null

    @Volatile
    private var running = false

    /** Runs [input] on the game thread, before its next frame. */
    fun post(input: (Game) -> Unit) {
        inputs += input
    }

    fun start(surface: SurfaceHolder) {
        if (thread != null) return
        running = true
        thread = thread(name = "game") { run(surface) }
    }

    /** Returns once the surface is no longer in use. */
    fun stop() {
        val stopping = thread ?: return
        running = false
        LockSupport.unpark(stopping)
        stopping.join()
        thread = null
    }

    fun release() {
        stop()
        session?.sounds?.release()
        session = null
    }

    private fun run(surface: SurfaceHolder) {
        val (game, sounds, renderer) = session ?: load().also {
            session = it
            onLoaded()
        }
        sounds.resume()
        draw(surface, renderer)

        val frame = game.player.frameMs * MS
        var players = -1
        var last = System.nanoTime()
        var due = 0.0
        while (running) {
            val now = System.nanoTime()
            due = minOf(due + (now - last), MAX_CATCH_UP * frame)
            last = now
            if (due < frame) {
                LockSupport.parkNanos((frame - due).toLong())
                continue
            }
            while (true) inputs.poll()?.invoke(game) ?: break
            while (due >= frame) {
                game.player.tick()
                due -= frame
            }
            draw(surface, renderer)
            if (game.controlledPlayers != players) {
                players = game.controlledPlayers
                onPlayersChanged(players)
            }
        }
        game.interrupt()
        sounds.pause()
    }

    private fun draw(surface: SurfaceHolder, renderer: Renderer) {
        val canvas = surface.lockHardwareCanvas() ?: return
        try {
            renderer.draw(canvas)
        } finally {
            surface.unlockCanvasAndPost(canvas)
        }
    }

    private fun load(): Session {
        fun text(name: String) = context.assets.open(name).bufferedReader().use { it.readText() }
        val movie = Movie.parse(text("movie.json"))
        val levels = Movie.json.decodeFromString<Map<Int, LevelData>>(text("levels.json"))
        val tracks = Movie.json.decodeFromString<Map<String, DoubleArray>>(text("tracks.json"))
        val atlas = context.assets.open("atlas.png").use { BitmapFactory.decodeStream(it)!! }
        val sounds = SoundPlayer(context, movie.sounds)
        val game = Game(movie, levels, tracks, sounds, Progress(PreferencesStore(context)), openNitrome = openNitrome)
        game.player.start()
        return Session(game, sounds, Renderer(movie, game.root, atlas))
    }
}

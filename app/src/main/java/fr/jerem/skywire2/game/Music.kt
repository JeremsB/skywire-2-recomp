package fr.jerem.skywire2.game

import fr.jerem.skywire2.platform.MovieClip
import fr.jerem.skywire2.platform.Player
import fr.jerem.skywire2.platform.Voice

private const val FADE_STEP = 0.1
private const val FADE_IN_MS = 60.0

/** Loops the current tune, with a muffled version in sync that takes over under water. */
class MusicController(game: Game, clip: MovieClip) : GameScript(game, clip) {
    private enum class Tune(val dry: String, val wet: String?, val fadeMs: Double) {
        MENU("menu_music", null, 60.0),
        GAME("game_music", "underwater_music", 30.0),
        BOSS("boss_music", "underwater_boss_music", 60.0),
    }

    private var tune: Tune? = null
    private var underwater = false
    private var volume = 0.0
    private var dry: Voice? = null
    private var wet: Voice? = null
    private var fading: Player.Timer? = null

    fun startMenuMusic() = play(Tune.MENU)
    fun startGameMusic() = play(Tune.GAME)
    fun startBossMusic() = play(Tune.BOSS)

    private fun play(next: Tune) {
        if (tune == next) return
        val first = tune == null
        tune = next
        if (!game.progress.musicOn) return
        if (first) start(1.0) else fade(-FADE_STEP, next.fadeMs) { start(0.0) }
    }

    private fun start(from: Double) {
        val tune = tune ?: return
        stopVoices()
        volume = from
        dry = loop(tune.dry)
        wet = tune.wet?.let(::loop)
        mix()
        if (from < 1) fade(FADE_STEP, FADE_IN_MS)
    }

    private fun loop(linkage: String) = game.player.run { audio.play(library.idOf(linkage).toString(), loop = true, volume = 0.0) }

    private fun fade(step: Double, ms: Double, done: () -> Unit = {}) {
        val player = game.player
        player.clearInterval(fading)
        fading = player.setInterval(ms) {
            volume = (volume + step).coerceIn(0.0, 1.0)
            mix()
            if (volume == 0.0 || volume == 1.0) {
                player.clearInterval(fading)
                done()
            }
        }
    }

    private fun mix() {
        val submerged = underwater && wet != null
        dry?.setVolume(if (submerged) 0.0 else volume)
        wet?.setVolume(if (submerged) volume else 0.0)
    }

    private fun stopVoices() {
        game.player.clearInterval(fading)
        dry?.stop()
        wet?.stop()
        dry = null
        wet = null
    }

    fun setUnderwater(on: Boolean) {
        underwater = on
        mix()
    }

    fun toggleMusic() {
        game.progress.musicOn = !game.progress.musicOn
        if (game.progress.musicOn) start(1.0) else stopVoices()
    }
}

/** Each sound effect is a child clip that plays its sound on frame 2. */
class SfxManager(game: Game, clip: MovieClip) : GameScript(game, clip) {
    fun playSound(name: String) {
        if (game.progress.sfxOn) clip.clip(name).gotoAndPlay(2)
    }
}

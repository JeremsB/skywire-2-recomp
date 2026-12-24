package fr.jerem.skywire2.game

import fr.jerem.skywire2.platform.MovieClip

/** One piece of wire. Breakable pieces are swapped for a crumbling copy that then falls. */
class TrackClip(game: Game, clip: MovieClip) : GameScript(game, clip) {
    /** Position in the wire; picks the end caps. */
    enum class Mode(val label: String) { START("start"), MIDDLE("middle"), END("end") }

    lateinit var piece: TrackPiece
        private set
    var wire = 0
        private set
    var broken = false
        private set
    var breakable = false
        private set
    private lateinit var mode: Mode
    private var breaking = false
    private var fallRotation = 0
    private var fallX = 0
    private var fallY = 1

    fun init(piece: TrackPiece, wire: Int, mode: Mode, breaking: Boolean) {
        this.piece = piece
        this.wire = wire
        this.mode = mode
        this.breaking = breaking
        breakable = piece.breakable && !breaking
        clip.gotoAndStop(mode.label + if (breaking) "_breaking" else if (breakable) "_break" else "")
    }

    fun startBreak() {
        if (breaking) return
        val holder = clip.parentClip.parentClip.clip("breaking_track_holder")
        val copy = holder.attachMovie(piece.linkage, clip.name, holder.nextHighestDepth(), clip.x, clip.y)
        copy!!.scriptAs<TrackClip>().init(piece, wire, mode, true)
        clip.gotoAndStop("off")
        breaking = true
    }

    /** Called by the crumbling animation, on the falling copy. */
    fun finishBreak() {
        fallRotation = if (game.randomInt(2) == 1) 1 else -1
        fallX = if (game.randomInt(2) == 1) 1 else -1
        game.engine.fallingTracks += this
        clip.parentClip.parentClip.clip("track_holder").clip(clip.name).scriptAs<TrackClip>().broken = true
    }

    fun fall() {
        clip.moveTo(clip.x + fallX, clip.y + fallY)
        clip.rotation += fallRotation
        fallY++
        if (clip.y > game.level.height) {
            game.engine.fallingTracks -= this
            clip.removeMovieClip()
        }
    }
}

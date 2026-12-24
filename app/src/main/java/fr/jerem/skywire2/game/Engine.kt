package fr.jerem.skywire2.game

import fr.jerem.skywire2.platform.MovieClip
import fr.jerem.skywire2.platform.Node
import kotlin.math.max

private val BOSS_LEVELS = listOf(10, 20, 30)
private const val WATER_TILE = 68
private const val WHALE_ID = 54
private const val SIGN_ID = 140

/** Creatures looked up by clip name in each view, by the car or the engine. */
enum class Creature(vararg val objectIds: Int) {
    BIRD(24),
    BIG_BIRD(25),
    PARROT(53),
    WHALE(WHALE_ID),
    COBRA(56),
    FLIP_WHALE(57),
    RHINO(77, 78),
    LEFT_KANGAROO(83),
    RIGHT_KANGAROO(84),
    EGG(127),
    /** Moved by their own main() every frame, like the bats. */
    MOVER(36, 37, 38, 39, 59, 60, 73, 74, 75, 85, 86, 122, 123),
    CROC,
}

/** Animations inside an object that a pause has to freeze. */
private val ANIMATIONS = listOf(
    "anim", "anim.snake.head_1", "anim.snake.head_2", "anim.chick", "anim.red.key", "anim.grey.key", "anim.group_1.anim",
    "anim.group_1.anim.group_2.anim", "anim.group_1.anim.group_2.anim.group_3.anim", "anim.key", "anim.tortoise",
    "anim.head.handle", "anim.anim", "anim.anim.tail", "anim.fly", "anim.feathers", "anim.anim.claw_1", "anim.anim.claw_2",
    "car.anim", "anim.fish", "anim.anim.crab_body",
).map { it.split('.') }

/** Player number of a game_1 / game_2 view. */
fun viewId(view: MovieClip) = view.name.removePrefix("game_").toInt()

class GameEngine(game: Game, clip: MovieClip) : GameScript(game, clip) {
    private val creatures = Creature.entries.associateWith { ArrayList<String>() }
    fun names(kind: Creature): List<String> = creatures.getValue(kind)

    var cars = emptyList<CableCar>()
        private set
    val fallingTracks = LinkedHashSet<TrackClip>()

    /** Ids of players whose passengers are walking off to the exit. */
    val exiting = HashSet<Int>()

    /** Passengers on board, by seat; the same for both cars. */
    var people = emptyList<Int>()
        private set

    /** Direction of the wire at the finish. */
    var endDir = 0
        private set
    private var views = emptyList<MovieClip>()

    fun init() {
        val root = game.root
        clip.gotoAndStop(game.playerNum)
        endDir = game.level.tracks.last().last().dir

        val seated = LinkedHashSet<Int>()
        while (seated.size < 3) seated += game.randomPerson()
        people = seated.toList()

        views = (1..game.playerNum).map { clip.clip("game_$it") }
        for (view in views) buildView(view)
        cars = views.mapIndexed { i, view -> CableCar(game, i + 1, view, views.getOrNull(1 - i), people) }
        if (game.playerNum == 1) views[0].clip("oxygen_meter").y = 375.0

        game.timer(1).startTimer()
        if (game.playerNum == 2) game.timer(2).startTimer()
        else root.clip("timer_2").visible = false
        pauseGame()
        root.clip("buttoncover").y = 25.0
        scroll()
        if (game.selectedLevel in BOSS_LEVELS) game.music.startBossMusic() else game.music.startGameMusic()
        root.clip("level_display").scriptAs<LevelDisplay>().displayLevel()
        root.clipOrNull("loading_clip")?.gotoAndPlay("out")
    }

    override fun onEnterFrame() {
        if (cars.isNotEmpty() && !game.paused) main()
    }

    // ---- level construction

    private fun buildView(view: MovieClip) {
        val level = game.level
        val content = view.clip("content_holder")
        view.clip("background_holder").gotoAndStop(level.background)
        for (layer in listOf("foreground_holder", "top_foreground_holder")) view.clip(layer).clip("clip").gotoAndStop(level.background)

        // Both views get the same names: listing them once is enough.
        val first = viewId(view) == 1
        fun list(kind: Creature, name: String) {
            if (first) creatures.getValue(kind) += name
        }

        buildTracks(content)
        val objects = content.clip("object_holder")
        for (o in level.objects) {
            val holder = if (o.id == WHALE_ID) content.clip("whale_holder") else objects
            val name = attach(holder, "object_${o.id}", o.x, o.y)
            Creature.entries.find { o.id in it.objectIds }?.let { list(it, name) }
        }
        buildWater(view)
        for (start in level.bats) {
            val name = attach(objects, "bat")
            objects.clip(name).scriptAs<Bat>().init(start)
            list(Creature.MOVER, name)
        }
        val crocs = content.clip("croc_holder")
        for (start in level.crocs) {
            val name = attach(crocs, "croc")
            crocs.clip(name).scriptAs<Croc>().init(start)
            list(Creature.CROC, name)
        }
        val decor = content.clip("bg_holder")
        for (o in level.decor) {
            val name = attach(decor, "object_${o.id}", o.x, o.y)
            // The start sign shows each player their own keys.
            if (o.id == SIGN_ID) decor.clip(name).clip("anim").clip("sign_text").gotoAndStop(viewId(view))
        }
    }

    private fun attach(holder: MovieClip, linkage: String, x: Int = 0, y: Int = 0): String {
        val depth = holder.nextHighestDepth()
        val name = "object_$depth"
        holder.attachMovie(linkage, name, depth, x.toDouble(), y.toDouble())
        return name
    }

    private fun buildTracks(content: MovieClip) {
        val level = game.level
        val holder = content.clip("track_holder")
        level.tracks.forEachIndexed { wire, pieces ->
            pieces.forEachIndexed { i, piece ->
                val depth = holder.nextHighestDepth()
                piece.name = "track_$depth"
                val mode = if (i == 0) TrackClip.Mode.START else if (i == pieces.lastIndex) TrackClip.Mode.END else TrackClip.Mode.MIDDLE
                holder.attachMovie(piece.linkage, piece.name, depth, piece.x, piece.y)!!.scriptAs<TrackClip>().init(piece, wire, mode, false)
            }
        }
        val first = level.tracks[0][0]
        val forward = first.dir == 0
        holder.attachMovie("track_start_${first.dir}", "track_start", holder.nextHighestDepth(), first.x + (if (forward) 390 else -390), first.y)

        val end = level.wires.last().last()
        content.clip("level_end").run {
            gotoAndStop("dir_$endDir")
            moveTo(end.x, end.y)
        }
        val start = level.wires[0][0]
        content.clip("level_start").run {
            gotoAndStop("dir_${first.dir}")
            moveTo(start.x + (if (forward) 15 else -49), start.y + 25)
        }
    }

    private fun buildWater(view: MovieClip) {
        val level = game.level
        val suffix = if (level.hasWater) "_numeric" else ""
        val y = level.waterPos.toDouble()
        val front = view.clip("water_holder").attachMovie("water_line$suffix", "water_line", 1, 0.0, y)!!
        val back = view.clip("water_bg_holder").attachMovie("water_bg$suffix", "water_bg", 2, 0.0, y)!!
        if (level.hasWater) for (water in listOf(front, back)) water.clip("water_fill").height = level.height + 100.0
        view.clip("foreground_holder").clip("clip").y = (if (level.hasWater) level.waterPos else level.height) * 0.5
        view.clip("top_foreground_holder").clip("clip").y = -30.0
        view.clip("water_splash_holder").attachMovie("water_splash", "water_splash", 1, 0.0, y)
    }

    // ---- frame loop

    private fun main() {
        for (car in cars) car.main()
        for (track in fallingTracks.toList()) track.fall()
        scroll()
        for (view in views) {
            val content = view.clip("content_holder")
            val objects = content.clip("object_holder")
            val crocs = content.clip("croc_holder")
            for (name in names(Creature.MOVER)) objects.clip(name).scriptAs<Mover>().main()
            for (name in names(Creature.CROC)) crocs.clip(name).scriptAs<Croc>().main()
            for (bubble in content.clip("bubble_holder").clips()) bubble.scriptAs<Bubble>().main()
        }
    }

    private fun scroll() {
        val level = game.level
        val single = game.playerNum == 1
        val minY = if (single) 400.0 - (level.height + 90) else 100.0 - (level.height - 25)
        views.forEachIndexed { i, view ->
            val car = cars[i]
            val x = 275 - car.x
            val y = max((if (single) 175 else 75) - car.y, minY)
            val contentX = round(x)
            val contentY = round(y)
            view.clip("content_holder").moveTo(contentX, contentY)
            view.clip("water_splash_holder").moveTo(contentX, contentY)

            val sky = view.clip("background_holder")
            sky.moveTo(wrap(round(x * 0.25), sky.width * 0.5), wrap(round(y * 0.25), sky.height * 0.5))
            for (name in listOf("foreground_holder", "top_foreground_holder")) {
                val layer = view.clip(name)
                layer.moveTo(wrap(round(x * 0.5), layer.width * 0.5), round(y * 0.5))
            }
            view.clip("water_holder").moveTo(contentX % WATER_TILE, contentY)
            view.clip("water_bg_holder").moveTo(contentX % WATER_TILE, contentY)
        }
    }

    /** Shifts a scrolling layer by whole tiles into [-tile, 0]. */
    private fun wrap(start: Double, tile: Double): Double {
        var offset = start
        while (offset < -tile) offset += tile
        while (offset > 0) offset -= tile
        return offset
    }

    // ---- pause

    fun pauseGame() = setPaused(true)
    fun unpauseGame() = setPaused(false)

    private fun setPaused(paused: Boolean) {
        game.paused = paused
        for (id in 1..2) game.timer(id).setPaused(paused)
        val act = { clip: MovieClip? -> clip?.setPlaying(!paused) ?: Unit }
        for (view in views) {
            act(view.clip("water_bg_holder").clip("water_bg"))
            act(view.clip("water_holder").clip("water_line"))
            val content = view.clip("content_holder")
            for (o in content.clip("object_holder").clips()) {
                for (path in ANIMATIONS) act(path.fold<String, Node?>(o) { c, name -> (c as? MovieClip)?.child(name) } as? MovieClip)
                (o.script as? Freezable)?.freezeParts(act)
            }
            for (name in names(Creature.CROC)) act(content.clip("croc_holder").clip(name).clip("anim"))
        }
    }

    /** The start animation of a car reached "ready" / "go"; the first view speaks for both. */
    fun ready(viewId: Int) {
        if (viewId != 1) return
        for (car in cars) car.message("ready?")
        game.sfx.playSound("ready")
    }
    fun go(viewId: Int) {
        if (viewId != 1) return
        for (car in cars) car.message("go!")
        game.sfx.playSound("go")
        unpauseGame()
        game.root.clip("buttoncover").y = -25.0
    }

    // ---- outcome

    fun opponentOf(car: CableCar) = cars.first { it !== car }
    fun suddenDrown(playerId: Int) = cars[playerId - 1].drown()
    fun finishFall(playerId: Int) = cars[playerId - 1].checkLives()

    /** The passengers of a car have left the screen. */
    fun finishExitPeople(playerId: Int) {
        exiting -= playerId
        if (game.playerNum == 2) {
            val car = cars[playerId - 1]
            car.message("level complete", true)
            val other = opponentOf(car)
            if (!other.finished || other.id in exiting) return
        }
        levelComplete()
    }

    fun levelComplete() {
        val level = game.selectedLevel
        game.progress.unlock(level + 1)
        showOutcome(
            when (level) {
                LAST_NEW_LEVEL -> "final_level_complete"
                TOTAL_LEVELS -> "very_final_level_complete"
                else -> "level_complete"
            },
        )
    }
    fun gameOver() = showOutcome("game_over")

    private fun showOutcome(popup: String) {
        game.popups.displayPopUp("${popup}_${game.playerNum}")
        game.music.setUnderwater(false)
    }
}

/** Halves go up, as the original does. */
internal fun round(v: Double) = Math.round(v).toDouble()

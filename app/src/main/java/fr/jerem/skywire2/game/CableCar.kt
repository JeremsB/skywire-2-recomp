package fr.jerem.skywire2.game

import fr.jerem.skywire2.platform.MovieClip
import fr.jerem.skywire2.platform.Node
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.sign

/** @property bleeds momentum over [max] is lost little by little instead of at once */
private class Drive(val acc: Int, val max: Int, val bleeds: Boolean = false)

private val FLAT = Drive(acc = 2, max = 40)
private val UPHILL = Drive(acc = 2, max = 20, bleeds = true)
private val DOWNHILL = Drive(acc = 1, max = 60)
private const val FRICTION = 1
private const val JUMP_BOOST = 1.5
private const val AIR_DRAG = 0.98
private const val MAX_FALL_SPEED = 15.0
private const val STUN_FRAMES = 40
private const val BUBBLE_FRAMES = 15
private const val CAR_HANG = 20
private const val SEAT_Y = 20
private val SEAT_X = listOf(8.5, 0.5, -7.5)
private val CAR_POINTS = List(25) { "c_${it + 1}" }
private val LINK_POINTS = List(14) { "c_${it + 1}" }
private val LANDING_POINTS = List(25) { "hit_${it + 1}" }
private val HIT_SOUNDS = listOf("ow", "ifeelsick", "mummy", "notagain", "notfair", "weee", "whyme")

/**
 * A player's cable car: rides the wires, jumps off their ends and loses a passenger on every hit.
 *
 * @param view the game_1 / game_2 clip this car is played in
 * @param otherView the opponent's view, where this car shows as a ghost
 * @param people passengers by seat
 */
class CableCar(private val game: Game, val id: Int, private val view: MovieClip, otherView: MovieClip?, private val people: List<Int>) {
    private val content = view.clip("content_holder")
    val car = content.clip("car")
    private val link = content.clip("link")
    private val ghostCar = otherView?.clip("content_holder")?.clip("car_ghost")
    private val ghostLink = otherView?.clip("content_holder")?.clip("link_ghost")
    private val wires = game.level.wires
    private val objects get() = content.clip("object_holder")
    private val upKey = if (id == 1) Keys.UP else Keys.W
    private val downKey = if (id == 1) Keys.DOWN else Keys.S

    /** Where the car is: a point of a wire, unless it is [jumping]. */
    var wire = 0
    var position = 0
    var speed = 0
    var jumping = false
    var x = 0.0
        private set
    var y = 0.0
        private set
    private var velocityX = 0.0
    private var velocityY = 0.0
    private var previousX = 0.0
    private var previousY = 0.0
    private var jumpX = 0.0
    private var jumpY = 0.0

    /** Piece the car jumped from; it does not land back on it. */
    private var lastPiece: String? = null

    var stunned = false
    var stunnedFrames = 0
    private var bubbleFrames = 0
    var lives = 3
        private set
    var levelComplete = false
        private set
    var gameOver = false
        private set
    val finished get() = levelComplete || gameOver

    /** Swallowed by a killer whale, until its animation closes on the car. */
    var isEaten = false
        private set
    private var crocGameOver = false

    init {
        val colour = game.progress.getCar(id)
        car.clip("car_clip").gotoAndStop(colour)
        if (ghostCar != null) ghostCar.clip("car_clip").gotoAndStop(colour)
        else for (ghost in listOf("car_ghost", "link_ghost")) content.clip(ghost).visible = false
        showPeople()
        follow()
    }

    fun main() {
        showPeople()
        if (finished) return
        if (jumping) {
            fly()
            checkLand()
            checkHits()
            checkEnemies()
            checkFallTooFar()
        } else {
            drive()
            move()
            follow()
            velocityX = link.x - previousX
            velocityY = link.y - previousY
            previousX = link.x
            previousY = link.y
            checkHits()
            checkEnemies()
        }
        checkUnderwater()
    }

    private fun showPeople() {
        people.forEachIndexed { i, person -> car.clipOrNull(PERSON[i])?.gotoAndStop(person) }
    }

    // ---- on the wire

    /** Slope seen when leaving the current point towards dir: > 0 goes down. */
    private fun slope(dir: Int): Double {
        val points = wires[wire]
        val next = points.getOrNull(position + dir) ?: return 0.0
        return next.y - points[position].y
    }

    private fun drive() {
        val key = if (game.player.isDown(upKey)) 1 else if (game.player.isDown(downKey)) -1 else 0
        if (key != 0) {
            val slope = slope(key)
            accelerate(key, if (slope < 0) UPHILL else if (slope > 0) DOWNHILL else FLAT)
        }
        if (slope(1) > 0) accelerate(1, DOWNHILL)
        else if (slope(-1) > 0) accelerate(-1, DOWNHILL)
        else speed -= speed.sign * min(FRICTION, abs(speed))
    }

    private fun accelerate(dir: Int, drive: Drive) {
        val faster = speed * dir + drive.acc
        // Momentum carries over a crest: climbing bleeds excess speed instead of clamping it.
        speed = dir * if (drive.bleeds && faster > drive.max) faster - (if (faster - drive.max >= 2) 2 else 1) else min(faster, drive.max)
    }

    private fun move() {
        val last = wires[wire].lastIndex
        position += speed
        val name = game.level.pieceNameAt(wire, position)
        val piece = name?.let { content.clip("track_holder").clip(it).scriptAs<TrackClip>() }
        if (piece?.broken == true) {
            velocityY = 2.0
            jump(name)
            return
        }
        if (piece?.breakable == true) piece.startBreak()
        if (position > last) {
            position = last
            if (wire == wires.lastIndex) completeLevel() else jump(game.level.pieceNameAt(wire, position))
        } else if (position <= 0) {
            position = 0
            if (wire == 0) speed = 0 else jump(game.level.pieceNameAt(wire, position))
        }
    }

    /** Puts the clips where the car is on its wire; a car that ran past a broken end stays put. */
    private fun follow() {
        val p = wires[wire].getOrNull(position) ?: return
        x = round(p.x)
        y = round(p.y)
        link.rotation = p.rotation
        updateClips()
    }

    private fun updateClips() {
        link.moveTo(x, y)
        car.moveTo(x, y + CAR_HANG)
        ghostLink?.moveTo(link.x, link.y)
        ghostLink?.rotation = link.rotation
        ghostCar?.moveTo(car.x, car.y)
    }

    // ---- in the air

    private fun jump(fromPiece: String?) {
        lastPiece = fromPiece
        jumpX = velocityX * JUMP_BOOST
        jumpY = velocityY * JUMP_BOOST
        jumping = true
    }

    private fun fly() {
        x += jumpX
        y += jumpY
        val rotation = link.rotation
        if (rotation % 10 != 0.0) link.rotation = rotation + 10 - rotation % 10
        else if (rotation != 0.0) link.rotation = rotation - rotation.sign * 10
        updateClips()
        jumpX *= AIR_DRAG
        if (abs(jumpX) <= 0.1) jumpX = 0.0
        jumpY = min(jumpY + 1, MAX_FALL_SPEED)
    }

    private fun checkLand() {
        for (clip in content.clip("track_holder").clips()) {
            val track = clip.script as? TrackClip ?: continue
            val hit = clip.child("hit") ?: continue
            if (clip.name == lastPiece || track.broken) continue
            val touches = LANDING_POINTS.any { name ->
                val p = link.child(name)
                p != null && hit.hitTest(content.x + link.x + p.x, view.y + content.y + link.y + p.y)
            }
            if (touches) landOn(track)
        }
    }

    private fun landOn(track: TrackClip) {
        val points = wires[track.wire]
        wire = track.wire
        position = (track.piece.start until track.piece.stop).minBy { abs(link.x - points[it].x) }
        jumping = false
        follow()
    }

    private fun checkFallTooFar() {
        if (car.y > game.level.height + 500) {
            beEaten()
            endGame()
        }
    }

    // ---- water

    private fun checkUnderwater() {
        if (!game.level.hasWater) return
        val meter = view.clip("oxygen_meter").scriptAs<OxygenMeter>()
        if (link.y <= game.level.waterPos) {
            if (meter.active) {
                meter.hideMeter()
                if (game.playerNum == 1) game.music.setUnderwater(false)
            }
            return
        }
        if (!meter.active) {
            meter.showMeter()
            val splash = view.clip("water_splash_holder").clip("water_splash")
            splash.x = link.x
            splash.gotoAndPlay(2)
            if (game.playerNum == 1) game.music.setUnderwater(true)
            return
        }
        meter.main()
        if (++bubbleFrames >= BUBBLE_FRAMES) {
            val holder = content.clip("bubble_holder")
            val depth = holder.nextHighestDepth()
            holder.attachMovie("bubble_anim_${game.randomInt(2) + 1}", "bubble_$depth", depth, car.x, car.y)
            bubbleFrames = 0
        }
    }

    fun drown() {
        message("people drowned!")
        game.sfx.playSound("ow")
        for (seat in lives downTo 1) throwOut(seat, content.clip("falling_person_$seat"))
        lives = 0
        car.gotoAndStop("lives_0")
        gameOver = true
        stunned = true
    }

    // ---- collisions

    /** True when any collision point of the car or its link satisfies test(x, y), in stage coordinates. */
    private inline fun touches(test: (Double, Double) -> Boolean): Boolean {
        for (part in 0..1) {
            val clip = if (part == 0) car else link
            val world = clip.world()
            for (name in if (part == 0) CAR_POINTS else LINK_POINTS) {
                val p = clip.child(name) ?: continue
                if (test(world.mapX(p.x, p.y), world.mapY(p.x, p.y))) return true
            }
        }
        return false
    }

    private fun checkHits() {
        if (stunned) {
            blink()
            return
        }
        val objects = objects
        if (touches { x, y -> objects.hitTest(x, y) }) hurt()
    }

    private fun blink() {
        stunnedFrames++
        car.alpha = if (stunnedFrames % 2 == 1) 1.0 else 0.1
        if (stunnedFrames >= STUN_FRAMES) {
            car.alpha = 1.0
            stunned = false
        }
    }

    fun hurt() {
        if (stunned) return
        message("lose life!")
        game.sfx.playSound(HIT_SOUNDS[game.randomInt(HIT_SOUNDS.size)])
        throwOut(lives, content.clip("falling_person"))
        lives--
        car.gotoAndStop("lives_$lives")
        if (lives == 0) gameOver = true
        stunnedFrames = 0
        stunned = true
    }

    private fun throwOut(seat: Int, clip: MovieClip) {
        clip.clipOrNull("person_clip")?.gotoAndStop(people[seat - 1])
        clip.moveTo(car.x + SEAT_X[seat - 1], car.y + SEAT_Y)
        clip.gotoAndPlay(2)
    }

    /** The last passenger has finished falling. */
    fun checkLives() {
        if (lives == 0 && !crocGameOver) endGame()
    }

    fun beEaten() {
        lives = 0
        car.gotoAndStop("eaten")
        link.gotoAndStop("eaten")
    }

    /** Area relative to a creature's origin, bounds excluded. */
    private class Zone(val left: Int, val right: Int, val top: Int, val bottom: Int) {
        fun contains(dx: Double, dy: Double) = dx > left && dx < right && dy > top && dy < bottom
    }

    private fun near(clip: Node, zone: Zone) = zone.contains(car.x - clip.x, car.y - clip.y)

    private inline fun <reified T> trigger(kind: Creature, zone: Zone, action: (T) -> Unit) {
        val objects = objects
        for (name in game.engine.names(kind)) {
            val clip = objects.clip(name)
            if (near(clip, zone)) action(clip.scriptAs<T>())
        }
    }

    private fun checkEnemies() {
        checkBirds()
        checkWhales()
        checkCrocs()
        trigger<Parrot>(Creature.PARROT, Zone(-40, 40, -120, 60)) { it.fly() }
        for (name in game.engine.names(Creature.RHINO)) {
            val clip = objects.clip(name)
            val rhino = clip.scriptAs<Rhino>()
            if (near(clip, if (rhino.facing == 1) RHINO_RIGHT else RHINO_LEFT)) rhino.startCharge()
        }
        trigger<Cobra>(Creature.COBRA, Zone(-60, 60, -74, 0)) { it.startDance() }
        trigger<Egg>(Creature.EGG, Zone(-30, 30, -150, 0)) { it.hatch() }
        trigger<Kangaroo>(Creature.LEFT_KANGAROO, Zone(-125, 50, -150, 30)) { it.fire() }
        trigger<Kangaroo>(Creature.RIGHT_KANGAROO, Zone(-50, 125, -150, 30)) { it.fire() }
    }

    private fun checkBirds() {
        val objects = objects
        fun check(kind: Creature, zone: Zone, bombs: List<Int>) = game.engine.names(kind).forEachIndexed { i, name ->
            val bird = objects.clip(name)
            val prefix = "bomb_${kind.name}_$i"
            // One salvo at a time.
            if (!near(bird, zone) || objects.child("${prefix}_0") != null) return@forEachIndexed
            bird.gotoAndStop("poo")
            bombs.forEachIndexed { k, dx -> objects.attachMovie("bomb", "${prefix}_$k", objects.nextHighestDepth(), bird.x + dx, bird.y + 5) }
        }
        check(Creature.BIRD, Zone(-30, 30, 0, 150), listOf(0))
        check(Creature.BIG_BIRD, Zone(-45, 45, 0, 150), listOf(-22, 2, 25))
    }

    private fun checkWhales() {
        val objects = objects
        game.engine.names(Creature.FLIP_WHALE).firstOrNull { near(objects.clip(it), FLIP_WHALE_ZONE) }
            ?.let { objects.clip(it).scriptAs<KillerWhaleFlip>().launch() }
        val whales = game.engine.names(Creature.WHALE)
        if (whales.isEmpty()) return
        val holder = content.clip("whale_holder")
        whales.firstOrNull { near(holder.clip(it), WHALE_ZONE) }?.let { holder.clip(it).scriptAs<KillerWhale>().launch() }
        if (touches { x, y -> holder.hitTest(x, y) }) isEaten = true
    }

    private fun checkCrocs() {
        val names = game.engine.names(Creature.CROC)
        if (names.isEmpty() || gameOver) return
        val anims = names.map { content.clip("croc_holder").clip(it).clip("anim") }
        fun touchesAny(part: String) = anims.mapNotNull { it.child(part) }.let { parts -> touches { x, y -> parts.any { it.hitTest(x, y) } } }
        if (touchesAny("hit")) {
            beEaten()
            endGame()
            crocGameOver = true
        } else if (!stunned && (touchesAny("top_jaw_hit") || touchesAny("bottom_jaw_hit"))) hurt()
    }

    // ---- outcome

    fun message(text: String, fixed: Boolean = false) {
        val suffix = if (game.playerNum == 1) "" else "_$id"
        game.root.clip("message_display$suffix").scriptAs<MessageDisplay>().displayMessage(text, fixed)
    }

    private fun completeLevel() {
        val engine = game.engine
        for (name in engine.names(Creature.CROC)) content.clip("croc_holder").clip(name).scriptAs<Croc>().finish()
        levelComplete = true
        exitPeople()
        val timer = game.timer(id)
        timer.stopTimer()
        if (game.playerNum == 1 || !engine.opponentOf(this).levelComplete) {
            if (game.playerNum == 2) game.wins[id] = game.wins.getValue(id) + 1
            game.winner = id
            game.livesLeft = lives
            game.timeLeft = timer.timeLeft
        }
        message("well done!")
        game.sfx.playSound("welldone")
    }

    private fun exitPeople() {
        if (lives <= 0) return
        car.alpha = 1.0
        stunned = false
        car.gotoAndPlay("exit_${lives}_${game.engine.endDir}")
        content.clip("level_end").clipOrNull("finish_flag")?.gotoAndPlay(2)
        game.engine.exiting += id
    }

    fun endGame() {
        val engine = game.engine
        gameOver = true
        game.timer(id).stopTimer()
        if (game.playerNum == 1) {
            engine.gameOver()
            return
        }
        message("game over", true)
        val other = engine.opponentOf(this)
        if (!other.finished || other.id in engine.exiting) return
        if (other.gameOver) engine.gameOver() else engine.levelComplete()
    }

    private companion object {
        val PERSON = listOf("person_1", "person_2", "person_3")
        val RHINO_RIGHT = Zone(0, 300, -120, 20)
        val RHINO_LEFT = Zone(-300, 0, -120, 20)
        val FLIP_WHALE_ZONE = Zone(-50, 50, -240, 0)
        val WHALE_ZONE = Zone(-40, 40, -120, 0)
    }
}

package fr.jerem.skywire2.game

import fr.jerem.skywire2.platform.MovieClip
import fr.jerem.skywire2.platform.Tint
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.sign
import kotlin.math.sin

/** Creature moved by its script on every frame of a running level. */
abstract class Mover(game: Game, clip: MovieClip) : GameScript(game, clip) {
    /** Car of the view this instance is shown in. */
    protected val car get() = clip.parentClip.parentClip.clip("car")

    abstract fun main()
}

/** Creature with parts, besides the usual animations, to freeze during a pause. */
interface Freezable {
    fun freezeParts(act: (MovieClip?) -> Unit)
}

/** Crosses the level; its timeline says which way. */
interface Directed {
    var dir: Int
}

/** Bees (object 37, 38) cross the level and wrap around. */
class Bee(game: Game, clip: MovieClip) : Mover(game, clip), Directed {
    override var dir = 0

    override fun main() {
        clip.x += 3 * dir
        if (dir == -1 && clip.x <= 0) clip.x = game.level.width.toDouble()
        else if (dir == 1 && clip.x >= game.level.width) clip.x = 0.0
    }
}

class Octopus(game: Game, clip: MovieClip) : Mover(game, clip), Directed {
    override var dir = 0

    override fun main() {
        clip.x += 3 * dir
        val width = clip.width
        val far = game.level.width + width + 275
        if (dir == -1 && clip.x <= -width) clip.x = far
        else if (dir == 1 && clip.x >= far) clip.x = -width - 275
    }
}

class Butterfly(game: Game, clip: MovieClip) : Mover(game, clip) {
    override fun main() {
        clip.y--
        if (clip.y <= -clip.height) clip.y = game.level.height + clip.height
    }
}

class Panda(game: Game, clip: MovieClip) : Mover(game, clip) {
    override fun main() {
        clip.y += 3
        if (clip.y >= game.level.height + clip.height * 2) clip.y = -clip.height
    }
}

/** Panther and vulture track the car on one axis. */
class Panther(game: Game, clip: MovieClip) : Mover(game, clip) {
    override fun onLoad() = main()
    override fun main() {
        clip.y = car.y + 180
    }
}

class Vulture(game: Game, clip: MovieClip) : Mover(game, clip) {
    override fun onLoad() = main()
    override fun main() {
        clip.x = car.x
    }
}

/** Homes in on the car, turning two degrees a frame. */
class Elephant(game: Game, clip: MovieClip) : Mover(game, clip) {
    private var heading = 0L

    override fun main() {
        val toCar = atan2(clip.y - car.y, clip.x - car.x) * 180 / PI + 180
        turnTowards(Math.round(toCar + 90))
        val angle = (heading - 90) * PI / 180
        clip.moveTo(clip.x + 2 * cos(angle), clip.y + 2 * sin(angle))
        clip.clip("anim").rotation = toCar
    }

    private fun turnTowards(target: Long) {
        if (heading == target) return
        val direct = abs(heading - target) <= 180
        heading += if ((heading < target) == direct) 2 else -2
        heading = (heading + 360) % 360
    }
}

private const val DUCK_TURN_DISTANCE = 80
private const val DUCK_SLOW_DISTANCE = 200

/** Chases the car along the surface and dives when it passes underneath. */
class RubberDucky(game: Game, clip: MovieClip) : Mover(game, clip) {
    private var diving = false
    private var dir = -1
    private var shown: String? = null

    override fun main() {
        if (diving) return
        val offset = car.x - clip.x
        val distance = abs(offset)
        if (distance > DUCK_TURN_DISTANCE) dir = offset.sign.toInt()
        display()
        clip.x += (if (distance <= DUCK_SLOW_DISTANCE) 2 else 4) * dir
        if (abs(car.x - clip.x) < 50 && car.y > clip.y + 20 && car.y < clip.y + 350) {
            diving = true
            display()
        }
    }

    fun finishDive() {
        diving = false
        display()
    }

    private fun display() {
        val frame = "${if (diving) "dive" else "swim"}_${if (dir == -1) "left" else "right"}"
        if (frame != shown) clip.gotoAndStop(frame)
        shown = frame
    }
}

/** Runs along the first wire, like the cars, from a point behind its start. */
abstract class WireRunner(game: Game, clip: MovieClip) : Mover(game, clip) {
    protected val wire get() = game.level.wires[0]
    protected var position = 0
        private set
    var done = false
        private set

    fun init(start: Int) {
        position = start
        follow()
    }

    override fun main() {
        if (done) return
        position += 10
        if (position >= wire.lastIndex) finish() else follow()
    }

    protected abstract fun follow()

    open fun finish() {
        done = true
    }
}

class Bat(game: Game, clip: MovieClip) : WireRunner(game, clip) {
    override fun follow() {
        clip.visible = position >= 0
        if (!clip.visible) return
        val p = wire[position]
        clip.moveTo(p.x, p.y)
        clip.clip("link").rotation = p.rotation
        if (position == 0) show("appear")
    }

    override fun finish() {
        super.finish()
        show("smoke")
    }

    private fun show(label: String) {
        clip.clip("car").gotoAndStop(label)
        clip.clip("link").gotoAndStop(label)
    }
}

class Croc(game: Game, clip: MovieClip) : WireRunner(game, clip) {
    override fun follow() {
        val p = wire[position.coerceAtLeast(0)]
        clip.moveTo(p.x + min(0, position) * 0.25, p.y)
        if (position >= 0) clip.clip("anim").rotation = p.rotation
    }

    override fun finish() {
        super.finish()
        clip.clip("anim").stop()
    }
}

class Bomb(game: Game, clip: MovieClip) : GameScript(game, clip) {
    private var speed = 1.0

    override fun onEnterFrame() {
        clip.clip("anim").setPlaying(!game.paused)
        if (game.paused) return
        clip.y += speed
        speed *= 1.1
        if (clip.y > game.level.height + 100) clip.removeMovieClip()
    }
}

/** Rises by jumping up one animation length each time its loop ends. */
class Bubble(game: Game, clip: MovieClip) : GameScript(game, clip) {
    fun restart(rise: Double) {
        clip.y -= rise
        clip.gotoAndPlay(1)
    }

    fun main() {
        val view = clip.parentClip.parentClip.parentClip
        val mask = view.parentClip.child(if (game.playerNum == 1) "mask_1" else "mask_2_${viewId(view)}")
        val onScreen = mask == null || clip.hitTest(mask)
        val waves = view.clip("water_holder").clip("water_line").clip("water_front").clip("waves")
        if (!onScreen || clip.hitTest(waves)) clip.removeMovieClip()
    }
}

// ---- creatures the car sets off

class Parrot(game: Game, clip: MovieClip) : GameScript(game, clip) {
    fun fly() = clip.gotoAndStop("fly")
    fun finishFly() = clip.gotoAndStop("sit")
}

class Cobra(game: Game, clip: MovieClip) : GameScript(game, clip) {
    fun startDance() = clip.gotoAndStop("out")
    fun finishDance() = clip.gotoAndStop("in")
}

class Rhino(game: Game, clip: MovieClip) : GameScript(game, clip) {
    /** 1 charges to the right, -1 to the left; set by the timeline. */
    var facing = 1
    private var charging = false

    fun startCharge() {
        if (charging) return
        charging = true
        clip.gotoAndStop("charge")
    }
    fun finishCharge() = clip.gotoAndStop("reverse")
    fun finishReverse() {
        charging = false
        clip.gotoAndStop("sleep")
    }
}

class Egg(game: Game, clip: MovieClip) : GameScript(game, clip), Freezable {
    private var hatched = false
    private val egg get() = clip.clip("egg")

    fun hatch() {
        if (hatched) return
        hatched = true
        egg.gotoAndPlay("hatch")
    }

    override fun freezeParts(act: (MovieClip?) -> Unit) {
        if (!hatched) return
        val anim = egg.clipOrNull("anim")
        act(egg)
        act(anim)
        act(anim?.clipOrNull("tail"))
    }
}

class Kangaroo(game: Game, clip: MovieClip) : GameScript(game, clip), Freezable {
    private var firing = false
    private val kangaroo get() = clip.clip("kangaroo")

    fun fire() {
        if (firing) return
        firing = true
        kangaroo.gotoAndPlay(2)
    }
    fun finishFire() {
        firing = false
    }

    override fun freezeParts(act: (MovieClip?) -> Unit) {
        if (!firing) return
        act(kangaroo)
        act(kangaroo.clipOrNull("joey"))
    }
}

/** Blue whale: moved by its timeline, three passes each way. */
class Whale(game: Game, clip: MovieClip) : GameScript(game, clip), Freezable {
    var passes = 0

    override fun freezeParts(act: (MovieClip?) -> Unit) {
        for (part in listOf("whale", "chute", "spire")) act(clip.clipOrNull(part))
        act(clip)
    }
}

class KillerWhaleFlip(game: Game, clip: MovieClip) : GameScript(game, clip) {
    fun launch() = clip.gotoAndStop("flip")
    fun finishLaunch() = clip.gotoAndStop("normal")
}

/** Leaps out of the water and swallows a car caught in its jaws. */
class KillerWhale(game: Game, clip: MovieClip) : GameScript(game, clip) {
    private var launching = false
    private var meal: CableCar? = null

    fun launch() {
        if (launching) return
        launching = true
        clip.clip("anim").gotoAndPlay(2)
    }
    fun checkCableCar() {
        val car = game.engine.cars.find { it.isEaten } ?: return
        car.beEaten()
        meal = car
    }
    fun checkWon() {
        meal?.endGame()
    }
    fun finishLaunch() {
        launching = false
        meal = null
    }
}

// ---- end screens

private val CONFETTI_COLOURS = listOf(0xff3399, 0xffcc66, 0xff6600, 0x6699ff, 0x66cc33, 0x9900cc)
    .map { Tint(0.0, 0.0, 0.0, (it shr 16).toDouble(), (it shr 8 and 255).toDouble(), (it and 255).toDouble()) }
private const val MAX_CONFETTI = 800

class Confetti(game: Game, clip: MovieClip) : GameScript(game, clip) {
    private var speed = 0
    private var spin = 0

    fun init(speed: Int, spin: Int) {
        this.speed = speed
        this.spin = spin
    }

    override fun onEnterFrame() {
        clip.y += speed
        clip.rotation += spin
        if (clip.y >= 420) clip.removeMovieClip()
    }
}

class ConfettiHolder(game: Game, clip: MovieClip) : GameScript(game, clip) {
    private var count = 1

    override fun onEnterFrame() {
        val confetti = clip.attachMovie("confetti", "confetti_$count", count, game.randomInt(550).toDouble(), -20.0)!!
        confetti.tint = CONFETTI_COLOURS[game.randomInt(CONFETTI_COLOURS.size)]
        confetti.scaleX = (game.randomInt(20) + 20) / 100.0
        confetti.scaleY = (game.randomInt(20) + 20) / 100.0
        confetti.scriptAs<Confetti>().init(game.randomInt(10) + 2, game.randomInt(10) - 5)
        count = count % MAX_CONFETTI + 1
    }
}

private const val PEOPLE_TYPES = 25

fun Game.randomPerson() = randomInt(PEOPLE_TYPES) + 1

/** Passengers queueing on the level select screen. */
class Queue(game: Game, clip: MovieClip) : GameScript(game, clip) {
    private val people = ArrayDeque(List(20) { game.randomPerson() })

    fun advance() {
        people.addFirst(game.randomPerson())
        people.removeLast()
        people.forEachIndexed { i, person -> clip.clipOrNull("person_${i + 1}")?.gotoAndStop(person) }
    }
}

package fr.jerem.skywire2.platform

import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.truncate

/** Timeline depths start here, below everything attached by scripts (0 and up). */
private const val TIMELINE_DEPTH = -16384
private const val DEG = Math.PI / 180
private const val TWIPS = 20

/** What the mouse can do to a node. A node with a target catches the clicks meant for what is below it. */
interface MouseTarget {
    fun onPress() {}
    fun onRelease() {}
    fun onRollOver() {}
    fun onRollOut() {}
    fun onDragOver() {}
    fun onDragOut() {}
}

/** Text that scripts can change, whatever draws it. */
interface TextTarget {
    var text: String
}

/** Anything on the display list. */
sealed class Node(@JvmField val player: Player, @JvmField val id: Int) {
    var parent: Node? = null
        internal set
    var depth = 0
        internal set
    var name = ""
        internal set
    var removed = false
        private set

    var matrix = Matrix2D.IDENTITY
        internal set

    /** 0 transparent, 1 opaque. */
    var alpha = 1.0
        set(v) {
            field = v
            scripted = true
        }
    var tint: Tint? = null
    var visible = true

    /** Depth up to which this node masks its siblings; 0 when it is not a mask. */
    var clipDepth = 0
        internal set
    internal var born = 0

    /** Once a script has touched the transform, the timeline leaves it alone. */
    private var scripted = false
    private var polar: Polar? = null

    private class Polar(var rotation: Double, var skew: Double, var scaleX: Double, var scaleY: Double)

    open val mouseTarget: MouseTarget? get() = null

    var x: Double
        get() = matrix.tx
        set(v) = move(v, matrix.ty)
    var y: Double
        get() = matrix.ty
        set(v) = move(matrix.tx, v)

    fun moveTo(x: Double, y: Double) = move(x, y)

    private fun move(x: Double, y: Double) {
        matrix = matrix.run { Matrix2D(a, b, c, d, twips(x), twips(y)) }
        scripted = true
    }

    private fun twips(v: Double) = truncate(v * TWIPS) / TWIPS

    private fun decompose() = polar ?: matrix.run {
        Polar(atan2(b, a) / DEG, atan2(-c, d) / DEG, hypot(a, b), hypot(c, d))
    }.also { polar = it }

    private inline fun recompose(change: Polar.() -> Unit) {
        val p = decompose()
        p.change()
        matrix = Matrix2D(
            p.scaleX * cos(p.rotation * DEG),
            p.scaleX * sin(p.rotation * DEG),
            -p.scaleY * sin(p.skew * DEG),
            p.scaleY * cos(p.skew * DEG),
            matrix.tx,
            matrix.ty,
        )
        scripted = true
    }

    /** Degrees, within [-180, 180]. */
    var rotation: Double
        get() = decompose().rotation
        set(v) {
            var turned = v % 360
            if (turned > 180) turned -= 360 else if (turned < -180) turned += 360
            recompose {
                skew += turned - rotation
                rotation = turned
            }
        }
    var scaleX: Double
        get() = decompose().scaleX
        set(v) = recompose { scaleX = v }
    var scaleY: Double
        get() = decompose().scaleY
        set(v) = recompose { scaleY = v }

    /** Size in the parent's space; assigning it rescales. */
    var width: Double
        get() = bounds(matrix).width
        set(v) {
            val w = width
            if (w != 0.0) scaleX = scaleX * v / w
        }
    var height: Double
        get() = bounds(matrix).height
        set(v) {
            val h = height
            if (h != 0.0) scaleY = scaleY * v / h
        }

    fun bounds(m: Matrix2D) = Box().also { addBounds(m, it) }

    /** Grows [out] by this node's content drawn with [m], which includes the node's own matrix. */
    abstract fun addBounds(m: Matrix2D, out: Box)

    fun world(): Matrix2D {
        var m = matrix
        var p = parent
        while (p != null) {
            m = p.matrix * m
            p = p.parent
        }
        return m
    }

    /**
     * Exact shape test; x, y are in the parent's space.
     * @param visibleOnly what the mouse sees; hitTest() also counts hidden clips
     */
    abstract fun hit(x: Double, y: Double, visibleOnly: Boolean): Boolean

    /** Whether the bounding boxes touch. */
    fun hitTest(other: Node) = bounds(world()).overlaps(other.bounds(other.world()))

    /** Exact shape test, in stage coordinates. */
    fun hitTest(x: Double, y: Double): Boolean {
        val outer = parent?.world() ?: return hit(x, y, false)
        return outer.unmap(x, y, false) { px, py -> hit(px, py, false) }
    }

    /** Transform given by the timeline; null leaves a property as it is. */
    internal fun place(m: Matrix2D?, effect: ColorEffect?) {
        if (scripted) return
        if (m != null) {
            matrix = m
            polar = null
        }
        if (effect != null) {
            tint = effect.tint
            alpha = effect.alpha
            scripted = false
        }
    }

    internal open fun dispose() {
        removed = true
    }
}

class ShapeNode(player: Player, id: Int, @JvmField val char: ShapeChar) : Node(player, id) {
    override fun addBounds(m: Matrix2D, out: Box) = out.add(m, char.bounds)

    override fun hit(x: Double, y: Double, visibleOnly: Boolean) = matrix.unmap(x, y, false) { px, py ->
        char.bounds.contains(px, py) && char.parts.any { it.line == null && insideContours(it.contours, px, py) }
    }
}

/** Text of the movie that scripts cannot change. */
class StaticText(player: Player, id: Int, @JvmField val char: TextChar) : Node(player, id) {
    val glyphs by lazy(LazyThreadSafetyMode.NONE) { layout(char, player.library) }

    override fun addBounds(m: Matrix2D, out: Box) = out.add(m, char.bounds)
    override fun hit(x: Double, y: Double, visibleOnly: Boolean) = false
}

class TextField(player: Player, id: Int, @JvmField val char: EditChar) : Node(player, id), TextTarget {
    private var lines = char.lines
    private var placed: List<PlacedGlyph>? = null

    val glyphs get() = placed ?: layout(char, lines, player.library).also { placed = it }

    override var text: String
        get() = lines.joinToString("\n") { line -> line.joinToString("") { it.text } }
        set(v) {
            lines = v.split('\n').map { listOf(TextRun(it, char.color)) }
            placed = null
        }

    override fun addBounds(m: Matrix2D, out: Box) = out.add(m, char.bounds)
    override fun hit(x: Double, y: Double, visibleOnly: Boolean) = false
}

class ButtonNode(player: Player, id: Int, char: ButtonChar) : Node(player, id), MouseTarget {
    class PartNode(val states: Int, val node: Node)

    var state = UP
        private set
    val parts = char.records.map { r ->
        PartNode(r.states, player.createNode(r.id).also {
            it.matrix = r.matrix
            it.parent = this
        })
    }

    override val mouseTarget get() = this

    override fun addBounds(m: Matrix2D, out: Box) {
        for (p in parts) if (p.states and state != 0) p.node.addBounds(m * p.node.matrix, out)
    }

    override fun hit(x: Double, y: Double, visibleOnly: Boolean) = matrix.unmap(x, y, false) { px, py ->
        parts.any { it.states and HIT_AREA != 0 && it.node.hit(px, py, false) }
    }

    override fun onRollOver() {
        state = OVER
    }
    override fun onRollOut() {
        state = UP
    }
    override fun onPress() {
        state = DOWN
        player.buttonActions[id]?.invoke()
    }
    override fun onRelease() {
        state = OVER
    }

    private companion object {
        const val UP = 1
        const val OVER = 2
        const val DOWN = 4
        const val HIT_AREA = 8
    }
}

/** Game behaviour attached to a sprite, chosen by the sprite's linkage name. */
abstract class Script(@JvmField val clip: MovieClip) {
    open fun onLoad() {}
    open fun onEnterFrame() {}

    /** Author-time parameters of the instance, given right after construction. */
    open fun configure(params: TextParams) {}
}

/** Sprite with a timeline. */
class MovieClip(player: Player, id: Int, @JvmField val char: SpriteChar) : Node(player, id) {
    private val children = ArrayList<Node>()
    private val named = HashMap<String, Node>()
    private var loaded = false
    private var stream: Voice? = null

    /** From the back to the front. */
    val kids: List<Node> get() = children
    var frame = 0
        private set
    var playing = true
        private set
    var script: Script? = null
        private set
    override var mouseTarget: MouseTarget? = null

    // ---- children

    /** Named child, or null. Shapes cannot be reached by name. */
    fun child(name: String): Node? = named[name]
    fun clipOrNull(name: String): MovieClip? = named[name] as? MovieClip
    fun clip(name: String): MovieClip = clipOrNull(name) ?: error("no clip \"$name\" in \"${this.name}\" (sprite $id, frame $frame)")
    val parentClip get() = parent as MovieClip

    inline fun <reified T> scriptAs(): T = script as T

    fun text(name: String): TextTarget {
        val child = named[name]
        return child as? TextTarget ?: (child as? MovieClip)?.script as? TextTarget ?: error("no text \"$name\" in \"${this.name}\" (sprite $id, frame $frame)")
    }

    /** Child clips from the highest depth down (AS2 for..in order), safe against removal. */
    fun clips(): List<MovieClip> = children.filterIsInstance<MovieClip>().asReversed()

    private fun at(depth: Int) = children.find { it.depth == depth }

    private fun insert(node: Node, depth: Int, name: String) {
        at(depth)?.let(::drop)
        node.parent = this
        node.depth = depth
        node.name = name
        children.add(children.indexOfLast { it.depth <= depth } + 1, node)
        if (name.isNotEmpty() && node !is ShapeNode) named[name] = node
    }

    private fun drop(node: Node) {
        if (!children.remove(node)) return
        named.remove(node.name, node)
        node.dispose()
    }

    override fun dispose() {
        super.dispose()
        stream?.stop()
        for (k in children) k.dispose()
    }

    /** Adds an exported sprite and constructs its script at once; null when nothing is exported under that name. */
    fun attachMovie(linkage: String, name: String, depth: Int, x: Double = 0.0, y: Double = 0.0): MovieClip? {
        val clip = player.createNode(player.library.idOf(linkage) ?: return null) as MovieClip
        insert(clip, depth, name)
        clip.runFrame()
        clip.moveTo(x, y)
        player.scriptFor(clip.id)?.let { clip.adopt(it, null) }
        return clip
    }

    fun createEmptyMovieClip(name: String, depth: Int) = player.createEmpty().also { insert(it, depth, name) }

    fun removeMovieClip() {
        if (depth >= 0) (parent as? MovieClip)?.drop(this)
    }

    fun nextHighestDepth(): Int {
        val top = children.lastOrNull()
        return if (top != null && top.depth >= 0) top.depth + 1 else 0
    }

    private fun adopt(factory: ScriptFactory, params: TextParams?) {
        val made = factory(this)
        script = made
        if (made is MouseTarget) mouseTarget = made
        params?.let(made::configure)
    }

    // ---- timeline

    fun play() {
        playing = true
    }
    fun stop() {
        playing = false
    }
    fun setPlaying(on: Boolean) {
        playing = on
    }

    fun gotoAndPlay(frame: Int) = goto(player.library.frame(id, frame), true)
    fun gotoAndStop(frame: Int) = goto(player.library.frame(id, frame), false)

    /** An unknown label is ignored, as in Flash. */
    fun gotoAndPlay(label: String) = goto(player.library.frame(id, label), true)
    fun gotoAndStop(label: String) = goto(player.library.frame(id, label), false)

    private fun goto(target: Int?, play: Boolean) {
        if (target == null || removed) return
        playing = play
        if (target != frame) jump(target)
    }

    private fun jump(to: Int) {
        val target = player.library.snapshot(id, to)
        for (k in children.filter { it.depth < 0 }) {
            val p = target[k.depth - TIMELINE_DEPTH]
            if (p == null || p.op.id != k.id || p.born != k.born) drop(k)
        }
        frame = to
        for ((depth, p) in target) {
            val node = at(depth + TIMELINE_DEPTH)
            // A placement without a transform means identity, whatever later frames did to the node.
            if (node != null) node.place(p.op.matrix ?: Matrix2D.IDENTITY, p.op.effect ?: ColorEffect.NONE)
            else spawn(p.op, p.born)
        }
        enter(to)
    }

    private fun advance() {
        val next = frame + 1
        if (next > char.frameCount) {
            if (char.frameCount > 1) jump(1) else playing = false
            return
        }
        frame = next
        for (op in char.frames[next]?.ops.orEmpty()) {
            if (op.remove != null) {
                at(op.remove + TIMELINE_DEPTH)?.let(::drop)
                continue
            }
            val node = if (op.moves) at(op.depth + TIMELINE_DEPTH) else null
            if (node != null && (op.id == null || op.id == node.id)) node.place(op.matrix, op.effect)
            else if (op.id != null) spawn(if (node != null) player.library.snapshot(id, next).getValue(op.depth).op else op, next)
        }
        enter(next)
    }

    private fun spawn(op: PlaceOp, born: Int) {
        val node = player.createNode(op.id!!)
        node.born = born
        node.place(op.matrix, op.effect)
        op.clipDepth?.let { node.clipDepth = it + TIMELINE_DEPTH }
        insert(node, op.depth + TIMELINE_DEPTH, op.name.orEmpty())
        if (node !is MovieClip) return
        player.scriptFor(node.id)?.let { factory -> player.queueConstruct(node) { node.adopt(factory, op.text) } }
        node.runFrame()
    }

    /** Side effects of arriving on a frame: sounds now, scripts once every clip has moved. */
    private fun enter(number: Int) {
        val f = char.frames[number] ?: return
        for (sound in f.sounds) player.audio.play(sound.toString())
        if (f.stream != null) {
            stream?.stop()
            stream = player.audio.play(f.stream)
        }
        if (f.stops) player.queue(this) { stop() }
        else if (f.hasScript) player.queue(this) { player.frameScript(this, number) }
    }

    internal fun runFrame() {
        if (!loaded) {
            loaded = true
            if (player.scriptFor(id) != null) player.queue(this) { script?.onLoad() }
        } else if (script != null) player.queue(this) { script?.onEnterFrame() }
        if (playing) advance()
    }

    /** An attached container starts loaded, on its only frame. */
    internal fun asContainer() = apply {
        loaded = true
        frame = 1
        playing = false
    }

    // ---- geometry

    override fun addBounds(m: Matrix2D, out: Box) {
        for (k in children) k.addBounds(m * k.matrix, out)
    }

    override fun hit(x: Double, y: Double, visibleOnly: Boolean): Boolean = matrix.unmap(x, y, false) { px, py ->
        children.any { it.clipDepth == 0 && (it.visible || !visibleOnly) && it.hit(px, py, visibleOnly) }
    }

    /** Topmost node with a mouse target under a point given in the parent's space. */
    fun pick(x: Double, y: Double): Node? {
        if (!visible) return null
        if (mouseTarget != null) return if (hit(x, y, true)) this else null
        return matrix.unmap(x, y, null) { px, py ->
            for (k in children.asReversed()) {
                if (!k.visible) continue
                if (k is MovieClip) k.pick(px, py)?.let { return it }
                else if (k.mouseTarget != null && k.hit(px, py, true)) return k
            }
            null
        }
    }
}

package fr.jerem.skywire2.platform

typealias ScriptFactory = (MovieClip) -> Script
typealias FrameScript = (MovieClip) -> Unit

/** What a game adds to its movie. */
class Behaviours(
    /** By linkage name. */
    val scripts: Map<String, ScriptFactory> = emptyMap(),
    /** By [frameKey]. */
    val frameScripts: Map<Int, FrameScript> = emptyMap(),
    /** For scripted frames missing from [frameScripts]. */
    val otherFrames: FrameScript = {},
    /** By button id, on press. */
    val buttonActions: Map<Int, () -> Unit> = emptyMap(),
)

/** Runs the movie: one tick() is one Flash frame. Has no Android dependency. */
class Player(movie: Movie, private val behaviours: Behaviours, val audio: AudioOutput) {
    class Timer internal constructor(internal val ms: Double, internal val action: () -> Unit) {
        internal var elapsed = 0.0
    }
    private class Action(val clip: MovieClip, val run: () -> Unit)
    private class KeyListener(val clip: MovieClip, val onKeyDown: (Int) -> Unit)

    val library = Library(movie)
    val frameMs = 1000 / movie.fps
    internal val buttonActions = behaviours.buttonActions

    private var clips = ArrayList<MovieClip>()
    private val constructs = ArrayDeque<Action>()
    private val actions = ArrayDeque<Action>()
    private val timers = LinkedHashSet<Timer>()
    private val keys = HashSet<Int>()
    private val keyListeners = ArrayList<KeyListener>()
    private var hovered: Node? = null
    private var pressed: Node? = null

    val root = createNode(0) as MovieClip

    fun start() {
        root.runFrame()
        flush()
    }

    fun tick() {
        for (t in timers.toList()) {
            t.elapsed += frameMs
            while (t.elapsed >= t.ms && t in timers) {
                t.elapsed -= t.ms
                t.action()
            }
        }
        flush()
        // Newest clips run first; clips created during the pass already ran their first frame.
        for (i in clips.indices.reversed()) if (!clips[i].removed) clips[i].runFrame()
        flush()
        clips.removeAll { it.removed }
    }

    // ---- deferred scripts

    fun queue(clip: MovieClip, run: () -> Unit) {
        actions += Action(clip, run)
    }
    internal fun queueConstruct(clip: MovieClip, run: () -> Unit) {
        constructs += Action(clip, run)
    }

    private fun flush() {
        while (true) {
            val action = constructs.removeFirstOrNull() ?: actions.removeFirstOrNull() ?: return
            if (!action.clip.removed) action.run()
        }
    }

    internal fun frameScript(clip: MovieClip, frame: Int) = (behaviours.frameScripts[frameKey(clip.id, frame)] ?: behaviours.otherFrames)(clip)
    internal fun scriptFor(id: Int): ScriptFactory? = library.linkageOf(id)?.let(behaviours.scripts::get)

    fun setInterval(ms: Double, action: () -> Unit) = Timer(ms, action).also { timers += it }
    fun clearInterval(timer: Timer?) {
        timers.remove(timer)
    }

    // ---- node factory

    internal fun createNode(id: Int): Node = when (val char = library.chars.getValue(id)) {
        is SpriteChar -> MovieClip(this, id, char).also { clips += it }
        is ShapeChar -> ShapeNode(this, id, char)
        is EditChar -> TextField(this, id, char)
        is TextChar -> StaticText(this, id, char)
        is ButtonChar -> ButtonNode(this, id, char)
        is FontChar -> error("font $id on the display list")
    }
    internal fun createEmpty() = MovieClip(this, -1, EMPTY).asContainer()

    // ---- input

    fun isDown(code: Int) = code in keys

    fun keyDown(code: Int) {
        keys += code
        keyListeners.removeAll { it.clip.removed }
        for (listener in keyListeners.toList()) listener.onKeyDown(code)
        flush()
    }
    fun keyUp(code: Int) {
        keys -= code
    }
    fun releaseKeys() = keys.clear()

    /** [onKeyDown] is called for as long as [clip] is on the display list. */
    fun listenToKeys(clip: MovieClip, onKeyDown: (Int) -> Unit) {
        keyListeners += KeyListener(clip, onKeyDown)
    }

    /** Returns the node under the mouse, if it reacts to it. */
    fun mouseMove(x: Double, y: Double): Node? {
        var over = root.pick(x, y)
        if (pressed?.removed == true) pressed = null
        if (hovered?.removed == true) hovered = null
        val held = pressed
        if (held != null && over !== held) over = null
        if (over !== hovered) {
            if (held != null) {
                if (over != null) held.mouseTarget?.onDragOver() else held.mouseTarget?.onDragOut()
            } else {
                hovered?.mouseTarget?.onRollOut()
                over?.mouseTarget?.onRollOver()
            }
            hovered = over
            flush()
        }
        return over
    }
    fun mouseDown(x: Double, y: Double) {
        pressed = mouseMove(x, y)
        pressed?.mouseTarget?.onPress()
        flush()
    }
    fun mouseUp(x: Double, y: Double) {
        val over = mouseMove(x, y)
        val target = pressed
        pressed = null
        if (target != null && over === target) target.mouseTarget?.onRelease()
        flush()
        mouseMove(x, y)
    }

    private companion object {
        val EMPTY = SpriteChar(1, emptyMap())
    }
}

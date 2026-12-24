package fr.jerem.skywire2.platform

/** A placement as resolved at some frame; [born] is the frame that created the instance. */
class Placement(val op: PlaceOp, val born: Int)

/** Read access to the converted movie: characters, linkage names, resolved timelines. */
class Library(val movie: Movie) {
    val chars = movie.chars
    private val linkage = movie.exports.entries.associate { (name, id) -> id to name }
    private val snapshots = HashMap<Int, Map<Int, Placement>>()
    private val labels = HashMap<Int, Map<String, Int>>()

    fun idOf(linkage: String): Int? = movie.exports[linkage]
    fun linkageOf(id: Int): String? = linkage[id]
    fun font(id: Int) = chars.getValue(id) as FontChar

    private fun sprite(id: Int) = chars.getValue(id) as SpriteChar

    fun frame(id: Int, number: Int) = number.coerceIn(1, sprite(id).frameCount)

    /** Frame number of a label; null when the label does not exist. */
    fun frame(id: Int, label: String): Int? = labels.getOrPut(id) {
        buildMap { sprite(id).frames.forEachIndexed { n, f -> f?.label?.let { put(it, n) } } }
    }[label]

    /** Display list of a sprite at a frame, by depth. */
    fun snapshot(id: Int, frame: Int): Map<Int, Placement> = snapshots.getOrPut(frameKey(id, frame)) {
        val list = LinkedHashMap<Int, Placement>()
        val frames = sprite(id).frames
        for (n in 1..frame) frames[n]?.ops?.forEach { place(list, it, n) }
        list
    }

    private fun place(list: MutableMap<Int, Placement>, op: PlaceOp, frame: Int) {
        if (op.remove != null) {
            list.remove(op.remove)
            return
        }
        val old = if (op.moves) list[op.depth] else null
        if (op.moves && old == null && op.id == null) return
        val born = if (old != null && (op.id == null || op.id == old.op.id)) old.born else frame
        list[op.depth] = Placement(op.over(old?.op), born)
    }
}

/** Key of a frame across all sprites; no timeline comes near 4096 frames. */
fun frameKey(id: Int, frame: Int) = id * 4096 + frame

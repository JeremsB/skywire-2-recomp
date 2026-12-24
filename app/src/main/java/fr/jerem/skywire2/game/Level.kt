package fr.jerem.skywire2.game

import kotlinx.serialization.Serializable

private const val WATER_BELOW_LEVEL = 50
private const val STRIDE = 3

/** A level as converted from the original (assets/levels.json). */
@Serializable
class LevelData(
    val width: Int,
    val height: Int,
    val waterType: String,
    val waterPos: Int,
    val background: Int,
    val tracks: List<List<PieceData>>,
    val objects: List<PlacedObject>,
    val decor: List<PlacedObject>,
    /** Starting positions along the first wire. */
    val bats: List<Int>,
    val crocs: List<Int>,
)

@Serializable
class PieceData(val id: Int, val dir: Int, val x: Int, val y: Int, val breakable: Boolean)

@Serializable
class PlacedObject(val id: Int, val x: Int, val y: Int)

class WirePoint(val x: Double, val y: Double, val rotation: Double)

/** Piece of wire within a level; covers points [start] until [stop] of its wire. */
class TrackPiece(private val data: PieceData, val start: Int, val stop: Int) {
    val shape get() = shapeKey(data)
    val linkage get() = "track_clip_$shape"
    val dir get() = data.dir
    val x get() = data.x.toDouble()
    val y get() = data.y.toDouble()
    val breakable get() = data.breakable

    /** Name of its clip, given when the view is built. */
    var name = ""
}

private fun shapeKey(p: PieceData) = "${p.id}_${p.dir}"

/** The level being played. */
class Level(private val data: LevelData, shapes: Map<String, DoubleArray>) {
    val width get() = data.width
    val height get() = data.height
    val background get() = data.background
    val objects get() = data.objects
    val decor get() = data.decor
    val bats get() = data.bats
    val crocs get() = data.crocs

    /** Water that cars go through; otherwise there is only a sea below the level. */
    val hasWater = data.waterType == "numeric"
    val waterPos = if (hasWater) data.waterPos else data.height + WATER_BELOW_LEVEL

    /** A wire is a run of connected pieces. */
    val tracks: List<List<TrackPiece>>
    val wires: List<List<WirePoint>>

    init {
        val built = data.tracks.map { pieces ->
            val points = ArrayList<WirePoint>()
            val placed = pieces.map { p ->
                val shape = shapes.getValue(shapeKey(p))
                val start = points.size
                for (i in shape.indices step STRIDE) points += WirePoint(p.x + shape[i], p.y + shape[i + 1], shape[i + 2])
                TrackPiece(p, start, points.size)
            }
            placed to points
        }
        tracks = built.map { it.first }
        wires = built.map { it.second }
    }

    /** Name of the track clip carrying a point; piece ends overlap by one, the earlier piece wins. */
    fun pieceNameAt(wire: Int, position: Int) = tracks[wire].find { position >= it.start && position <= it.stop }?.name
}

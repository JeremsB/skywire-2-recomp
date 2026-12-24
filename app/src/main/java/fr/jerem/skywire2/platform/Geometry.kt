package fr.jerem.skywire2.platform

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.DoubleArraySerializer
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder

/** Affine transform: x' = a·x + c·y + tx, y' = b·x + d·y + ty. */
@Serializable(MatrixSerializer::class)
class Matrix2D(
    @JvmField val a: Double,
    @JvmField val b: Double,
    @JvmField val c: Double,
    @JvmField val d: Double,
    @JvmField val tx: Double,
    @JvmField val ty: Double,
) {
    operator fun times(m: Matrix2D) = Matrix2D(
        a * m.a + c * m.b,
        b * m.a + d * m.b,
        a * m.c + c * m.d,
        b * m.c + d * m.d,
        a * m.tx + c * m.ty + tx,
        b * m.tx + d * m.ty + ty,
    )

    fun mapX(x: Double, y: Double) = a * x + c * y + tx
    fun mapY(x: Double, y: Double) = b * x + d * y + ty

    /** Runs [block] with the point that this matrix maps to (x, y), or returns [flat] when it has no inverse. */
    inline fun <T> unmap(x: Double, y: Double, flat: T, block: (Double, Double) -> T): T {
        val det = a * d - b * c
        if (det == 0.0) return flat
        val dx = x - tx
        val dy = y - ty
        return block((d * dx - c * dy) / det, (a * dy - b * dx) / det)
    }

    companion object {
        val IDENTITY = Matrix2D(1.0, 0.0, 0.0, 1.0, 0.0, 0.0)
    }
}

/** Bounding box that grows; starts out empty. */
@Serializable(BoxSerializer::class)
class Box(
    @JvmField var x0: Double = Double.POSITIVE_INFINITY,
    @JvmField var y0: Double = Double.POSITIVE_INFINITY,
    @JvmField var x1: Double = Double.NEGATIVE_INFINITY,
    @JvmField var y1: Double = Double.NEGATIVE_INFINITY,
) {
    val width get() = if (x1 > x0) x1 - x0 else 0.0
    val height get() = if (y1 > y0) y1 - y0 else 0.0

    fun add(m: Matrix2D, b: Box) {
        add(m, b.x0, b.y0)
        add(m, b.x0, b.y1)
        add(m, b.x1, b.y0)
        add(m, b.x1, b.y1)
    }

    private fun add(m: Matrix2D, x: Double, y: Double) {
        val px = m.mapX(x, y)
        val py = m.mapY(x, y)
        if (px < x0) x0 = px
        if (py < y0) y0 = py
        if (px > x1) x1 = px
        if (py > y1) y1 = py
    }

    fun contains(x: Double, y: Double) = x >= x0 && x <= x1 && y >= y0 && y <= y1
    fun overlaps(o: Box) = x0 <= o.x1 && x1 >= o.x0 && y0 <= o.y1 && y1 >= o.y0

    fun clear() {
        x0 = Double.POSITIVE_INFINITY
        y0 = Double.POSITIVE_INFINITY
        x1 = Double.NEGATIVE_INFINITY
        y1 = Double.NEGATIVE_INFINITY
    }
}

/** Even-odd test against flattened contours, each stored as x, y, x, y… */
fun insideContours(contours: List<DoubleArray>, x: Double, y: Double): Boolean {
    var inside = false
    for (c in contours) {
        var j = c.size - 2
        for (i in c.indices step 2) {
            val yi = c[i + 1]
            val yj = c[j + 1]
            if ((yi > y) != (yj > y) && x < (c[j] - c[i]) * (y - yi) / (yj - yi) + c[i]) inside = !inside
            j = i
        }
    }
    return inside
}

/** Values stored as a plain array of numbers in the converted movie. */
abstract class NumbersSerializer<T>(private val read: (DoubleArray) -> T, private val write: (T) -> DoubleArray) : KSerializer<T> {
    private val numbers = DoubleArraySerializer()
    override val descriptor = numbers.descriptor
    override fun deserialize(decoder: Decoder) = read(decoder.decodeSerializableValue(numbers))
    override fun serialize(encoder: Encoder, value: T) = encoder.encodeSerializableValue(numbers, write(value))
}

object MatrixSerializer : NumbersSerializer<Matrix2D>(
    { Matrix2D(it[0], it[1], it[2], it[3], it[4], it[5]) },
    { doubleArrayOf(it.a, it.b, it.c, it.d, it.tx, it.ty) },
)

object BoxSerializer : NumbersSerializer<Box>({ Box(it[0], it[1], it[2], it[3]) }, { doubleArrayOf(it.x0, it.y0, it.x1, it.y1) })

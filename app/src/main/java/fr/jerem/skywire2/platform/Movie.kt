package fr.jerem.skywire2.platform

import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.KSerializer
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.Transient
import kotlinx.serialization.descriptors.SerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonClassDiscriminator
import kotlinx.serialization.json.JsonDecoder
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.double
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonPrimitive

/** The Flash movie as converted by skywire-2's tools/convert.mjs (assets/movie.json). */
@Serializable
class Movie(
    val stage: Box,
    val fps: Double,
    /** Atlas rectangles: x, y, width, height. */
    val bitmaps: Map<Int, IntArray>,
    /** Ids of characters and sounds by linkage name. */
    val exports: Map<String, Int>,
    val sounds: Map<String, Sound>,
    val chars: Map<Int, Character>,
) {
    companion object {
        val json = Json { ignoreUnknownKeys = true }
        fun parse(text: String) = json.decodeFromString<Movie>(text)
    }
}

/** Seconds: length to play, and encoder padding to skip before it. */
@Serializable
class Sound(@SerialName("d") val duration: Double, @SerialName("o") val offset: Double)

@OptIn(ExperimentalSerializationApi::class)
@Serializable
@JsonClassDiscriminator("k")
sealed class Character

@Serializable
@SerialName("shape")
class ShapeChar(@SerialName("b") val bounds: Box, @SerialName("p") val parts: List<Part>) : Character()

/** One fill or stroke. Exactly one of [bitmap], [gradient] and [color] paints it. */
@Serializable
class Part(
    @SerialName("d") val contours: List<DoubleArray>,
    @SerialName("c") val color: Rgba? = null,
    /** Stroke width; null for a fill. */
    val line: Double? = null,
    @SerialName("b") val bitmap: Int? = null,
    /** Unscaled bitmap crop: source x, y, width, height, then destination x, y. */
    @SerialName("q") val quad: DoubleArray? = null,
    @SerialName("g") val gradient: List<GradientStop>? = null,
    @SerialName("m") val matrix: Matrix2D? = null,
)

@Serializable
@SerialName("sprite")
class SpriteChar(@SerialName("n") val frameCount: Int, @SerialName("f") private val byNumber: Map<Int, Frame>) : Character() {
    /** Indexed by frame number, from 1; frames without content are null. */
    @Transient
    val frames: Array<Frame?> = Array(frameCount + 1) { byNumber[it] }
}

@Serializable
class Frame(
    @SerialName("l") val label: String? = null,
    @SerialName("o") val ops: List<PlaceOp> = emptyList(),
    @SerialName("s") val sounds: List<Int> = emptyList(),
    @SerialName("a") val stream: String? = null,
    /** The frame's script only calls stop(). */
    private val stop: Int = 0,
    @SerialName("x") private val scripted: Int = 0,
) {
    val stops get() = stop != 0
    val hasScript get() = scripted != 0
}

/** Display list change. Fields left null keep their value when [moves] is set. */
@Serializable
class PlaceOp(
    /** Depth to clear; the other fields are then unused. */
    @SerialName("r") val remove: Int? = null,
    @SerialName("d") val depth: Int = 0,
    val id: Int? = null,
    @SerialName("v") private val move: Int = 0,
    @SerialName("m") val matrix: Matrix2D? = null,
    @SerialName("x") val effect: ColorEffect? = null,
    @SerialName("n") val name: String? = null,
    /** Masks everything up to this depth. */
    @SerialName("c") val clipDepth: Int? = null,
    @SerialName("t") val text: TextParams? = null,
) {
    val moves get() = move != 0

    /** What stands at this depth once the operation is applied over [old]. */
    fun over(old: PlaceOp?) = if (old == null) this else PlaceOp(
        depth = depth,
        id = id ?: old.id,
        matrix = matrix ?: old.matrix,
        effect = effect ?: old.effect,
        name = name ?: old.name,
        clipDepth = clipDepth ?: old.clipDepth,
        text = text ?: old.text,
    )
}

/** Author-time settings of a pixel text component. */
@Serializable
class TextParams(
    val centered: Boolean,
    val tracking: Double,
    @SerialName("line_spacing") val lineSpacing: Double,
    val text: String,
)

@Serializable
@SerialName("button")
class ButtonChar(@SerialName("r") val records: List<ButtonRecord>) : Character()

@Serializable
class ButtonRecord(@SerialName("s") val states: Int, val id: Int, @SerialName("m") val matrix: Matrix2D)

/** Lengths are relative to the font size. */
@Serializable
@SerialName("font")
class FontChar(
    @SerialName("a") val ascent: Double,
    @SerialName("d") val descent: Double,
    @SerialName("g") val glyphs: Map<Int, Glyph>,
) : Character()

@Serializable
class Glyph(@SerialName("a") val advance: Double, @SerialName("d") val contours: List<DoubleArray>)

@Serializable
@SerialName("text")
class TextChar(
    @SerialName("b") val bounds: Box,
    @SerialName("m") val matrix: Matrix2D,
    @SerialName("r") val runs: List<GlyphRun>,
) : Character()

@Serializable
class GlyphRun(
    @SerialName("f") val font: Int,
    @SerialName("h") val size: Double,
    @SerialName("c") val color: Rgba,
    val y: Double,
    /** Pairs of character code and x. */
    @SerialName("g") val glyphs: List<DoubleArray>,
)

@Serializable
@SerialName("edit")
class EditChar(
    @SerialName("b") val bounds: Box,
    @SerialName("f") val font: Int,
    @SerialName("h") val size: Double,
    @SerialName("c") val color: Rgba,
    /** 0 left, 1 right, 2 centre. */
    @SerialName("al") val align: Int,
    @SerialName("ld") val leading: Double,
    @SerialName("w") val wrap: Boolean,
    @SerialName("t") val lines: List<List<TextRun>>,
) : Character()

@Serializable
class TextRun(@SerialName("t") val text: String, @SerialName("c") val color: Rgba)

/** Opaque or translucent colour; [argb] is packed as Android expects it. */
@Serializable(RgbaSerializer::class)
class Rgba(@JvmField val argb: Int)

@Serializable(GradientStopSerializer::class)
class GradientStop(val at: Double, val color: Rgba)

/** Multiplies then offsets each channel; offsets are in 0..255. */
data class Tint(val rm: Double, val gm: Double, val bm: Double, val ra: Double, val ga: Double, val ba: Double) {
    /** This tint applied to what [inner] produces. */
    fun over(inner: Tint?) = if (inner == null) this else Tint(
        rm * inner.rm, gm * inner.gm, bm * inner.bm,
        rm * inner.ra + ra, gm * inner.ga + ga, bm * inner.ba + ba,
    )
}

/** Flash colour transform. A pure fade has no [tint]. */
@Serializable(ColorEffectSerializer::class)
class ColorEffect(val tint: Tint?, val alpha: Double) {
    companion object {
        val NONE = ColorEffect(null, 1.0)
        private val NEUTRAL = Tint(1.0, 1.0, 1.0, 0.0, 0.0, 0.0)
        fun of(v: List<Double>) = ColorEffect(Tint(v[0], v[1], v[2], v[4], v[5], v[6]).takeIf { it != NEUTRAL }, v[3])
    }
}

/** The movie is only ever read. */
abstract class ElementReader<T : Any>(name: String, private val read: (JsonElement) -> T) : KSerializer<T> {
    override val descriptor: SerialDescriptor = SerialDescriptor("skywire2.$name", JsonElement.serializer().descriptor)
    override fun deserialize(decoder: Decoder) = read((decoder as JsonDecoder).decodeJsonElement())
    override fun serialize(encoder: Encoder, value: T) = throw UnsupportedOperationException()
}

private fun rgba(e: JsonElement): Rgba {
    val (r, g, b, a) = e.jsonArray.map { it.jsonPrimitive.int }
    return Rgba((a shl 24) or (r shl 16) or (g shl 8) or b)
}

object RgbaSerializer : ElementReader<Rgba>("Rgba", ::rgba)
object GradientStopSerializer : ElementReader<GradientStop>("GradientStop", { GradientStop(it.jsonArray[0].jsonPrimitive.double, rgba(it.jsonArray[1])) })

/** Stored as eight numbers, or 0 for "back to normal". */
object ColorEffectSerializer : ElementReader<ColorEffect>("ColorEffect", { e ->
    if (e is JsonArray) ColorEffect.of(e.map { it.jsonPrimitive.double }) else ColorEffect.NONE
})

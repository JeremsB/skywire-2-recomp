package fr.jerem.skywire2.android

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorFilter
import android.graphics.ColorMatrixColorFilter
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.graphics.Shader
import fr.jerem.skywire2.platform.Box
import fr.jerem.skywire2.platform.ButtonNode
import fr.jerem.skywire2.platform.Glyph
import fr.jerem.skywire2.platform.Matrix2D
import fr.jerem.skywire2.platform.Movie
import fr.jerem.skywire2.platform.MovieClip
import fr.jerem.skywire2.platform.Node
import fr.jerem.skywire2.platform.Part
import fr.jerem.skywire2.platform.PlacedGlyph
import fr.jerem.skywire2.platform.ShapeNode
import fr.jerem.skywire2.platform.StaticText
import fr.jerem.skywire2.platform.TextField
import fr.jerem.skywire2.platform.Tint
import java.util.IdentityHashMap
import kotlin.math.max
import kotlin.math.roundToInt
import kotlin.math.truncate

/** Half the side of the square that Flash gradients are defined on. */
private const val GRADIENT_EDGE = 16384.0
private const val OPAQUE = 255

/** Draws the display list. The canvas should be a whole multiple of the stage, so that pixel art stays crisp. */
class Renderer(private val movie: Movie, private val root: MovieClip, private val atlas: Bitmap) {
    /** A shape part ready to draw; what depends on the instance (tint, opacity) is set on [paint] each time. */
    private class Drawable(val paint: Paint, val opacity: Int, val path: Path?, val source: Rect?, val target: RectF?)

    private val drawables = IdentityHashMap<Part, Drawable>()
    private val glyphs = IdentityHashMap<Glyph, Path>()
    private val filters = HashMap<Tint, ColorFilter>()
    private val text = Paint(Paint.ANTI_ALIAS_FLAG)
    private val transform = Matrix()
    private val cells = FloatArray(9).also { it[Matrix.MPERSP_2] = 1f }
    private val box = Box()

    private lateinit var canvas: Canvas
    private var scale = 1.0

    fun draw(canvas: Canvas) {
        this.canvas = canvas
        scale = canvas.width / movie.stage.width
        canvas.drawColor(Color.WHITE)
        children(root, Matrix2D(scale, 0.0, 0.0, scale, 0.0, 0.0), 1.0, null)
    }

    private fun children(clip: MovieClip, m: Matrix2D, alpha: Double, tint: Tint?) {
        var masked = false
        var maskedUntil = 0
        for (node in clip.kids) {
            if (masked && node.depth > maskedUntil) {
                canvas.restore()
                masked = false
            }
            if (node.clipDepth == 0) {
                node(node, m, alpha, tint)
                continue
            }
            if (masked) canvas.restore()
            val mask = Path()
            outline(node, m * node.matrix, mask)
            canvas.save()
            canvas.setMatrix(null)
            canvas.clipPath(mask)
            masked = true
            maskedUntil = node.clipDepth
        }
        if (masked) canvas.restore()
    }

    private fun outline(node: Node, m: Matrix2D, path: Path) {
        if (node is MovieClip) for (k in node.kids) outline(k, m * k.matrix, path)
        else if (node is ShapeNode) for (p in node.char.parts) if (p.line == null) p.contours.forEach { path.trace(it, m) }
    }

    private fun node(node: Node, parent: Matrix2D, parentAlpha: Double, parentTint: Tint?) {
        val alpha = parentAlpha * node.alpha
        if (!node.visible || alpha <= 0) return
        val m = parent * node.matrix
        val tint = parentTint?.over(node.tint) ?: node.tint
        when (node) {
            is MovieClip -> children(node, m, alpha, tint)
            is ButtonNode -> for (p in node.parts) if (p.states and node.state != 0) node(p.node, m, alpha, tint)
            is ShapeNode -> if (onScreen(node.char.bounds, m)) shape(node.char.parts, m, alpha, tint)
            is TextField -> if (onScreen(node.char.bounds, m)) glyphs(node.glyphs, m, alpha, tint)
            is StaticText -> if (onScreen(node.char.bounds, m)) glyphs(node.glyphs, m * node.char.matrix, alpha, tint)
        }
    }

    private fun onScreen(bounds: Box, m: Matrix2D): Boolean {
        box.clear()
        box.add(m, bounds)
        return box.x1 >= 0 && box.y1 >= 0 && box.x0 <= canvas.width && box.y0 <= canvas.height
    }

    private fun setMatrix(m: Matrix2D) {
        cells[Matrix.MSCALE_X] = m.a.toFloat()
        cells[Matrix.MSKEW_Y] = m.b.toFloat()
        cells[Matrix.MSKEW_X] = m.c.toFloat()
        cells[Matrix.MSCALE_Y] = m.d.toFloat()
        cells[Matrix.MTRANS_X] = m.tx.toFloat()
        cells[Matrix.MTRANS_Y] = m.ty.toFloat()
        transform.setValues(cells)
        canvas.setMatrix(transform)
    }

    private fun Paint.look(opacity: Int, alpha: Double, tint: Tint?) {
        this.alpha = (opacity * alpha).roundToInt().coerceAtMost(OPAQUE)
        colorFilter = tint?.let { filters.getOrPut(it) { filter(it) } }
    }

    private fun filter(t: Tint) = ColorMatrixColorFilter(
        floatArrayOf(
            t.rm.toFloat(), 0f, 0f, 0f, t.ra.toFloat(),
            0f, t.gm.toFloat(), 0f, 0f, t.ga.toFloat(),
            0f, 0f, t.bm.toFloat(), 0f, t.ba.toFloat(),
            0f, 0f, 0f, 1f, 0f,
        ),
    )

    // ---- shapes

    private fun shape(parts: List<Part>, m: Matrix2D, alpha: Double, tint: Tint?) {
        setMatrix(m)
        for (part in parts) {
            val d = drawables.getOrPut(part) { prepare(part) }
            d.paint.look(d.opacity, alpha, tint)
            // Straight bitmaps snap to pixels: smoothed edges would show seams between tiles.
            if (d.path == null) d.paint.isAntiAlias = m.b != 0.0 || m.c != 0.0
            when {
                d.path != null -> {
                    if (part.line != null) d.paint.strokeWidth = max(part.line, 1 / scale).toFloat()
                    canvas.drawPath(d.path, d.paint)
                }
                d.source != null -> canvas.drawBitmap(atlas, d.source, d.target!!, d.paint)
                else -> canvas.drawRect(d.target!!, d.paint)
            }
        }
    }

    private fun prepare(p: Part): Drawable {
        val paint = Paint().apply { isFilterBitmap = false }
        if (p.quad != null) return quad(p.quad, movie.bitmaps.getValue(p.bitmap!!), paint)

        val path = Path().apply { fillType = Path.FillType.EVEN_ODD }
        for (c in p.contours) path.trace(c, Matrix2D.IDENTITY)
        paint.isAntiAlias = true
        if (p.color != null) paint.color = p.color.argb
        else if (p.gradient != null) paint.shader = gradient(p)
        else paint.shader = pattern(p)
        if (p.line != null) {
            paint.style = Paint.Style.STROKE
            paint.strokeCap = Paint.Cap.ROUND
            paint.strokeJoin = Paint.Join.ROUND
        }
        return Drawable(paint, paint.alpha, path, null, null)
    }

    private fun quad(q: DoubleArray, cell: IntArray, paint: Paint): Drawable {
        val (sx, sy, w, h, x) = q
        val y = q[5]
        val target = RectF(x.toFloat(), y.toFloat(), (x + w).toFloat(), (y + h).toFloat())
        val left = cell[0] + sx
        val top = cell[1] + sy
        if (listOf(sx, sy, w, h).all { it == truncate(it) })
            return Drawable(paint, OPAQUE, null, Rect(left.toInt(), top.toInt(), (left + w).toInt(), (top + h).toInt()), target)
        // drawBitmap() only crops at whole pixels.
        paint.shader = BitmapShader(atlas, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP).apply {
            setLocalMatrix(Matrix().apply { setTranslate((x - left).toFloat(), (y - top).toFloat()) })
        }
        return Drawable(paint, OPAQUE, null, null, target)
    }

    private fun pattern(p: Part): Shader {
        val (x, y, w, h) = movie.bitmaps.getValue(p.bitmap!!)
        val m = p.matrix!!
        return BitmapShader(Bitmap.createBitmap(atlas, x, y, w, h), Shader.TileMode.REPEAT, Shader.TileMode.REPEAT).apply {
            setLocalMatrix(Matrix().apply {
                setValues(floatArrayOf(m.a.toFloat(), m.c.toFloat(), m.tx.toFloat(), m.b.toFloat(), m.d.toFloat(), m.ty.toFloat(), 0f, 0f, 1f))
            })
        }
    }

    private fun gradient(p: Part): Shader {
        val m = p.matrix!!
        val stops = p.gradient!!
        return LinearGradient(
            m.mapX(-GRADIENT_EDGE, 0.0).toFloat(), m.mapY(-GRADIENT_EDGE, 0.0).toFloat(),
            m.mapX(GRADIENT_EDGE, 0.0).toFloat(), m.mapY(GRADIENT_EDGE, 0.0).toFloat(),
            IntArray(stops.size) { stops[it].color.argb },
            FloatArray(stops.size) { stops[it].at.toFloat() },
            Shader.TileMode.CLAMP,
        )
    }

    // ---- text

    private fun glyphs(placed: List<PlacedGlyph>, m: Matrix2D, alpha: Double, tint: Tint?) {
        for (g in placed) {
            if (g.glyph.contours.isEmpty()) continue
            val path = glyphs.getOrPut(g.glyph) { Path().also { path -> g.glyph.contours.forEach { path.trace(it, Matrix2D.IDENTITY) } } }
            setMatrix(m * Matrix2D(g.size, 0.0, 0.0, g.size, g.x, g.y))
            text.color = g.color.argb
            text.look(text.alpha, alpha, tint)
            canvas.drawPath(path, text)
        }
    }
}

private fun Path.trace(contour: DoubleArray, m: Matrix2D) {
    for (i in contour.indices step 2) {
        val x = m.mapX(contour[i], contour[i + 1]).toFloat()
        val y = m.mapY(contour[i], contour[i + 1]).toFloat()
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
}

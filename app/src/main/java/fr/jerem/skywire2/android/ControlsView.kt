package fr.jerem.skywire2.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.graphics.RectF
import android.os.Build
import android.view.MotionEvent
import android.view.View
import fr.jerem.skywire2.game.Game
import fr.jerem.skywire2.game.Keys
import kotlin.math.max
import kotlin.math.min

private const val MIN_WIDTH_DP = 88
private const val MAX_WIDTH_DP = 150
private const val MARGIN_DP = 12
private const val NO_POINTER = -1

/** Where nothing of the game can be hovered. */
private const val OFF_STAGE = -10_000.0

/**
 * Takes every touch: arrows beside the stage stand for the keys of the original, the rest is its mouse.
 * One player gets one big arrow under each thumb; two players get a side each, as they had on the keyboard.
 */
@SuppressLint("ViewConstructor")
class ControlsView(context: Context, private val stageSize: RectF, private val send: ((Game) -> Unit) -> Unit) : View(context) {
    private class Arrow(val key: Int, val up: Boolean, val area: RectF)

    private val density = resources.displayMetrics.density
    private val margin = MARGIN_DP * density
    private val fill = Paint(Paint.ANTI_ALIAS_FLAG)
    private val triangle = Path()

    /** The game's picture, in this view. */
    private val stage = RectF()
    private val safe = Rect()
    private var arrows = emptyList<Arrow>()

    /** Last known position of the fingers that went down on an arrow, by pointer id. */
    private val thumbs = HashMap<Int, Pair<Float, Float>>()
    private var held = emptySet<Int>()
    private var mouse = NO_POINTER

    /** Number of players to show arrows for. */
    var players = 0
        set(v) {
            field = v
            placeArrows()
        }

    fun setStage(left: Int, top: Int, right: Int, bottom: Int) {
        stage.set(left.toFloat(), top.toFloat(), right.toFloat(), bottom.toFloat())
        placeArrows()
    }

    /** Margins to keep clear of the display cutout. */
    fun setSafeInsets(left: Int, top: Int, right: Int, bottom: Int) {
        safe.set(left, top, right, bottom)
        placeArrows()
    }

    private fun placeArrows() {
        arrows = when (players) {
            0 -> emptyList()
            1 -> column(true, Keys.DOWN) + column(false, Keys.UP)
            else -> column(true, Keys.W, Keys.S) + column(false, Keys.UP, Keys.DOWN)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q)
            systemGestureExclusionRects = arrows.map { a -> Rect().also { a.area.roundOut(it) } }
        updateKeys()
        invalidate()
    }

    /** Arrows stacked in a bottom corner; they only overlap the stage when there is no room beside it. */
    private fun column(left: Boolean, vararg keys: Int): List<Arrow> {
        val leftRoom = stage.left - safe.left - 2 * margin
        val rightRoom = width - safe.right - stage.right - 2 * margin
        // Same size on both sides, even when a cutout takes room on one.
        val w = min(leftRoom, rightRoom).coerceIn(MIN_WIDTH_DP * density, MAX_WIDTH_DP * density)
        val inset = margin + max(0f, (if (left) leftRoom else rightRoom) - w) / 2
        val x = if (left) safe.left + inset else width - safe.right - inset - w
        val h = if (keys.size == 1) min(height * 0.7f, w * 1.5f) else min(height * 0.4f, w)
        return keys.mapIndexed { i, key ->
            val bottom = height - safe.bottom - margin - (keys.lastIndex - i) * (h + margin)
            Arrow(key, key == Keys.UP || key == Keys.W, RectF(x, bottom - h, x + w, bottom))
        }
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) = placeArrows()

    override fun onDraw(canvas: Canvas) {
        for (a in arrows) {
            val pressed = a.key in held
            fill.color = Color.argb(if (pressed) 110 else 45, 255, 255, 255)
            canvas.drawRoundRect(a.area, margin, margin, fill)
            val r = min(a.area.width(), a.area.height()) * 0.25f
            val tip = if (a.up) -r else r
            triangle.rewind()
            triangle.moveTo(a.area.centerX(), a.area.centerY() + tip)
            triangle.lineTo(a.area.centerX() - r, a.area.centerY() - tip)
            triangle.lineTo(a.area.centerX() + r, a.area.centerY() - tip)
            triangle.close()
            fill.color = Color.argb(if (pressed) 255 else 170, 255, 255, 255)
            canvas.drawPath(triangle, fill)
        }
    }

    // ---- touch

    private fun arrowAt(x: Float, y: Float) = arrows.find { x >= it.area.left - margin && x < it.area.right + margin && y >= it.area.top - margin / 2 && y < it.area.bottom + margin / 2 }

    @SuppressLint("ClickableViewAccessibility")
    override fun onTouchEvent(e: MotionEvent): Boolean {
        val i = e.actionIndex
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN, MotionEvent.ACTION_POINTER_DOWN -> {
                val x = e.getX(i)
                val y = e.getY(i)
                if (arrowAt(x, y) != null) thumbs[e.getPointerId(i)] = x to y
                else if (mouse == NO_POINTER && stage.contains(x, y)) {
                    mouse = e.getPointerId(i)
                    onStage(x, y) { sx, sy -> player.mouseDown(sx, sy) }
                }
            }
            MotionEvent.ACTION_MOVE -> for (p in 0 until e.pointerCount) {
                val id = e.getPointerId(p)
                if (id in thumbs) thumbs[id] = e.getX(p) to e.getY(p)
                else if (id == mouse) onStage(e.getX(p), e.getY(p)) { sx, sy -> player.mouseMove(sx, sy) }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_POINTER_UP -> {
                thumbs -= e.getPointerId(i)
                if (e.getPointerId(i) == mouse) releaseMouse(e.getX(i), e.getY(i))
            }
            MotionEvent.ACTION_CANCEL -> {
                thumbs.clear()
                if (mouse != NO_POINTER) releaseMouse(OFF_STAGE.toFloat(), OFF_STAGE.toFloat())
            }
        }
        updateKeys()
        return true
    }

    /** A lifted finger, unlike a mouse, no longer hovers anything. */
    private fun releaseMouse(x: Float, y: Float) {
        mouse = NO_POINTER
        onStage(x, y) { sx, sy ->
            player.mouseUp(sx, sy)
            player.mouseMove(OFF_STAGE, OFF_STAGE)
        }
    }

    private fun onStage(x: Float, y: Float, action: Game.(Double, Double) -> Unit) {
        val sx = ((x - stage.left) * stageSize.width() / stage.width()).toDouble()
        val sy = ((y - stage.top) * stageSize.height() / stage.height()).toDouble()
        send { it.action(sx, sy) }
    }

    private fun updateKeys() {
        val now = thumbs.values.mapNotNullTo(HashSet()) { (x, y) -> arrowAt(x, y)?.key }
        if (now == held) return
        val before = held
        held = now
        send { game ->
            for (key in before - now) game.player.keyUp(key)
            for (key in now - before) game.player.keyDown(key)
        }
        invalidate()
    }
}

package fr.jerem.skywire2.android

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.RectF
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.ViewGroup
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import fr.jerem.skywire2.game.Game
import kotlin.math.ceil

/** Size of the movie. */
private const val STAGE_WIDTH = 550
private const val STAGE_HEIGHT = 400
private const val MAX_SCALE = 4

/** The game's picture, as large as fits, under the touch controls. */
@SuppressLint("ViewConstructor")
class GameView(context: Context, callback: SurfaceHolder.Callback, post: ((Game) -> Unit) -> Unit) : ViewGroup(context) {
    private val surface = SurfaceView(context).also {
        it.holder.addCallback(callback)
        addView(it)
    }
    val controls = ControlsView(context, RectF(0f, 0f, STAGE_WIDTH.toFloat(), STAGE_HEIGHT.toFloat()), post).also(::addView)

    init {
        ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets ->
            val cutout = insets.getInsets(WindowInsetsCompat.Type.displayCutout())
            controls.setSafeInsets(cutout.left, cutout.top, cutout.right, cutout.bottom)
            insets
        }
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        val w = MeasureSpec.getSize(widthMeasureSpec)
        val h = MeasureSpec.getSize(heightMeasureSpec)
        setMeasuredDimension(w, h)
        val stageWidth = minOf(w, h * STAGE_WIDTH / STAGE_HEIGHT)
        surface.measure(exactly(stageWidth), exactly(stageWidth * STAGE_HEIGHT / STAGE_WIDTH))
        controls.measure(exactly(w), exactly(h))
    }

    private fun exactly(size: Int) = MeasureSpec.makeMeasureSpec(size, MeasureSpec.EXACTLY)

    override fun onLayout(changed: Boolean, l: Int, t: Int, r: Int, b: Int) {
        val left = (r - l - surface.measuredWidth) / 2
        val top = (b - t - surface.measuredHeight) / 2
        surface.layout(left, top, left + surface.measuredWidth, top + surface.measuredHeight)
        controls.layout(0, 0, r - l, b - t)
        controls.setStage(surface.left, surface.top, surface.right, surface.bottom)
        // Drawn at a whole multiple of the stage, then scaled smoothly by the display: pixel art stays even.
        val scale = ceil(surface.width.toFloat() / STAGE_WIDTH - 0.05f).toInt().coerceIn(1, MAX_SCALE)
        surface.post { surface.holder.setFixedSize(STAGE_WIDTH * scale, STAGE_HEIGHT * scale) }
    }
}

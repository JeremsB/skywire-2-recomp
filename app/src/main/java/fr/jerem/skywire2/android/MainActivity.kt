package fr.jerem.skywire2.android

import android.content.ActivityNotFoundException
import android.content.Intent
import android.media.AudioManager
import android.os.Bundle
import android.view.Gravity
import android.view.KeyEvent
import android.view.SurfaceHolder
import android.view.ViewGroup.LayoutParams.MATCH_PARENT
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import androidx.activity.ComponentActivity
import androidx.activity.addCallback
import androidx.core.net.toUri
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import fr.jerem.skywire2.R
import fr.jerem.skywire2.game.Keys

private const val NITROME = "https://www.nitrome.com"

/** Keys of an attached keyboard or remote. */
private val KEYS = mapOf(
    KeyEvent.KEYCODE_DPAD_UP to Keys.UP,
    KeyEvent.KEYCODE_DPAD_DOWN to Keys.DOWN,
    KeyEvent.KEYCODE_W to Keys.W,
    KeyEvent.KEYCODE_S to Keys.S,
    KeyEvent.KEYCODE_SPACE to Keys.SPACE,
)

/** W and S by position as well, so player 2 keeps the same fingers on an AZERTY keyboard. */
private val PHYSICAL_KEYS = mapOf(17 to Keys.W, 31 to Keys.S)

class MainActivity : ComponentActivity(), SurfaceHolder.Callback {
    private lateinit var loop: GameLoop
    private var surface: SurfaceHolder? = null
    private var resumed = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        volumeControlStream = AudioManager.STREAM_MUSIC
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        WindowCompat.setDecorFitsSystemWindows(window, false)
        WindowCompat.getInsetsController(window, window.decorView).run {
            systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            hide(WindowInsetsCompat.Type.systemBars())
        }

        val content = FrameLayout(this)
        val status = TextView(this).apply {
            setText(R.string.loading)
            textSize = 16f
            gravity = Gravity.CENTER
            setBackgroundResource(R.color.surround)
        }
        val view = GameView(this, this) { loop.post(it) }
        loop = GameLoop(
            applicationContext,
            openNitrome = { runOnUiThread(::openNitrome) },
            onLoaded = { runOnUiThread { content.removeView(status) } },
            onPlayersChanged = { players -> runOnUiThread { view.controls.players = players } },
        )
        content.addView(view, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        content.addView(status, FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT))
        setContentView(content)

        onBackPressedDispatcher.addCallback(this) { loop.post { game -> if (!game.back()) runOnUiThread(::finish) } }
    }

    private fun openNitrome() {
        try {
            startActivity(Intent(Intent.ACTION_VIEW, NITROME.toUri()))
        } catch (_: ActivityNotFoundException) {
            // No browser on this device.
        }
    }

    // ---- the loop runs while the activity is in front and has a surface

    override fun onResume() {
        super.onResume()
        resumed = true
        updateLoop()
    }
    override fun onPause() {
        super.onPause()
        resumed = false
        updateLoop()
    }
    override fun surfaceCreated(holder: SurfaceHolder) {
        surface = holder
        updateLoop()
    }
    override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) = Unit
    override fun surfaceDestroyed(holder: SurfaceHolder) {
        surface = null
        updateLoop()
    }
    private fun updateLoop() {
        val holder = surface
        if (resumed && holder != null) loop.start(holder) else loop.stop()
    }

    override fun onDestroy() {
        super.onDestroy()
        loop.release()
    }

    // ---- keyboard

    override fun onKeyDown(keyCode: Int, event: KeyEvent): Boolean {
        val keys = gameKeys(event)
        if (keys.isEmpty()) return super.onKeyDown(keyCode, event)
        if (event.repeatCount == 0) loop.post { game -> keys.forEach(game.player::keyDown) }
        return true
    }
    override fun onKeyUp(keyCode: Int, event: KeyEvent): Boolean {
        val keys = gameKeys(event)
        if (keys.isEmpty()) return super.onKeyUp(keyCode, event)
        loop.post { game -> keys.forEach(game.player::keyUp) }
        return true
    }
    private fun gameKeys(event: KeyEvent) = setOfNotNull(KEYS[event.keyCode], PHYSICAL_KEYS[event.scanCode])

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (!hasFocus) loop.post { it.player.releaseKeys() }
    }
}

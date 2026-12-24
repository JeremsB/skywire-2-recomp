package fr.jerem.skywire2

import fr.jerem.skywire2.platform.Behaviours
import fr.jerem.skywire2.platform.MouseTarget
import fr.jerem.skywire2.platform.Movie
import fr.jerem.skywire2.platform.MovieClip
import fr.jerem.skywire2.platform.Player
import fr.jerem.skywire2.platform.Script
import fr.jerem.skywire2.platform.ScriptFactory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class PlayerTest {
    /** One sprite named "clip" at (100, 50) on a one-frame stage; shape 1 and sprite 3 are 10 × 10 squares. */
    private fun stage(frameCount: Int, frames: String, scripts: Map<String, ScriptFactory> = emptyMap()): Player {
        val movie = """{
            "stage": [0, 0, 550, 400], "fps": 25, "exports": {"symbol": 2}, "bitmaps": {}, "sounds": {},
            "chars": {
                "0": {"k": "sprite", "n": 1, "f": {"1": {"o": [{"d": 1, "id": 2, "m": [1, 0, 0, 1, 100, 50], "n": "clip"}]}}},
                "1": {"k": "shape", "b": [0, 0, 10, 10], "p": [{"c": [0, 0, 0, 255], "d": [[0, 0, 10, 0, 10, 10, 0, 10, 0, 0]]}]},
                "2": {"k": "sprite", "n": $frameCount, "f": $frames},
                "3": {"k": "sprite", "n": 1, "f": {"1": {"o": [{"d": 1, "id": 1, "m": [1, 0, 0, 1, 0, 0]}]}}}
            }
        }"""
        return Player(Movie.parse(movie), Behaviours(scripts), Silence).also { it.start() }
    }

    private val Player.clip get() = root.clip("clip")

    @Test
    fun `jumping back clears a colour effect the target frame does not define`() {
        val clip = stage(
            2,
            """{"1": {"l": "up", "o": [{"d": 1, "id": 1, "m": [1, 0, 0, 1, 0, 0]}], "stop": 1},
                "2": {"l": "over", "o": [{"d": 1, "v": 1, "x": [0.5, 0.5, 0.5, 0.4, 128, 128, 128, 0]}], "stop": 1}}""",
        ).clip
        clip.gotoAndStop("over")
        assertEquals(0.4, clip.kids[0].alpha, 0.0)
        clip.gotoAndStop("up")
        assertNull(clip.kids[0].tint)
        assertEquals(1.0, clip.kids[0].alpha, 0.0)
    }

    @Test
    fun `a looping timeline keeps a child placed on frame 1 but recreates one placed later`() {
        val player = stage(2, """{"1": {"o": [{"d": 1, "id": 3, "n": "kept"}]}, "2": {"o": [{"d": 2, "id": 3, "n": "rebuilt"}]}}""")
        val clip = player.clip
        player.tick()
        val kept = clip.clip("kept")
        val rebuilt = clip.clip("rebuilt")
        player.tick()
        assertSame(kept, clip.child("kept"))
        assertNull(clip.child("rebuilt"))
        player.tick()
        assertNotSame(rebuilt, clip.clip("rebuilt"))
    }

    @Test
    fun `a script sees its children when constructed and may change frame`() {
        class Symbol(clip: MovieClip) : Script(clip) {
            val sawChild = clip.child("child") != null

            init {
                clip.gotoAndStop(2)
            }
        }
        val clip = stage(
            2,
            """{"1": {"o": [{"d": 1, "id": 3, "n": "child"}]}, "2": {"o": [{"d": 2, "id": 3, "n": "second"}]}}""",
            mapOf("symbol" to ::Symbol),
        ).clip
        assertTrue(clip.scriptAs<Symbol>().sawChild)
        assertEquals(2, clip.frame)
        assertTrue(clip.child("second") is MovieClip)
    }

    @Test
    fun `hitTest counts hidden clips, the mouse does not`() {
        val player = stage(1, """{"1": {"o": [{"d": 1, "id": 3, "n": "child"}]}}""")
        val clip = player.clip
        clip.mouseTarget = object : MouseTarget {}
        assertSame(clip, player.mouseMove(105.0, 55.0))
        clip.clip("child").visible = false
        assertTrue(clip.hitTest(105.0, 55.0))
        assertFalse(clip.hitTest(115.0, 55.0))
        assertNull(player.mouseMove(105.0, 55.0))
    }

    @Test
    fun `a press released elsewhere does not click`() {
        val player = stage(1, """{"1": {"o": [{"d": 1, "id": 1}]}}""")
        var clicks = 0
        player.clip.mouseTarget = object : MouseTarget {
            override fun onRelease() {
                clicks++
            }
        }
        player.mouseDown(105.0, 55.0)
        player.mouseUp(300.0, 300.0)
        assertEquals(0, clicks)
        player.mouseDown(105.0, 55.0)
        player.mouseUp(105.0, 55.0)
        assertEquals(1, clicks)
    }
}

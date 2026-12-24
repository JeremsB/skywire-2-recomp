package fr.jerem.skywire2

import fr.jerem.skywire2.game.CableCar
import fr.jerem.skywire2.game.Game
import fr.jerem.skywire2.game.Keys
import fr.jerem.skywire2.game.OxygenMeter
import fr.jerem.skywire2.game.Progress
import fr.jerem.skywire2.game.Score
import fr.jerem.skywire2.game.TOTAL_LEVELS
import fr.jerem.skywire2.game.TrackClip
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class GameTest {
    private val Game.popup get() = root.clip("popup_holder").clip("popup")

    /** Puts a car just before the finish and lets it cross. */
    private fun Game.finish(car: CableCar) {
        car.wire = level.wires.lastIndex
        car.position = level.wires.last().size - 5
        car.jumping = false
        car.speed = 10
        player.tick()
        assertTrue(car.levelComplete)
    }

    private fun everyLevel(players: Int) {
        for (level in 1..TOTAL_LEVELS) {
            val game = startLevel(level, players)
            game.player.keyDown(Keys.UP)
            game.player.keyDown(Keys.W)
            game.until("outcome of level $level", 4000) { game.popups.shown != null }
            assertTrue(game.engine.cars.all { it.finished })
        }
    }

    @Test
    fun `every level can be driven to an outcome, one player`() = everyLevel(1)

    @Test
    fun `every level can be driven to an outcome, two players`() = everyLevel(2)

    @Test
    fun `from the title screen to a level, then on to the next one`() {
        val game = boot()
        val root = game.root
        game.reach("title_screen")
        game.click(root.symbol("play_button"))
        game.reach("game_select")
        game.click(root.symbol("one_player_button"))
        game.reach("level_select")
        game.click(root.clip("level_2"))
        game.run(30)
        assertTrue("locked levels do not start", game.isOn("level_select"))

        game.click(root.clip("level_1"))
        game.until("level 1", 50) { game.controlledPlayers == 1 }
        game.until("go", 400) { !game.paused }
        game.finish(game.car)
        game.until("result", 400) { game.popups.shown != null }
        game.run(30)
        assertEquals(3 * game.timer(1).timeLeft, game.score)
        assertEquals("level 01 cleared", game.popup.text("level_text").text)
        assertTrue(game.progress.isUnlocked(2))

        game.click(game.popup.symbol("next_level_button"))
        game.until("level 2", 200) { game.controlledPlayers == 1 && root.clip("level_display").text("level_text").text == "level 02" }
        assertTrue("score carries over", game.score > 0)
    }

    @Test
    fun `touching the intro skips it, its copyright line opens the site`() {
        var visits = 0
        val game = boot(openNitrome = { visits++ })
        fun touch(x: Double, y: Double) {
            game.player.mouseDown(x, y)
            game.player.mouseUp(x, y)
        }
        game.reach("nitrome")
        touch(275.0, 393.0)
        assertEquals(1, visits)
        assertTrue(game.isOn("nitrome"))
        touch(275.0, 200.0)
        game.until("the title", 30) { game.isOn("title_screen") }
        assertEquals(1, visits)
    }

    @Test
    fun `losing every passenger ends the game, the score goes on the board`() {
        val game = startLevel(1)
        game.score = 1234
        game.car.drown()
        game.until("game over", 400) { game.popups.shown != null }
        game.run(30)
        assertEquals("game_over_1", game.popups.shown)
        game.click(game.popup.symbol("submit_score_button"))
        game.reach("submit_score")
        val panel = game.root.clip("score_submit_panel")
        for (letter in "BOB") game.click(panel.clip(letter.toString()))
        assertEquals("BOB", panel.text("name_text").text)
        game.click(panel.clip("submit_button"))
        game.reach("scores")
        game.run(40)
        assertEquals(listOf(Score("BOB", 1234)), game.progress.scores)
        val board = game.root.clip("hiscoreboard")
        assertTrue(board.clip("score_line_1").visible)
        assertEquals("BOB", board.clip("score_line_1").text("name_text").text)
        assertFalse(board.clip("score_line_2").visible)
    }

    @Test
    fun `two players, the level ends once both cars are done and the first home wins`() {
        val game = startLevel(1, 2)
        val (first, second) = game.engine.cars
        game.finish(second)
        game.run(200)
        assertNull(game.popups.shown)
        game.finish(first)
        game.until("result", 400) { game.popups.shown != null }
        game.run(5)
        assertEquals("level_complete_2", game.popups.shown)
        assertEquals("winner - player 2", game.popup.text("winner_text").text)
        assertEquals(mapOf(1 to 0, 2 to 1), game.wins)
    }

    @Test
    fun `a hit costs one passenger, then the car is safe while it blinks`() {
        val game = startLevel(1)
        game.car.hurt()
        game.car.hurt()
        assertEquals(2, game.car.lives)
        assertTrue(game.car.stunned)
        game.run(45)
        assertFalse(game.car.stunned)
        assertEquals(1.0, game.car.car.alpha, 0.0)
    }

    @Test
    fun `pausing freezes the clock and the cars`() {
        val game = startLevel(1)
        game.player.keyDown(Keys.UP)
        game.run(20)
        game.engine.pauseGame()
        fun state() = game.car.position to game.timer(1).timeLeft
        val before = state()
        game.run(50)
        assertEquals(before, state())
        game.engine.unpauseGame()
        game.run(20)
        assertTrue(game.car.position > before.first)
    }

    @Test
    fun `breakable wire gives way after the car has used it`() {
        val game = startLevel(17)
        game.player.keyDown(Keys.UP)
        fun broken() = game.engine.clip.clip("game_1").clip("content_holder").clip("track_holder").clips()
            .mapNotNull { it.script as? TrackClip }.filter { it.broken }
        game.until("a broken piece", 200) { broken().isNotEmpty() }
        assertTrue(broken().all { it.piece.breakable })
    }

    @Test
    fun `running out of oxygen drowns the passengers`() {
        val game = startLevel(9)
        val view = game.engine.clip.clip("game_1")
        val wire = game.level.wires[0]
        val deepest = wire.indices.maxBy { wire[it].y }
        assertTrue(wire[deepest].y > game.level.waterPos)
        // Parks the car on the deepest point of the wire, safe from creatures.
        fun parked() = game.car.run {
            speed = 0
            position = deepest
            stunned = true
            stunnedFrames = 0
        }
        repeat(5) {
            parked()
            game.run(1)
        }
        assertTrue(view.clip("oxygen_meter").scriptAs<OxygenMeter>().active)
        game.until("a bubble", 60) {
            parked()
            view.clip("content_holder").clip("bubble_holder").clips().isNotEmpty()
        }
        game.until("drowning", 800) {
            if (!game.car.finished) parked()
            game.car.lives == 0
        }
        assertTrue(game.car.gameOver)
    }

    @Test
    fun `progress survives a restart`() {
        val store = MemoryStore()
        Progress(store).run {
            unlock(2)
            setCar(2, 7)
            musicOn = false
            addScore("LOW", 10)
            addScore("HIGH", 20)
        }
        Progress(store).run {
            assertTrue(isUnlocked(2))
            assertFalse(isUnlocked(3))
            assertEquals(listOf(1, 7), listOf(getCar(1), getCar(2)))
            assertFalse(musicOn)
            assertTrue(sfxOn)
            assertEquals(listOf("HIGH", "LOW"), scores.map { it.name })
        }
    }

    @Test
    fun `back pauses a level, resumes it, and climbs from screen to screen`() {
        val game = startLevel(1)
        assertTrue(game.back())
        game.run(30)
        assertTrue(game.paused)
        assertEquals("game_paused", game.popups.shown)
        assertTrue(game.back())
        game.run(30)
        assertFalse(game.paused)

        game.car.drown()
        game.until("game over", 400) { game.popups.shown != null }
        for (screen in listOf("level_select", "game_select", "title_screen")) {
            assertTrue(game.back())
            game.reach(screen)
        }
        assertFalse("nothing before the title", game.back())
    }

    @Test
    fun `a popup closed within the frame that opened it does not come back`() {
        val game = startLevel(1)
        game.interrupt()
        game.back()
        game.run(30)
        assertFalse(game.paused)
        assertNull(game.popups.shown)
    }
}

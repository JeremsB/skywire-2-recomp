package fr.jerem.skywire2.game

import fr.jerem.skywire2.platform.FrameScript
import fr.jerem.skywire2.platform.MovieClip
import fr.jerem.skywire2.platform.frameKey

private const val PEOPLE = 25

/**
 * Code attached to timeline frames of the original movie, by sprite id then frame.
 * Frames that only stop() are handled by the platform.
 */
fun timelineScripts(game: Game): Map<Int, FrameScript> = buildMap {
    fun on(sprite: Int, vararg frames: Int, script: FrameScript) = frames.forEach { put(frameKey(sprite, it), script) }
    fun thenStop(script: FrameScript): FrameScript = {
        script(it)
        it.stop()
    }
    val play: FrameScript = { it.play() }
    val stop: FrameScript = { it.stop() }

    // Main timeline.
    on(0, 1) {}
    on(0, 2, script = stop)
    on(0, 14) {
        game.music.startMenuMusic()
        it.gotoAndStop("title_screen")
    }
    on(0, 75, script = thenStop { it.text("game_text").text = if (game.playerNum == 1) "one player game" else "two player game" })
    on(0, 85) {
        game.loadLevel()
        it.gotoAndStop("game")
    }
    on(0, 95, script = thenStop { game.engine.init() })
    on(0, 105) { it.gotoAndStop("load_game") }

    on(173, 9) { it.scriptAs<Transition>().performTask() }
    on(253, 25) { it.parentClip.gotoAndStop("fly") }
    on(277, 1) {}
    on(277, 40) { it.scriptAs<Bubble>().restart(51.5) }
    on(285, 1) {}
    on(285, 51) { it.scriptAs<Bubble>().restart(59.8) }
    on(376, 36) { it.setPlaying(!it.parentClip.scriptAs<Croc>().done) }
    on(481, 36) {
        it.moveTo(-500.0, -500.0)
        game.engine.finishFall(viewId(it.parentClip.parentClip))
    }

    // Car: start animation, then passengers walking off.
    on(486, 28) { game.engine.ready(viewId(it.parentClip.parentClip)) }
    on(486, 100, script = thenStop { game.engine.go(viewId(it.parentClip.parentClip)) })
    on(486, 180, 251, 331, 402, 482, 553, script = thenStop { game.engine.finishExitPeople(viewId(it.parentClip.parentClip)) })
    on(486, 554, script = stop)

    on(534, 10, script = play)
    for (levelButton in listOf(671, 1721)) on(levelButton, 10, 20, script = thenStop { it.scriptAs<LevelButton>().doDisplay() })
    on(673, 16) { it.setPlaying(!it.scriptAs<MessageDisplay>().fixed) }

    // Creatures.
    for (bird in listOf(801, 816)) on(bird, 28) { it.parentClip.gotoAndStop("hover") }
    for (leftward in listOf(855, 1119)) on(leftward, 1) { it.scriptAs<Directed>().dir = -1 }
    for (rightward in listOf(856, 1120)) on(rightward, 1) { it.scriptAs<Directed>().dir = 1 }
    on(1031, 69, script = thenStop { it.parentClip.scriptAs<Parrot>().finishFly() })
    on(1048, 1, script = thenStop { it.parentClip.scriptAs<KillerWhale>().finishLaunch() })
    on(1048, 2, script = play)
    on(1048, 32) { it.parentClip.scriptAs<KillerWhale>().checkCableCar() }
    on(1048, 63) { it.parentClip.scriptAs<KillerWhale>().checkWon() }
    on(1071, 85, script = thenStop { it.parentClip.scriptAs<Cobra>().finishDance() })
    on(1076, 200) { it.parentClip.scriptAs<KillerWhaleFlip>().finishLaunch() }
    on(1216, 50, script = thenStop { it.parentClip.scriptAs<Rhino>().finishCharge() })
    on(1217, 80, script = thenStop { it.parentClip.scriptAs<Rhino>().finishReverse() })
    on(1218, 1, 10, 20, script = thenStop { it.scriptAs<Rhino>().facing = 1 })
    on(1219, 1, 10, 20, script = thenStop { it.scriptAs<Rhino>().facing = -1 })
    on(1243, 59) { it.parentClip.play() }
    on(1244, 1, 121, 251, 381, 511) { it.parentClip.clip("body").gotoAndStop(1) }
    on(1244, 120, 250, 380, 510, script = thenStop {
        it.clip("feathers").gotoAndPlay("out")
        it.parentClip.clip("body").gotoAndStop(2)
    })
    on(1288, 1, script = thenStop { it.parentClip.scriptAs<Kangaroo>().finishFire() })
    on(1307, 113) { it.parentClip.scriptAs<RubberDucky>().finishDive() }

    // Blue whale: three passes each way, the later ones starting where the previous one ended.
    fun whalePass(same: String, opposite: String): FrameScript = {
        val whale = it.scriptAs<Whale>()
        whale.passes = (whale.passes + 1) % 3
        it.gotoAndPlay(if (whale.passes > 0) same else opposite)
    }
    on(1365, 1) { it.scriptAs<Whale>().passes = 0 }
    on(1365, 2) { if (it.scriptAs<Whale>().passes > 0) it.x -= 200 }
    on(1365, 129, script = whalePass("move_left", "move_right"))
    on(1365, 130) { if (it.scriptAs<Whale>().passes > 0) it.x += 200 }
    on(1365, 259, script = whalePass("move_right", "move_left"))

    on(1574, 1065) { it.gotoAndPlay("start") }
    on(1671, 73) { it.gotoAndPlay("jump") }

    // Popups.
    on(1779, 2) { showLevelCleared(game, it) }
    on(1779, 15, 50, 66, 84, 103) { showResult(game, it) }
    on(1779, 28, script = thenStop { it.text("total_score").text = game.score.toString() })
    on(1779, 39, script = stop)
    on(1779, 122, script = thenStop { showEveryone(it) { i -> i } })
    on(1779, 134, script = thenStop { showEveryone(it) { i -> PEOPLE + 1 - i } })
    on(1780, 2) { holder ->
        // Null when the popup was closed again within the same frame.
        holder.scriptAs<PopUpHolder>().shown?.let(holder.clip("popup")::gotoAndStop)
    }

    on(1781, 1) { it.scriptAs<Queue>().advance() }
    on(1781, 27) { it.gotoAndPlay(1) }
    on(1787, 15, script = thenStop { it.parentClip.clip("submit_button").scriptAs<SubmitButton>().submitScore() })
    on(2378, 188, script = thenStop { game.goTo("pre_title_screen") })
    on(2392, 1) { logo -> for (seat in 1..3) logo.clip("car").clip("person_$seat").gotoAndStop(game.randomPerson()) }
}

private fun showResult(game: Game, c: MovieClip) {
    val levelScore = game.livesLeft * game.timeLeft
    game.score += levelScore
    c.text("people_score").text = game.livesLeft.toString()
    c.text("time_score").text = game.timeLeft.toString()
    c.text("level_score").text = levelScore.toString()
    c.text("total_score").text = game.score.toString()
    // Only the single-player popups show the passengers, and not the very last one.
    game.engine.people.forEachIndexed { i, person ->
        val portrait = c.clipOrNull("person_${i + 1}") ?: return@forEachIndexed
        portrait.gotoAndStop(person)
        portrait.visible = i < game.livesLeft
    }
    if (game.playerNum == 2) {
        for ((id, wins) in game.wins) {
            c.clip("car_$id").gotoAndStop(game.progress.getCar(id))
            c.text("wins_$id").text = wins.toString()
        }
        c.text("winner_text").text = "winner - player ${game.winner}"
    }
    c.stop()
}

private fun showLevelCleared(game: Game, c: MovieClip) {
    showResult(game, c)
    val level = game.selectedLevel
    c.text("level_text").text = if (level > LAST_NEW_LEVEL) "level cleared" else "level ${pad(level, 2)} cleared"
}

private fun showEveryone(c: MovieClip, order: (Int) -> Int) {
    for (i in 1..PEOPLE) c.clip("person_$i").clip("person").gotoAndStop(order(i))
}

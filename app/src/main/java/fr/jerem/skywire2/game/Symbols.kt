package fr.jerem.skywire2.game

import fr.jerem.skywire2.platform.MovieClip
import fr.jerem.skywire2.platform.Script
import fr.jerem.skywire2.platform.ScriptFactory

private const val TRACK_PIECES = 28

/** Which script drives which symbol of the movie, by linkage name. */
fun symbolScripts(game: Game): Map<String, ScriptFactory> = buildMap {
    fun on(vararg linkages: String, make: ScriptFactory) = linkages.forEach { put(it, make) }
    fun creature(vararg ids: Int, make: (Game, MovieClip) -> Script) = ids.forEach { id -> put("object_$id") { make(game, it) } }
    fun button(linkage: String, action: (MovieClip) -> Unit) = on(linkage) { HoverButton(game, it, action) }

    on("SkywireWood") { PixelText(it, "wood") }
    on("SkywireBlue") { PixelText(it, "blue") }
    on("preloader") { Preloader(game, it) }
    on("transition_tween") { Transition(game, it) }
    on("music_controller") { MusicController(game, it) }
    on("sfx_manager") { SfxManager(game, it) }
    on("music_toggle") { Toggle(game, it, game.progress::musicOn) { game.music.toggleMusic() } }
    on("fx_toggle") { Toggle(game, it, game.progress::sfxOn) { game.progress.sfxOn = !game.progress.sfxOn } }
    on("noclicks") { NoClicks(game, it) }

    button("play_button") { game.goTo("game_select") }
    button("help_button") { game.goTo("help") }
    button("credits_button") { game.goTo("credits") }
    button("scores_button") { game.goTo("scores") }
    button("back_button") { game.goTo(if (it.name == "back_level_select") "game_select" else "title_screen") }
    for ((linkage, count) in listOf("one_player_button" to 1, "two_player_button" to 2)) button(linkage) {
        game.playerNum = count
        game.goTo("level_select")
    }
    button("pause_button") { game.popups.displayPopUp("game_paused") }
    button("gamehelp_button") { game.popups.displayPopUp("game_help") }
    button("continue_game_button") { game.resumeLevel() }
    button("continue_end_button") { it.parentClip.gotoAndStop(if (it.name == "continue_2") "prize_2" else "prize") }
    button("back_to_menu_button") { game.leaveLevel("level_select") }
    on("submit_score_button") { SubmitScoreButton(game, it) }
    on("next_level_button") { ReloadButton(game, it) { selectedLevel++ } }
    on("try_again_button") { ReloadButton(game, it) { score = 0 } }

    on("level_select_button") { LevelButton(game, it, firstLevel = 1) }
    on("old_level_select_button") { LevelButton(game, it, firstLevel = LAST_NEW_LEVEL + 1) }
    on("cable_car_selector") { CableCarSelector(game, it) }
    on("queue_anim") { Queue(game, it) }

    on("hiscore_board") { HiscoreBoard(game, it) }
    on("score_line") { HiscoreLine(game, it) }
    on("arrow_button", "next_arrow_button") {
        PressButton(game, it) { arrow -> arrow.parentClip.scriptAs<HiscoreBoard>().turnPage(if (arrow.name == "prev_arrow") -1 else 1) }
    }
    on("score_submit_panel") { ScoreSubmitPanel(game, it) }
    on("letter_button_a") { LetterButton(game, it) }
    on("clear_button") { PressButton(game, it) { button -> button.parentClip.scriptAs<ScoreSubmitPanel>().clear() } }
    on("submit_button2") { SubmitButton(game, it) }

    on("game_holder") { GameEngine(game, it) }
    on("level_display") { LevelDisplay(game, it) }
    on("message_display") { MessageDisplay(game, it) }
    on("popup_holder") { PopUpHolder(game, it) }
    on("timer") { Timer(game, it) }
    on("oxygen_meter") { OxygenMeter(game, it) }

    on("bat") { Bat(game, it) }
    on("croc") { Croc(game, it) }
    on("bomb") { Bomb(game, it) }
    on("bubble_anim_1", "bubble_anim_2") { Bubble(game, it) }
    on("confetti") { Confetti(game, it) }
    on("confetti_holder") { ConfettiHolder(game, it) }
    creature(36, 73, 74, 75, make = ::Panda)
    creature(37, 38, make = ::Bee)
    creature(39, make = ::Butterfly)
    creature(53, make = ::Parrot)
    creature(54, make = ::KillerWhale)
    creature(56, make = ::Cobra)
    creature(57, make = ::KillerWhaleFlip)
    creature(59, 60, make = ::Octopus)
    creature(77, 78, make = ::Rhino)
    creature(83, 84, make = ::Kangaroo)
    creature(85, make = ::RubberDucky)
    creature(86, make = ::Elephant)
    creature(88, make = ::Whale)
    creature(122, make = ::Panther)
    creature(123, make = ::Vulture)
    creature(127, make = ::Egg)
    for (id in 1..TRACK_PIECES) for (dir in 0..1) on("track_clip_${id}_$dir") { TrackClip(game, it) }
}

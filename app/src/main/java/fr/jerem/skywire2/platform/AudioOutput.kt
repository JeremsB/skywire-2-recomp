package fr.jerem.skywire2.platform

interface AudioOutput {
    /** @param id key of [Movie.sounds] */
    fun play(id: String, loop: Boolean = false, volume: Double = 1.0): Voice
}

interface Voice {
    fun stop()
    fun setVolume(volume: Double)
}

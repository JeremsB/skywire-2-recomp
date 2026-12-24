package fr.jerem.skywire2.android

import android.content.Context
import android.content.res.AssetManager
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.SoundPool
import fr.jerem.skywire2.platform.AudioOutput
import fr.jerem.skywire2.platform.Sound
import fr.jerem.skywire2.platform.Voice

private const val MAX_EFFECTS = 8

/** Longer sounds are music: streamed instead of being held decoded by the SoundPool. */
private const val EFFECT_SECONDS = 10

/** Plays the movie's sounds. Not thread-safe: belongs to the game thread. */
class SoundPlayer(context: Context, private val sounds: Map<String, Sound>) : AudioOutput {
    private val assets: AssetManager = context.assets
    private val manager = context.getSystemService(AudioManager::class.java)
    private val attributes = AudioAttributes.Builder()
        .setUsage(AudioAttributes.USAGE_GAME)
        .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
        .build()
    private val focus = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN).setAudioAttributes(attributes).build()

    private val pool = SoundPool.Builder().setMaxStreams(MAX_EFFECTS).setAudioAttributes(attributes).build()
    private val effects = sounds.filterValues { it.duration < EFFECT_SECONDS }.mapValues { (id) -> open(id).use { pool.load(it, 1) } }
    private val music = HashSet<LoopingTrack>()

    private fun open(id: String) = assets.openFd("sounds/$id.mp3")

    override fun play(id: String, loop: Boolean, volume: Double): Voice {
        val effect = effects[id]
        if (effect == null || loop) {
            val track = LoopingTrack(open(id), sounds.getValue(id), attributes, volume) { music -= it }
            music += track
            return track
        }
        val gain = volume.toFloat()
        val stream = pool.play(effect, gain, gain, 1, 0, 1f)
        return object : Voice {
            override fun stop() = pool.stop(stream)
            override fun setVolume(volume: Double) = pool.setVolume(stream, volume.toFloat(), volume.toFloat())
        }
    }

    fun resume() {
        manager.requestAudioFocus(focus)
        pool.autoResume()
        for (track in music) track.setPaused(false)
    }

    fun pause() {
        pool.autoPause()
        for (track in music) track.setPaused(true)
        manager.abandonAudioFocusRequest(focus)
    }

    fun release() {
        for (track in music.toList()) track.stop()
        pool.release()
    }
}

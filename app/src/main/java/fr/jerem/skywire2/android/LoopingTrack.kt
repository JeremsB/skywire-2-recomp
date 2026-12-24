package fr.jerem.skywire2.android

import android.content.res.AssetFileDescriptor
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import fr.jerem.skywire2.platform.Sound
import fr.jerem.skywire2.platform.Voice
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

private const val CHUNK = 2048
private const val CODEC_TIMEOUT_US = 10_000L

/** Samples that Android's MP3 decoder already drops from the start of a stream. */
private const val DECODER_DELAY = 529

/**
 * Endless playback of an MP3 without a gap: MediaPlayer would replay the encoder padding at each turn.
 * The sound is played while it is being decoded, then again and again from memory.
 */
class LoopingTrack(
    private val file: AssetFileDescriptor,
    private val sound: Sound,
    private val attributes: AudioAttributes,
    volume: Double,
    private val onStop: (LoopingTrack) -> Unit,
) : Voice {
    private val lock = ReentrantLock()
    private val changed = lock.newCondition()

    // Guarded by lock.
    private var output: AudioTrack? = null
    private var gain = volume.toFloat()
    private var paused = false
    private var stopped = false

    init {
        thread(name = "music", block = ::run)
    }

    override fun setVolume(volume: Double) = lock.withLock<Unit> {
        gain = volume.toFloat()
        output?.setVolume(gain)
    }

    fun setPaused(on: Boolean) = lock.withLock {
        paused = on
        output?.let { if (on) it.pause() else it.play() }
        changed.signal()
    }

    override fun stop() {
        lock.withLock {
            stopped = true
            output?.pause()
            changed.signal()
        }
        onStop(this)
    }

    private fun run() {
        val extractor = MediaExtractor()
        file.use { extractor.setDataSource(it.fileDescriptor, it.startOffset, it.length) }
        extractor.selectTrack(0)
        val format = extractor.getTrackFormat(0)
        val rate = format.getInteger(MediaFormat.KEY_SAMPLE_RATE)
        val start = (sound.offset * rate).toInt() - DECODER_DELAY
        val samples = ShortArray(start + (sound.duration * rate).toInt())
        val track = open(rate)
        try {
            var written = start
            decode(extractor, format, samples) { decoded ->
                if (decoded > written) write(track, samples, written, decoded).also { written = decoded } else !isStopped()
            }
            var playing = write(track, samples, written, samples.size)
            while (playing) playing = write(track, samples, start, samples.size)
        } finally {
            lock.withLock { output = null }
            track.release()
        }
    }

    private fun open(rate: Int): AudioTrack {
        val format = AudioFormat.Builder()
            .setSampleRate(rate)
            .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
            .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
            .build()
        val smallest = AudioTrack.getMinBufferSize(rate, AudioFormat.CHANNEL_OUT_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val track = AudioTrack.Builder()
            .setAudioAttributes(attributes)
            .setAudioFormat(format)
            .setBufferSizeInBytes(maxOf(smallest, 4 * CHUNK * Short.SIZE_BYTES))
            .build()
        lock.withLock {
            output = track
            track.setVolume(gain)
            if (!paused && !stopped) track.play()
        }
        return track
    }

    private fun isStopped() = lock.withLock { stopped }

    /** Plays a range of samples, waiting while paused. False once stopped. */
    private fun write(track: AudioTrack, samples: ShortArray, from: Int, to: Int): Boolean {
        var at = from
        while (at < to) {
            lock.withLock {
                while (paused && !stopped) changed.await()
                if (stopped) return false
            }
            // Short when the track gets paused meanwhile.
            val count = track.write(samples, at, minOf(CHUNK, to - at))
            check(count >= 0) { "AudioTrack.write: $count" }
            at += count
        }
        return true
    }

    /** Fills [samples], calling [onProgress] with the number decoded so far for as long as it returns true. */
    private fun decode(extractor: MediaExtractor, format: MediaFormat, samples: ShortArray, onProgress: (Int) -> Boolean) {
        val codec = MediaCodec.createDecoderByType(format.getString(MediaFormat.KEY_MIME)!!)
        try {
            codec.configure(format, null, null, 0)
            codec.start()
            val info = MediaCodec.BufferInfo()
            var fed = false
            var decoded = 0
            while (decoded < samples.size) {
                if (!fed) {
                    val input = codec.dequeueInputBuffer(CODEC_TIMEOUT_US)
                    if (input >= 0) {
                        val size = extractor.readSampleData(codec.getInputBuffer(input)!!, 0)
                        fed = size < 0
                        if (fed) codec.queueInputBuffer(input, 0, 0, 0, MediaCodec.BUFFER_FLAG_END_OF_STREAM)
                        else codec.queueInputBuffer(input, 0, size, extractor.sampleTime, 0)
                        extractor.advance()
                    }
                }
                val output = codec.dequeueOutputBuffer(info, CODEC_TIMEOUT_US)
                if (output < 0) continue
                val pcm = codec.getOutputBuffer(output)!!.asShortBuffer()
                val count = minOf(pcm.remaining(), samples.size - decoded)
                pcm.get(samples, decoded, count)
                decoded += count
                codec.releaseOutputBuffer(output, false)
                if (!onProgress(decoded) || info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM != 0) return
            }
        } finally {
            codec.release()
            extractor.release()
        }
    }
}

package com.example.app.share

import android.media.AudioAttributes
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioTrack
import android.util.Log
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit

/// Streaming PCM playback for relay share audio.
///
/// Dart decrypts each relay audio frame and hands the raw
/// PCM16LE 16000 Hz mono bytes here through the "tabut/relay"
/// playAudio method. Chunks land in a bounded queue and a
/// dedicated writer thread feeds an AudioTrack in MODE_STREAM.
///
/// The queue is capped (~0.5 second): when the network bursts
/// faster than real time, the OLDEST chunks are dropped
/// instead of letting playback lag grow — for live voice a
/// short skip beats drifting seconds behind.
///
/// USAGE_MEDIA / CONTENT_TYPE_SPEECH at full track volume:
/// share voice rides the media volume, so headphones and
/// the loudspeaker are properly loud. It used to ride
/// USAGE_VOICE_COMMUNICATION (call/earpiece volume), which
/// was very quiet on headphones. This player is share-only
/// (calls have their own audio path), so nothing else
/// changes volume behaviour.
object RelayAudioPlayer {

    private const val TAG = "RelayAudioPlayer"
    private const val SAMPLE_RATE = 16000
    private const val MAX_QUEUED_CHUNKS = 12 // ~0.5 s of 40 ms chunks

    private val queue = LinkedBlockingQueue<ByteArray>()

    @Volatile
    private var running: Boolean = false

    private var track: AudioTrack? = null
    private var writerThread: Thread? = null

    /** Output chosen in the share audio sheet (earpiece /
     * speaker / Bluetooth / wired). Applied to the live
     * track and to every track created afterwards; null
     * hands routing back to the system. */
    @Volatile
    private var preferredDevice: AudioDeviceInfo? = null

    fun setPreferredDevice(device: AudioDeviceInfo?) {
        preferredDevice = device
        runCatching { track?.setPreferredDevice(device) }
    }

    /// Queues one PCM chunk for playback, starting the track
    /// lazily on the first chunk. False when the track cannot
    /// be created (Dart then hears silence, never a crash).
    @Synchronized
    fun play(data: ByteArray): Boolean {
        if (data.isEmpty()) return false
        if (!ensureStarted()) return false
        while (queue.size >= MAX_QUEUED_CHUNKS) {
            queue.poll() // drop oldest, bound the lag
        }
        queue.offer(data.copyOf())
        return true
    }

    /// Drops queued-but-unplayed chunks (speaker toggled
    /// off): the track keeps running, so turning the
    /// speaker back on resumes with fresh audio instead of
    /// a stale backlog.
    fun clearQueue() {
        queue.clear()
    }

    /// Flushes and releases the track. Idempotent.
    @Synchronized
    fun stop(): Boolean {
        running = false
        queue.clear()
        try {
            track?.pause()
        } catch (_: Exception) {
        }
        try {
            track?.flush()
        } catch (_: Exception) {
        }
        try {
            track?.stop()
        } catch (_: Exception) {
        }
        try {
            track?.release()
        } catch (_: Exception) {
        }
        track = null
        try {
            writerThread?.interrupt()
        } catch (_: Exception) {
        }
        writerThread = null
        return true
    }

    private fun ensureStarted(): Boolean {
        if (running && track != null) return true
        return try {
            val minBuffer = AudioTrack.getMinBufferSize(
                SAMPLE_RATE,
                AudioFormat.CHANNEL_OUT_MONO,
                AudioFormat.ENCODING_PCM_16BIT,
            )
            val bufferSize = maxOf(minBuffer, 1280 * 3 + 640) // ~140 ms floor
            val newTrack = AudioTrack.Builder()
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_MEDIA)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build(),
                )
                .setAudioFormat(
                    AudioFormat.Builder()
                        .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                        .setSampleRate(SAMPLE_RATE)
                        .setChannelMask(AudioFormat.CHANNEL_OUT_MONO)
                        .build(),
                )
                .setBufferSizeInBytes(bufferSize)
                .setTransferMode(AudioTrack.MODE_STREAM)
                .build()
            if (newTrack.state != AudioTrack.STATE_INITIALIZED) {
                try {
                    newTrack.release()
                } catch (_: Exception) {
                }
                Log.e(TAG, "AudioTrack failed to initialise")
                return false
            }
            track = newTrack
            runCatching { newTrack.setVolume(1.0f) }
            runCatching { newTrack.setPreferredDevice(preferredDevice) }
            newTrack.play()
            running = true
            writerThread = Thread({ writerLoop(newTrack) }, "RelayAudioWriter").apply {
                isDaemon = true
                start()
            }
            Log.i(TAG, "playback started")
            true
        } catch (e: Exception) {
            Log.e(TAG, "ensureStarted failed: ${e.message}")
            running = false
            track = null
            false
        }
    }

    private fun writerLoop(activeTrack: AudioTrack) {
        while (running) {
            val chunk = try {
                queue.poll(100, TimeUnit.MILLISECONDS)
            } catch (_: InterruptedException) {
                break
            } ?: continue
            try {
                var offset = 0
                while (offset < chunk.size && running) {
                    val written = activeTrack.write(chunk, offset, chunk.size - offset)
                    if (written < 0) break
                    offset += written
                }
            } catch (_: Exception) {
                break
            }
        }
        Log.i(TAG, "writer loop ended")
    }
}

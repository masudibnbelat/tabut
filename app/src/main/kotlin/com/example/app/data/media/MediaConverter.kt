package com.example.app.data.media

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.effect.Presentation
import androidx.media3.transformer.AudioEncoderSettings
import androidx.media3.transformer.Composition
import androidx.media3.transformer.DefaultEncoderFactory
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.Transformer
import androidx.media3.transformer.VideoEncoderSettings
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/**
 * Every photo that leaves this phone is converted to WebP and
 * every video to a lightweight MP4 (H.264, max 720p) before it
 * is encrypted and uploaded — chat photos, drawings, stories,
 * profile photos and group photos all pass through here.
 * Conversion always happens BEFORE encryption, so the wire only
 * ever carries ciphertext of the converted file.
 */
object MediaConverter {

    /** True for animated GIFs, which keep their original bytes
     * (a static WebP would kill the animation). */
    fun isGif(bytes: ByteArray): Boolean =
        bytes.size > 6 && bytes[0] == 'G'.code.toByte() && bytes[1] == 'I'.code.toByte() && bytes[2] == 'F'.code.toByte()

    fun isWebP(bytes: ByteArray): Boolean =
        bytes.size > 12 &&
            bytes[0] == 'R'.code.toByte() && bytes[1] == 'I'.code.toByte() &&
            bytes[8] == 'W'.code.toByte() && bytes[9] == 'E'.code.toByte()

    /**
     * True for animated WebP: an extended (VP8X) file whose
     * animation flag is set, or one carrying an ANIM chunk.
     * Animated WebP keeps its original bytes, like GIF.
     */
    fun isAnimatedWebP(bytes: ByteArray): Boolean {
        if (!isWebP(bytes)) return false
        // VP8X chunk starts at byte 12; its flags byte (offset
        // 20) carries the animation bit (0x02).
        if (bytes.size > 21 &&
            bytes[12] == 'V'.code.toByte() && bytes[13] == 'P'.code.toByte() &&
            bytes[14] == '8'.code.toByte() && bytes[15] == 'X'.code.toByte() &&
            (bytes[20].toInt() and 0x02) != 0
        ) return true
        val limit = minOf(bytes.size - 4, 4096)
        var i = 12
        while (i < limit) {
            if (bytes[i] == 'A'.code.toByte() && bytes[i + 1] == 'N'.code.toByte() &&
                bytes[i + 2] == 'I'.code.toByte() && bytes[i + 3] == 'M'.code.toByte()
            ) return true
            i++
        }
        return false
    }

    /** True for media whose animation must survive sending. */
    fun isAnimatedImage(bytes: ByteArray): Boolean = isGif(bytes) || isAnimatedWebP(bytes)

    fun isMp4(bytes: ByteArray): Boolean =
        bytes.size > 8 && bytes[4] == 'f'.code.toByte() && bytes[5] == 't'.code.toByte() &&
            bytes[6] == 'y'.code.toByte() && bytes[7] == 'p'.code.toByte()

    /**
     * Decodes, fixes EXIF rotation, caps the long side at
     * [maxDim] and re-encodes as WebP. Falls back to the
     * original bytes when the image cannot be decoded (the
     * caller still encrypts whatever it uploads).
     */
    suspend fun imageToWebP(bytes: ByteArray, maxDim: Int = 1280, quality: Int = 80): ByteArray =
        withContext(Dispatchers.Default) {
            if (isAnimatedImage(bytes)) return@withContext bytes
            val bitmap = decodeOriented(bytes, maxDim) ?: return@withContext bytes
            bitmapToWebP(bitmap, quality)
        }

    suspend fun bitmapToWebP(bitmap: Bitmap, quality: Int = 85): ByteArray =
        withContext(Dispatchers.Default) {
            val out = ByteArrayOutputStream()
            val format = if (Build.VERSION.SDK_INT >= 30) Bitmap.CompressFormat.WEBP_LOSSY else Bitmap.CompressFormat.WEBP
            @Suppress("DEPRECATION")
            bitmap.compress(format, quality, out)
            out.toByteArray()
        }

    private fun decodeOriented(bytes: ByteArray, maxDim: Int): Bitmap? {
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        BitmapFactory.decodeByteArray(bytes, 0, bytes.size, bounds)
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (maxOf(bounds.outWidth, bounds.outHeight) / (sample * 2) >= maxDim) sample *= 2
        val options = BitmapFactory.Options().apply { inSampleSize = sample }
        var bitmap = BitmapFactory.decodeByteArray(bytes, 0, bytes.size, options) ?: return null
        // EXIF rotation: camera JPEGs often store the rotation
        // only in metadata; bake it into the pixels so the WebP
        // shows upright everywhere.
        runCatching {
            val exif = ExifInterface(ByteArrayInputStream(bytes))
            val orientation = exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)
            val matrix = Matrix()
            when (orientation) {
                ExifInterface.ORIENTATION_ROTATE_90 -> matrix.postRotate(90f)
                ExifInterface.ORIENTATION_ROTATE_180 -> matrix.postRotate(180f)
                ExifInterface.ORIENTATION_ROTATE_270 -> matrix.postRotate(270f)
                ExifInterface.ORIENTATION_FLIP_HORIZONTAL -> matrix.postScale(-1f, 1f)
                ExifInterface.ORIENTATION_FLIP_VERTICAL -> matrix.postScale(1f, -1f)
                else -> Unit
            }
            if (!matrix.isIdentity) {
                bitmap = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
            }
        }
        val longest = maxOf(bitmap.width, bitmap.height)
        if (longest > maxDim) {
            val scale = maxDim.toFloat() / longest
            bitmap = Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * scale).toInt().coerceAtLeast(1),
                (bitmap.height * scale).toInt().coerceAtLeast(1),
                true,
            )
        }
        return bitmap
    }

    /** Video bitrate cap by output height (v4.2.4): the
     * encoder default was often far heavier than a chat
     * video needs. 720p at 1.5 Mbps still looks clean on a
     * phone and is roughly 11 MB per minute with audio. */
    private fun videoBitrateFor(height: Int): Int = when {
        height >= 720 -> 1_500_000
        height >= 540 -> 1_000_000
        height >= 360 -> 700_000
        else -> 450_000
    }

    private const val AUDIO_BITRATE = 96_000

    /**
     * Re-encodes a video to MP4 (H.264 + AAC), capping height
     * at 720 and the bitrate by height so uploads stay light.
     * A video that is already a small MP4 (720p or less and
     * already at/under the bitrate cap) is returned as-is —
     * re-encoding it would only lose quality and time. When
     * conversion somehow comes out bigger than an MP4
     * original, the smaller original wins. Returns null when
     * conversion fails — the caller then decides whether the
     * original may go (already-MP4) or the send must stop.
     */
    suspend fun videoToMp4(context: Context, bytes: ByteArray): ByteArray? {
        val dir = File(context.cacheDir, "convert").apply { mkdirs() }
        val input = File(dir, "in_${System.nanoTime()}.bin")
        val output = File(dir, "out_${System.nanoTime()}.mp4")
        return try {
            withContext(Dispatchers.IO) { input.writeBytes(bytes) }
            val probe = withContext(Dispatchers.IO) { probeVideo(context, Uri.fromFile(input)) }
            val targetHeight = if (probe.height > 720) 720 else probe.height
            val cap = videoBitrateFor(maxOf(targetHeight, 1)) + AUDIO_BITRATE
            val alreadyLight = isMp4(bytes) && probe.height in 1..720 &&
                probe.durationMs > 0 &&
                bytes.size.toLong() * 8_000L / probe.durationMs <= cap
            if (alreadyLight) return bytes
            transcode(context, Uri.fromFile(input), output, probe.height, targetHeight)
            val converted = withContext(Dispatchers.IO) {
                if (output.exists() && output.length() > 0) output.readBytes() else null
            }
            if (converted != null && converted.size >= bytes.size && isMp4(bytes)) bytes else converted
        } catch (e: Exception) {
            null
        } finally {
            runCatching { input.delete() }
            runCatching { output.delete() }
        }
    }

    private data class VideoProbe(val height: Int, val durationMs: Long)

    private fun probeVideo(context: Context, uri: Uri): VideoProbe = runCatching {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            val h = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            val height = if (rotation == 90 || rotation == 270) {
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: h
            } else h
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            VideoProbe(height, duration)
        } finally {
            retriever.release()
        }
    }.getOrDefault(VideoProbe(0, 0L))

    private suspend fun transcode(context: Context, inputUri: Uri, output: File, height: Int, targetHeight: Int) {
        // Transformer must start on a Looper thread.
        withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { continuation ->
            val builder = EditedMediaItem.Builder(MediaItem.fromUri(inputUri))
            if (targetHeight in 1..720 && height > 720) {
                builder.setEffects(Effects(emptyList(), listOf(Presentation.createForHeight(targetHeight))))
            }
            val composition = Composition.Builder(EditedMediaItemSequence(listOf(builder.build()))).build()
            val encoderFactory = DefaultEncoderFactory.Builder(context)
                .setRequestedVideoEncoderSettings(
                    VideoEncoderSettings.Builder()
                        .setBitrate(videoBitrateFor(maxOf(targetHeight, 1)))
                        .build(),
                )
                .setRequestedAudioEncoderSettings(
                    AudioEncoderSettings.Builder().setBitrate(AUDIO_BITRATE).build(),
                )
                .build()
            val transformer = Transformer.Builder(context)
                .setVideoMimeType(MimeTypes.VIDEO_H264)
                .setAudioMimeType(MimeTypes.AUDIO_AAC)
                .setEncoderFactory(encoderFactory)
                .addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (continuation.isActive) continuation.resume(Unit)
                    }

                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        if (continuation.isActive) continuation.resumeWithException(exportException)
                    }
                })
                .build()
            continuation.invokeOnCancellation { runCatching { transformer.cancel() } }
            transformer.start(composition, output.absolutePath)
        }
        }
    }
}

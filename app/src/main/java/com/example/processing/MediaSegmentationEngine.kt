package com.example.processing

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.ByteBuffer
import kotlin.math.abs

data class MediaMetadataInfo(
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val mimeType: String,
    val hasAudio: Boolean,
    val hasVideo: Boolean
)

data class TimeWindowSegment(
    val index: Int,
    val startMs: Long,
    val endMs: Long
)

data class TimestampedFrame(
    val timestampMs: Long,
    val bitmap: Bitmap
)

class MediaSegmentationEngine(private val context: Context) {

    fun inspectMedia(file: File): MediaMetadataInfo {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val duration = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE).orEmpty()
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) != null
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) != null
            MediaMetadataInfo(duration, width, height, mime, hasAudio, hasVideo)
        } catch (_: Exception) {
            MediaMetadataInfo(0L, 0, 0, "", hasAudio = false, hasVideo = false)
        } finally {
            runCatching { retriever.release() }
        }
    }

    fun buildSegments(
        durationMs: Long,
        chunkDurationSec: Int,
        overlapSec: Int = 5
    ): List<TimeWindowSegment> {
        if (durationMs <= 0L) return listOf(TimeWindowSegment(0, 0L, 0L))
        val windowMs = (chunkDurationSec.coerceIn(60, 600)) * 1000L
        val overlapMs = if (durationMs > windowMs) {
            (overlapSec.coerceIn(0, 15)) * 1000L
        } else 0L
        val segments = mutableListOf<TimeWindowSegment>()
        var cursor = 0L
        var idx = 0
        while (cursor < durationMs) {
            val end = minOf(cursor + windowMs, durationMs)
            segments.add(TimeWindowSegment(idx, cursor, end))
            if (end >= durationMs) break
            cursor = (end - overlapMs).coerceAtLeast(cursor + 1000L)
            idx++
        }
        return segments
    }

    /**
     * Extracts audio track segment [startMs, endMs) to an M4A/MP4 file without loading the full video in RAM.
     * Returns null if container/codec cannot be muxed to MP4 (caller handles fallback or reports exact segment failure).
     */
    fun extractAudioSliceToM4a(
        sourceFile: File,
        startMs: Long,
        endMs: Long,
        outputTag: String
    ): File? {
        val outFile = File(context.cacheDir, "seg_${outputTag}_${startMs}_${endMs}.m4a")
        var extractor: MediaExtractor? = null
        var muxer: MediaMuxer? = null
        return try {
            extractor = MediaExtractor().apply { setDataSource(sourceFile.absolutePath) }
            var audioTrackIndex = -1
            var audioFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    audioFormat = fmt
                    break
                }
            }
            if (audioTrackIndex == -1 || audioFormat == null) {
                return null
            }

            val mime = audioFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            // MediaMuxer OutputFormat.MUXER_OUTPUT_MPEG_4 supports AAC/MP4A audio tracks reliably
            if (!mime.contains("mp4a") && !mime.contains("aac")) {
                return null
            }

            extractor.selectTrack(audioTrackIndex)
            extractor.seekTo(startMs * 1000L, MediaExtractor.SEEK_TO_CLOSEST_SYNC)

            muxer = MediaMuxer(outFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val muxTrackIdx = muxer.addTrack(audioFormat)
            muxer.start()

            val buffer = ByteBuffer.allocate(256 * 1024)
            val info = MediaCodec.BufferInfo()
            val endUs = endMs * 1000L
            var basePtsUs = -1L

            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                val sampleTimeUs = extractor.sampleTime
                if (sampleTimeUs > endUs) break
                if (basePtsUs < 0L) basePtsUs = sampleTimeUs

                info.offset = 0
                info.size = sampleSize
                info.presentationTimeUs = (sampleTimeUs - basePtsUs).coerceAtLeast(0L)
                info.flags = if ((extractor.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC) != 0) {
                    MediaCodec.BUFFER_FLAG_KEY_FRAME
                } else 0
                muxer.writeSampleData(muxTrackIdx, buffer, info)
                extractor.advance()
            }

            muxer.stop()
            if (outFile.exists() && outFile.length() > 0L) outFile else null
        } catch (_: Exception) {
            outFile.delete()
            null
        } finally {
            runCatching { muxer?.release() }
            runCatching { extractor?.release() }
        }
    }

    /**
     * Samples keyframes inside [startMs, endMs) at intervalSec, applying lightweight scene-change filtering
     * so we prioritize visually distinct slides, diagrams, or scenes without blowing payload budgets.
     */
    suspend fun sampleDistinctFrames(
        videoFile: File,
        startMs: Long,
        endMs: Long,
        intervalSec: Int,
        maxFrames: Int = 5
    ): List<TimestampedFrame> {
        val retriever = MediaMetadataRetriever()
        val collected = mutableListOf<TimestampedFrame>()
        try {
            retriever.setDataSource(videoFile.absolutePath)
            val stepMs = (intervalSec.coerceIn(5, 300)) * 1000L
            var prevSignature: IntArray? = null
            var t = startMs
            while (t <= endMs && collected.size < maxFrames) {
                currentCoroutineContext().ensureActive()
                val rawBmp = if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.O_MR1) {
                    retriever.getScaledFrameAtTime(
                        t * 1000L,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        720,
                        405
                    )
                } else {
                    retriever.getFrameAtTime(t * 1000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                }

                if (rawBmp != null) {
                    val sig = computeLumaSignature(rawBmp)
                    val changed = prevSignature == null || signatureDistance(prevSignature, sig) > 12.0
                    if (changed || t == startMs) {
                        collected.add(TimestampedFrame(t, rawBmp))
                        prevSignature = sig
                    } else {
                        rawBmp.recycle()
                    }
                }
                t += stepMs
            }
        } catch (_: Exception) {
            // Best-effort frame extraction; caller inspects collected.isEmpty()
        } finally {
            runCatching { retriever.release() }
        }
        return collected
    }

    fun decodeSampledImage(file: File, maxDimension: Int = 1280): Bitmap? {
        return runCatching {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, bounds)
            var inSample = 1
            val maxEdge = maxOf(bounds.outWidth, bounds.outHeight)
            while (maxEdge / inSample > maxDimension) {
                inSample *= 2
            }
            val opts = BitmapFactory.Options().apply { inSampleSize = inSample }
            BitmapFactory.decodeFile(file.absolutePath, opts)
        }.getOrNull()
    }

    private fun computeLumaSignature(bitmap: Bitmap): IntArray {
        val small = Bitmap.createScaledBitmap(bitmap, 8, 8, false)
        val out = IntArray(64)
        for (y in 0 until 8) {
            for (x in 0 until 8) {
                val px = small.getPixel(x, y)
                val r = (px shr 16) and 0xFF
                val g = (px shr 8) and 0xFF
                val b = px and 0xFF
                out[y * 8 + x] = (r * 3 + g * 6 + b) / 10
            }
        }
        if (small != bitmap) small.recycle()
        return out
    }

    private fun signatureDistance(a: IntArray, b: IntArray): Double {
        var total = 0
        for (i in a.indices) {
            total += abs(a[i] - b[i])
        }
        return total / a.size.toDouble()
    }
}

fun formatTimeMs(ms: Long): String {
    val totalSec = (ms / 1000L).coerceAtLeast(0L)
    val h = totalSec / 3600L
    val m = (totalSec % 3600L) / 60L
    val s = totalSec % 60L
    return if (h > 0) "%02d:%02d:%02d".format(h, m, s) else "%02d:%02d".format(m, s)
}

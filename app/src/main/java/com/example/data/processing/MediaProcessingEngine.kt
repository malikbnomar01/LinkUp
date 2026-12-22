package com.example.data.processing

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Canvas
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMetadataRetriever
import android.media.MediaMuxer
import android.os.Build
import androidx.exifinterface.media.ExifInterface
import com.example.data.model.StorageDevice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.RandomAccessFile
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.roundToInt

enum class ImageOutputFormat(val ext: String, val label: String) {
    JPEG("jpg", "JPEG"),
    PNG("png", "PNG"),
    WEBP("webp", "WEBP")
}

data class ImageMetadataInfo(
    val file: File,
    val width: Int,
    val height: Int,
    val mimeType: String,
    val fileSizeBytes: Long,
    val formattedSize: String,
    val orientationDegrees: Int,
    val cameraModel: String,
    val dateTaken: String
)

data class ImageProcessConfig(
    val scalePercent: Int = 100,
    val targetWidth: Int? = null,
    val targetHeight: Int? = null,
    val keepAspectRatio: Boolean = true,
    val rotationDegrees: Float = 0f,
    val brightness: Float = 1.0f,
    val contrast: Float = 1.0f,
    val filterName: String = "None",
    val format: ImageOutputFormat = ImageOutputFormat.JPEG,
    val quality: Int = 90
)

data class ImageProcessResult(
    val outputFile: File,
    val width: Int,
    val height: Int,
    val originalBytes: Long,
    val outputBytes: Long,
    val format: ImageOutputFormat
)

data class VideoMetadataInfo(
    val file: File,
    val durationMs: Long,
    val width: Int,
    val height: Int,
    val bitrateBps: Long,
    val mimeType: String,
    val hasVideo: Boolean,
    val hasAudio: Boolean,
    val fileSizeBytes: Long
)

data class AudioMetadataInfo(
    val file: File,
    val title: String,
    val artist: String,
    val album: String,
    val durationMs: Long,
    val bitrateBps: Long,
    val mimeType: String,
    val fileSizeBytes: Long
)

class MediaProcessingEngine {

    suspend fun inspectImage(file: File): ToolResult<ImageMetadataInfo> = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile || file.length() == 0L) {
            return@withContext ToolResult.Error("Image file not found or empty: ${file.name}")
        }
        try {
            val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(file.absolutePath, opts)
            if (opts.outWidth <= 0 || opts.outHeight <= 0) {
                return@withContext ToolResult.Error("Unable to decode image dimensions for '${file.name}'.")
            }
            var orientationDeg = 0
            var camera = "Unknown"
            var dateTaken = "Unknown"
            try {
                val exif = ExifInterface(file.absolutePath)
                orientationDeg = when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                    ExifInterface.ORIENTATION_ROTATE_90 -> 90
                    ExifInterface.ORIENTATION_ROTATE_180 -> 180
                    ExifInterface.ORIENTATION_ROTATE_270 -> 270
                    else -> 0
                }
                val make = exif.getAttribute(ExifInterface.TAG_MAKE).orEmpty()
                val model = exif.getAttribute(ExifInterface.TAG_MODEL).orEmpty()
                camera = listOf(make, model).filter { it.isNotBlank() }.joinToString(" ").ifBlank { "Standard Digital Image" }
                dateTaken = exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                    ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                    ?: "Unknown"
            } catch (_: Exception) {
            }

            ToolResult.Success(
                data = ImageMetadataInfo(
                    file = file,
                    width = opts.outWidth,
                    height = opts.outHeight,
                    mimeType = opts.outMimeType ?: "image/${file.extension.lowercase()}",
                    fileSizeBytes = file.length(),
                    formattedSize = StorageDevice.formatBytes(file.length()),
                    orientationDegrees = orientationDeg,
                    cameraModel = camera,
                    dateTaken = dateTaken
                ),
                message = "${opts.outWidth}×${opts.outHeight} • ${opts.outMimeType ?: file.extension.uppercase()}"
            )
        } catch (e: Exception) {
            ToolResult.Error("Image inspection failed: ${e.message ?: "Unknown error"}", e)
        }
    }

    suspend fun processImage(
        sourceFile: File,
        outputFile: File,
        config: ImageProcessConfig
    ): ToolResult<ImageProcessResult> = withContext(Dispatchers.IO) {
        if (!sourceFile.exists() || !sourceFile.isFile || sourceFile.length() == 0L) {
            return@withContext ToolResult.Error("Source image does not exist or is empty.")
        }
        val origBytes = sourceFile.length()
        try {
            val boundsOpts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            BitmapFactory.decodeFile(sourceFile.absolutePath, boundsOpts)
            if (boundsOpts.outWidth <= 0 || boundsOpts.outHeight <= 0) {
                return@withContext ToolResult.Error("Unsupported or corrupted image format: ${sourceFile.name}")
            }

            val decodeOpts = BitmapFactory.Options().apply {
                inSampleSize = calculateInSampleSize(boundsOpts.outWidth, boundsOpts.outHeight, 3200, 3200)
                inPreferredConfig = Bitmap.Config.ARGB_8888
            }
            val decoded = BitmapFactory.decodeFile(sourceFile.absolutePath, decodeOpts)
                ?: return@withContext ToolResult.Error("Could not decode image pixels.")

            var orientedBitmap = decoded
            try {
                // Respect EXIF rotation + user rotation
                val exifRot = try {
                    val exif = ExifInterface(sourceFile.absolutePath)
                    when (exif.getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                        ExifInterface.ORIENTATION_ROTATE_90 -> 90f
                        ExifInterface.ORIENTATION_ROTATE_180 -> 180f
                        ExifInterface.ORIENTATION_ROTATE_270 -> 270f
                        else -> 0f
                    }
                } catch (_: Exception) {
                    0f
                }

                val totalRot = (exifRot + config.rotationDegrees) % 360f
                if (totalRot != 0f) {
                    val m = Matrix().apply { postRotate(totalRot) }
                    val rotated = Bitmap.createBitmap(decoded, 0, 0, decoded.width, decoded.height, m, true)
                    if (rotated !== decoded) {
                        decoded.recycle()
                        orientedBitmap = rotated
                    }
                }

                // Compute target size
                val (targetW, targetH) = computeTargetDimensions(
                    orientedBitmap.width,
                    orientedBitmap.height,
                    config
                )
                val sizedBitmap = if (targetW != orientedBitmap.width || targetH != orientedBitmap.height) {
                    val scaled = Bitmap.createScaledBitmap(orientedBitmap, targetW, targetH, true)
                    if (scaled !== orientedBitmap) orientedBitmap.recycle()
                    scaled
                } else {
                    orientedBitmap
                }
                orientedBitmap = sizedBitmap

                // Apply brightness/contrast/filter ColorMatrix if needed
                val needsColorMatrix = config.brightness != 1.0f ||
                    config.contrast != 1.0f ||
                    !config.filterName.equals("None", ignoreCase = true)

                val finalBitmap = if (needsColorMatrix) {
                    val outBmp = Bitmap.createBitmap(orientedBitmap.width, orientedBitmap.height, Bitmap.Config.ARGB_8888)
                    val canvas = Canvas(outBmp)
                    val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                        colorFilter = ColorMatrixColorFilter(buildColorMatrix(config))
                    }
                    canvas.drawBitmap(orientedBitmap, 0f, 0f, paint)
                    orientedBitmap.recycle()
                    outBmp
                } else {
                    orientedBitmap
                }

                outputFile.parentFile?.mkdirs()
                val compressFmt = toBitmapCompressFormat(config.format)
                val q = config.quality.coerceIn(10, 100)
                FileOutputStream(outputFile).use { fos ->
                    if (!finalBitmap.compress(compressFmt, q, fos)) {
                        return@withContext ToolResult.Error("Android encoder failed to write ${config.format.label}.")
                    }
                }

                val outW = finalBitmap.width
                val outH = finalBitmap.height
                finalBitmap.recycle()

                if (!outputFile.exists() || outputFile.length() == 0L) {
                    return@withContext ToolResult.Error("Encoded image output is empty.")
                }

                ToolResult.Success(
                    data = ImageProcessResult(
                        outputFile = outputFile,
                        width = outW,
                        height = outH,
                        originalBytes = origBytes,
                        outputBytes = outputFile.length(),
                        format = config.format
                    ),
                    message = "Saved ${outputFile.name} (${outW}×${outH}, ${StorageDevice.formatBytes(outputFile.length())})",
                    outputFile = outputFile
                )
            } catch (t: Throwable) {
                if (!orientedBitmap.isRecycled) orientedBitmap.recycle()
                throw t
            }
        } catch (e: Exception) {
            if (outputFile.exists()) outputFile.delete()
            ToolResult.Error("Image processing failed: ${e.message ?: "Unknown error"}", e)
        }
    }

    suspend fun inspectVideo(file: File): ToolResult<VideoMetadataInfo> = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile) {
            return@withContext ToolResult.Error("Video file not found: ${file.name}")
        }
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            val height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
            val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE) ?: "video/${file.extension.lowercase()}"
            val hasVideo = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_VIDEO) == "yes" || width > 0
            val hasAudio = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO) == "yes"

            ToolResult.Success(
                data = VideoMetadataInfo(
                    file = file,
                    durationMs = durationMs,
                    width = width,
                    height = height,
                    bitrateBps = bitrate,
                    mimeType = mime,
                    hasVideo = hasVideo,
                    hasAudio = hasAudio,
                    fileSizeBytes = file.length()
                ),
                message = "Video metadata loaded"
            )
        } catch (e: Exception) {
            ToolResult.Error("Cannot read video metadata: ${e.message ?: "Unsupported media container"}", e)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {}
        }
    }

    suspend fun extractVideoThumbnail(
        videoFile: File,
        timestampMs: Long,
        outputFile: File
    ): ToolResult<File> = withContext(Dispatchers.IO) {
        if (!videoFile.exists() || !videoFile.isFile) {
            return@withContext ToolResult.Error("Video file not found.")
        }
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(videoFile.absolutePath)
            val frame = retriever.getFrameAtTime(
                timestampMs.coerceAtLeast(0L) * 1000L,
                MediaMetadataRetriever.OPTION_CLOSEST_SYNC
            ) ?: return@withContext ToolResult.Error("Could not extract video frame from ${videoFile.name}.")

            outputFile.parentFile?.mkdirs()
            val fmt = if (outputFile.extension.equals("png", true)) Bitmap.CompressFormat.PNG else Bitmap.CompressFormat.JPEG
            FileOutputStream(outputFile).use { fos ->
                frame.compress(fmt, 92, fos)
            }
            frame.recycle()

            if (!outputFile.exists() || outputFile.length() == 0L) {
                return@withContext ToolResult.Error("Thumbnail file creation failed.")
            }
            ToolResult.Success(
                data = outputFile,
                message = "Extracted frame thumbnail: ${outputFile.name}",
                outputFile = outputFile
            )
        } catch (e: Exception) {
            if (outputFile.exists()) outputFile.delete()
            ToolResult.Error("Thumbnail extraction failed: ${e.message ?: "Unsupported codec"}", e)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {}
        }
    }

    suspend fun extractAudioFromVideo(
        videoFile: File,
        outputM4aFile: File
    ): ToolResult<File> = withContext(Dispatchers.IO) {
        if (!videoFile.exists() || !videoFile.isFile) {
            return@withContext ToolResult.Error("Video file not found.")
        }
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(videoFile.absolutePath)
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
            if (audioTrackIndex < 0 || audioFormat == null) {
                return@withContext ToolResult.Error("No audio track found inside ${videoFile.name}.")
            }

            extractor.selectTrack(audioTrackIndex)
            outputM4aFile.parentFile?.mkdirs()
            muxer = MediaMuxer(outputM4aFile.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)
            val dstTrack = muxer.addTrack(audioFormat)
            muxer.start()

            val buffer = ByteBuffer.allocate(512 * 1024)
            val bufferInfo = MediaCodec.BufferInfo()
            var sampleCount = 0
            while (true) {
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                bufferInfo.offset = 0
                bufferInfo.size = sampleSize
                bufferInfo.presentationTimeUs = extractor.sampleTime
                bufferInfo.flags = extractor.sampleFlags
                muxer.writeSampleData(dstTrack, buffer, bufferInfo)
                sampleCount++
                extractor.advance()
            }
            muxer.stop()
            muxer.release()
            muxer = null

            if (sampleCount == 0 || !outputM4aFile.exists() || outputM4aFile.length() == 0L) {
                if (outputM4aFile.exists()) outputM4aFile.delete()
                return@withContext ToolResult.Error("No audio samples could be extracted from container.")
            }

            ToolResult.Success(
                data = outputM4aFile,
                message = "Extracted audio track ($sampleCount packets) to ${outputM4aFile.name}",
                outputFile = outputM4aFile
            )
        } catch (e: Exception) {
            if (outputM4aFile.exists()) outputM4aFile.delete()
            ToolResult.Error("Audio extraction requires MP4/AAC compatible video: ${e.message ?: "Unsupported track"}", e)
        } finally {
            try {
                muxer?.release()
            } catch (_: Exception) {}
            try {
                extractor.release()
            } catch (_: Exception) {}
        }
    }

    suspend fun convertAudioToWav(
        audioFile: File,
        outputWavFile: File
    ): ToolResult<File> = withContext(Dispatchers.IO) {
        if (!audioFile.exists() || !audioFile.isFile || audioFile.length() == 0L) {
            return@withContext ToolResult.Error("Audio file not found or empty.")
        }
        val extractor = MediaExtractor()
        var codec: MediaCodec? = null
        var fos: FileOutputStream? = null
        try {
            extractor.setDataSource(audioFile.absolutePath)
            var audioTrackIndex = -1
            var inputFormat: MediaFormat? = null
            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("audio/")) {
                    audioTrackIndex = i
                    inputFormat = fmt
                    break
                }
            }
            if (audioTrackIndex < 0 || inputFormat == null) {
                return@withContext ToolResult.Error("No decodable audio track found in ${audioFile.name}.")
            }

            val mime = inputFormat.getString(MediaFormat.KEY_MIME).orEmpty()
            var sampleRate = if (inputFormat.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                inputFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
            } else 44100
            var channelCount = if (inputFormat.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                inputFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
            } else 2
            var bitsPerSample = 16

            extractor.selectTrack(audioTrackIndex)
            outputWavFile.parentFile?.mkdirs()
            fos = FileOutputStream(outputWavFile)
            // Reserve 44-byte RIFF/WAVE header, updated after decoding finishes
            fos.write(ByteArray(44))

            var pcmBytesWritten = 0L
            if (mime.equals(MediaFormat.MIMETYPE_AUDIO_RAW, ignoreCase = true)) {
                val rawBuf = ByteBuffer.allocate(256 * 1024)
                val rawBytes = ByteArray(256 * 1024)
                while (true) {
                    val read = extractor.readSampleData(rawBuf, 0)
                    if (read < 0) break
                    rawBuf.position(0)
                    rawBuf.get(rawBytes, 0, read)
                    fos.write(rawBytes, 0, read)
                    pcmBytesWritten += read
                    extractor.advance()
                }
            } else {
                codec = MediaCodec.createDecoderByType(mime)
                codec.configure(inputFormat, null, null, 0)
                codec.start()

                val bufferInfo = MediaCodec.BufferInfo()
                var sawInputEos = false
                var sawOutputEos = false
                var chunk = ByteArray(16 * 1024)

                while (!sawOutputEos) {
                    if (!sawInputEos) {
                        val inIdx = codec.dequeueInputBuffer(10_000L)
                        if (inIdx >= 0) {
                            val inBuf = codec.getInputBuffer(inIdx)
                            if (inBuf != null) {
                                inBuf.clear()
                                val sampleSize = extractor.readSampleData(inBuf, 0)
                                if (sampleSize < 0) {
                                    codec.queueInputBuffer(
                                        inIdx,
                                        0,
                                        0,
                                        0L,
                                        MediaCodec.BUFFER_FLAG_END_OF_STREAM
                                    )
                                    sawInputEos = true
                                } else {
                                    codec.queueInputBuffer(
                                        inIdx,
                                        0,
                                        sampleSize,
                                        extractor.sampleTime.coerceAtLeast(0L),
                                        0
                                    )
                                    extractor.advance()
                                }
                            }
                        }
                    }

                    val outIdx = codec.dequeueOutputBuffer(bufferInfo, 10_000L)
                    when {
                        outIdx >= 0 -> {
                            val outBuf = codec.getOutputBuffer(outIdx)
                            if (outBuf != null && bufferInfo.size > 0) {
                                outBuf.position(bufferInfo.offset)
                                outBuf.limit(bufferInfo.offset + bufferInfo.size)
                                if (chunk.size < bufferInfo.size) {
                                    chunk = ByteArray(bufferInfo.size)
                                }
                                outBuf.get(chunk, 0, bufferInfo.size)
                                fos.write(chunk, 0, bufferInfo.size)
                                pcmBytesWritten += bufferInfo.size
                            }
                            codec.releaseOutputBuffer(outIdx, false)
                            if ((bufferInfo.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                                sawOutputEos = true
                            }
                        }
                        outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED -> {
                            val outFmt = codec.outputFormat
                            if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                                sampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
                            }
                            if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                                channelCount = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
                            }
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N &&
                                outFmt.containsKey(MediaFormat.KEY_PCM_ENCODING)
                            ) {
                                val enc = outFmt.getInteger(MediaFormat.KEY_PCM_ENCODING)
                                bitsPerSample = when (enc) {
                                    android.media.AudioFormat.ENCODING_PCM_8BIT -> 8
                                    android.media.AudioFormat.ENCODING_PCM_FLOAT -> 32
                                    else -> 16
                                }
                            }
                        }
                    }
                }
            }

            fos.flush()
            fos.close()
            fos = null

            if (pcmBytesWritten <= 0L) {
                if (outputWavFile.exists()) outputWavFile.delete()
                return@withContext ToolResult.Error("No audio samples could be decoded from ${audioFile.name}.")
            }

            val audioFormatCode = if (bitsPerSample == 32) 3 else 1 // 3 = IEEE float, 1 = PCM
            val byteRate = sampleRate * channelCount * (bitsPerSample / 8)
            val blockAlign = channelCount * (bitsPerSample / 8)
            val header = ByteBuffer.allocate(44).order(ByteOrder.LITTLE_ENDIAN).apply {
                put("RIFF".toByteArray(Charsets.US_ASCII))
                putInt((36L + pcmBytesWritten).coerceAtMost(0xFFFFFFFFL).toInt())
                put("WAVE".toByteArray(Charsets.US_ASCII))
                put("fmt ".toByteArray(Charsets.US_ASCII))
                putInt(16)
                putShort(audioFormatCode.toShort())
                putShort(channelCount.toShort())
                putInt(sampleRate)
                putInt(byteRate)
                putShort(blockAlign.toShort())
                putShort(bitsPerSample.toShort())
                put("data".toByteArray(Charsets.US_ASCII))
                putInt(pcmBytesWritten.coerceAtMost(0xFFFFFFFFL).toInt())
            }.array()

            RandomAccessFile(outputWavFile, "rw").use { raf ->
                raf.seek(0L)
                raf.write(header)
            }

            ToolResult.Success(
                data = outputWavFile,
                message = "Converted ${audioFile.name} to ${outputWavFile.name}",
                outputFile = outputWavFile
            )
        } catch (e: Exception) {
            try { fos?.close() } catch (_: Exception) {}
            fos = null
            if (outputWavFile.exists()) outputWavFile.delete()
            ToolResult.Error("Audio conversion failed: ${e.message ?: "Unsupported codec"}", e)
        } finally {
            try { fos?.close() } catch (_: Exception) {}
            try { codec?.stop() } catch (_: Exception) {}
            try { codec?.release() } catch (_: Exception) {}
            try { extractor.release() } catch (_: Exception) {}
        }
    }

    suspend fun trimVideo(
        videoFile: File,
        startMs: Long,
        endMs: Long,
        outputMp4File: File
    ): ToolResult<File> = withContext(Dispatchers.IO) {
        if (!videoFile.exists() || !videoFile.isFile) {
            return@withContext ToolResult.Error("Video file not found.")
        }
        if (startMs < 0L || endMs <= startMs) {
            return@withContext ToolResult.Error("End time must be greater than start time.")
        }
        val extractor = MediaExtractor()
        var muxer: MediaMuxer? = null
        try {
            extractor.setDataSource(videoFile.absolutePath)
            val trackMap = mutableMapOf<Int, Int>()
            outputMp4File.parentFile?.mkdirs()
            muxer = MediaMuxer(outputMp4File.absolutePath, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4)

            for (i in 0 until extractor.trackCount) {
                val fmt = extractor.getTrackFormat(i)
                val mime = fmt.getString(MediaFormat.KEY_MIME).orEmpty()
                if (mime.startsWith("video/") || mime.startsWith("audio/")) {
                    extractor.selectTrack(i)
                    trackMap[i] = muxer.addTrack(fmt)
                }
            }
            if (trackMap.isEmpty()) {
                return@withContext ToolResult.Error("No playable audio or video tracks found in ${videoFile.name}.")
            }

            val startUs = startMs * 1000L
            val endUs = endMs * 1000L
            extractor.seekTo(startUs, MediaExtractor.SEEK_TO_PREVIOUS_SYNC)
            muxer.start()

            val buffer = ByteBuffer.allocate(1024 * 1024)
            val info = MediaCodec.BufferInfo()
            var writtenFrames = 0

            while (true) {
                val trackIdx = extractor.sampleTrackIndex
                if (trackIdx < 0) break
                val sampleSize = extractor.readSampleData(buffer, 0)
                if (sampleSize < 0) break
                val ptsUs = extractor.sampleTime
                if (ptsUs > endUs) break

                val dstIdx = trackMap[trackIdx]
                if (dstIdx != null && ptsUs >= startUs) {
                    info.offset = 0
                    info.size = sampleSize
                    info.presentationTimeUs = ptsUs - startUs
                    info.flags = extractor.sampleFlags
                    muxer.writeSampleData(dstIdx, buffer, info)
                    writtenFrames++
                }
                extractor.advance()
            }

            muxer.stop()
            muxer.release()
            muxer = null

            if (writtenFrames == 0 || !outputMp4File.exists() || outputMp4File.length() == 0L) {
                if (outputMp4File.exists()) outputMp4File.delete()
                return@withContext ToolResult.Error("No frames fell inside the selected trim range (${startMs}ms - ${endMs}ms).")
            }

            ToolResult.Success(
                data = outputMp4File,
                message = "Trimmed clip saved as ${outputMp4File.name} ($writtenFrames samples)",
                outputFile = outputMp4File
            )
        } catch (e: Exception) {
            if (outputMp4File.exists()) outputMp4File.delete()
            ToolResult.Error("Video trim failed: ${e.message ?: "Unsupported codec for MP4 muxing"}", e)
        } finally {
            try {
                muxer?.release()
            } catch (_: Exception) {}
            try {
                extractor.release()
            } catch (_: Exception) {}
        }
    }

    suspend fun inspectAudio(file: File): ToolResult<AudioMetadataInfo> = withContext(Dispatchers.IO) {
        if (!file.exists() || !file.isFile) {
            return@withContext ToolResult.Error("Audio file not found: ${file.name}")
        }
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(file.absolutePath)
            val title = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() } ?: file.nameWithoutExtension
            val artist = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() } ?: "Unknown Artist"
            val album = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.takeIf { it.isNotBlank() } ?: "Unknown Album"
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            val bitrate = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_BITRATE)?.toLongOrNull() ?: 0L
            val mime = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                ?: "audio/${file.extension.lowercase()}"

            ToolResult.Success(
                data = AudioMetadataInfo(
                    file = file,
                    title = title,
                    artist = artist,
                    album = album,
                    durationMs = durationMs,
                    bitrateBps = bitrate,
                    mimeType = mime,
                    fileSizeBytes = file.length()
                ),
                message = "Loaded audio metadata for $title"
            )
        } catch (e: Exception) {
            ToolResult.Error("Cannot read audio metadata: ${e.message ?: "Unsupported format"}", e)
        } finally {
            try {
                retriever.release()
            } catch (_: Exception) {}
        }
    }

    private fun computeTargetDimensions(origW: Int, origH: Int, cfg: ImageProcessConfig): Pair<Int, Int> {
        val reqW = cfg.targetWidth
        val reqH = cfg.targetHeight
        if (reqW != null && reqW > 0) {
            val h = if (cfg.keepAspectRatio || reqH == null || reqH <= 0) {
                (origH * (reqW.toFloat() / origW)).roundToInt().coerceAtLeast(1)
            } else reqH
            return reqW to h
        }
        if (reqH != null && reqH > 0) {
            val w = (origW * (reqH.toFloat() / origH)).roundToInt().coerceAtLeast(1)
            return w to reqH
        }
        val pct = cfg.scalePercent.coerceIn(10, 200)
        if (pct == 100) return origW to origH
        val w = (origW * pct / 100f).roundToInt().coerceAtLeast(1)
        val h = (origH * pct / 100f).roundToInt().coerceAtLeast(1)
        return w to h
    }

    private fun buildColorMatrix(cfg: ImageProcessConfig): ColorMatrix {
        val cm = ColorMatrix()
        when (cfg.filterName.lowercase()) {
            "mono", "grayscale", "b&w" -> {
                cm.setSaturation(0f)
            }
            "vivid" -> {
                cm.setSaturation(1.45f)
            }
            "warm" -> {
                cm.setScale(1.12f, 1.03f, 0.88f, 1f)
            }
            "cyber", "cool" -> {
                cm.setScale(0.90f, 1.04f, 1.18f, 1f)
            }
        }
        val c = cfg.contrast.coerceIn(0.3f, 2.0f)
        val bShift = (cfg.brightness - 1.0f) * 128f + 128f * (1f - c)
        val bcMatrix = ColorMatrix(
            floatArrayOf(
                c, 0f, 0f, 0f, bShift,
                0f, c, 0f, 0f, bShift,
                0f, 0f, c, 0f, bShift,
                0f, 0f, 0f, 1f, 0f
            )
        )
        cm.postConcat(bcMatrix)
        return cm
    }

    private fun toBitmapCompressFormat(format: ImageOutputFormat): Bitmap.CompressFormat {
        return when (format) {
            ImageOutputFormat.JPEG -> Bitmap.CompressFormat.JPEG
            ImageOutputFormat.PNG -> Bitmap.CompressFormat.PNG
            ImageOutputFormat.WEBP -> if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                Bitmap.CompressFormat.WEBP_LOSSY
            } else {
                @Suppress("DEPRECATION")
                Bitmap.CompressFormat.WEBP
            }
        }
    }

    private fun calculateInSampleSize(width: Int, height: Int, reqW: Int, reqH: Int): Int {
        var inSampleSize = 1
        if (height > reqH || width > reqW) {
            val halfH = height / 2
            val halfW = width / 2
            while (halfH / inSampleSize >= reqH && halfW / inSampleSize >= reqW) {
                inSampleSize *= 2
            }
        }
        return inSampleSize
    }
}

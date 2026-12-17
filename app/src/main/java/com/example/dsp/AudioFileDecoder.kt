package com.example.dsp

import android.content.Context
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.net.Uri
import android.provider.OpenableColumns
import java.nio.ByteOrder
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.atomic.AtomicLong
import kotlin.math.min

/**
 * Lock-free single-producer single-consumer float ring buffer for real-time audio playback.
 */
class StereoFloatRingBuffer(capacityFrames: Int = 65536) {
  private val capacitySamples = capacityFrames * 2
  private val data = FloatArray(capacitySamples)
  private val writePos = AtomicLong(0L)
  private val readPos = AtomicLong(0L)

  fun clear() {
    writePos.set(0L)
    readPos.set(0L)
  }

  fun availableSamplesToWrite(): Int {
    val w = writePos.get()
    val r = readPos.get()
    return (capacitySamples - (w - r).toInt()).coerceAtLeast(0)
  }

  fun availableSamplesToRead(): Int {
    val w = writePos.get()
    val r = readPos.get()
    return (w - r).toInt().coerceAtLeast(0)
  }

  fun writeInterleaved(src: FloatArray, sampleCount: Int): Int {
    val avail = availableSamplesToWrite()
    val toWrite = min(avail, sampleCount)
    if (toWrite <= 0) return 0
    val w = writePos.get()
    var idx = (w % capacitySamples).toInt()
    for (i in 0 until toWrite) {
      data[idx] = src[i]
      idx++
      if (idx == capacitySamples) idx = 0
    }
    writePos.lazySet(w + toWrite)
    return toWrite
  }

  fun readInterleaved(dst: FloatArray, frameCount: Int) {
    val needed = frameCount * 2
    val avail = availableSamplesToRead()
    val toRead = min(avail, needed)
    val r = readPos.get()
    var idx = (r % capacitySamples).toInt()
    for (i in 0 until toRead) {
      dst[i] = data[idx]
      idx++
      if (idx == capacitySamples) idx = 0
    }
    if (toRead < needed) {
      for (i in toRead until needed) {
        dst[i] = 0f
      }
    }
    readPos.lazySet(r + toRead)
  }
}

/**
 * Decodes user-selected audio files (MP3, WAV, FLAC, M4A, OGG) into stereo float PCM
 * aligned to the DSP engine's hardware sample rate.
 */
class AudioFileDecoder(private val context: Context) {

  private val ringBuffer = StereoFloatRingBuffer(capacityFrames = 65536)
  private val running = AtomicBoolean(false)
  private val playing = AtomicBoolean(false)
  private val targetSampleRate = AtomicInteger(48000)
  private var decoderThread: Thread? = null
  @Volatile private var currentUri: Uri? = null

  val isPlaying: Boolean
    get() = playing.get()

  fun setTargetSampleRate(sr: Int) {
    if (sr > 0) targetSampleRate.set(sr)
  }

  fun loadAndPlay(uri: Uri, onDisplayName: (String) -> Unit, onError: (String) -> Unit) {
    stop()
    currentUri = uri
    ringBuffer.clear()
    onDisplayName(resolveFileName(uri))
    playing.set(true)
    startDecoderThread(uri, onError)
  }

  fun setPlaying(play: Boolean) {
    playing.set(play)
  }

  fun readAudioFrames(dst: FloatArray, frameCount: Int) {
    if (!playing.get()) {
      dst.fill(0f, 0, frameCount * 2)
      return
    }
    ringBuffer.readInterleaved(dst, frameCount)
  }

  fun stop() {
    running.set(false)
    playing.set(false)
    decoderThread?.interrupt()
    try {
      decoderThread?.join(300)
    } catch (_: InterruptedException) {
    }
    decoderThread = null
    ringBuffer.clear()
  }

  private fun startDecoderThread(uri: Uri, onError: (String) -> Unit) {
    running.set(true)
    decoderThread = Thread({
      var extractor: MediaExtractor? = null
      var codec: MediaCodec? = null
      try {
        while (running.get()) {
          extractor = MediaExtractor()
          extractor.setDataSource(context, uri, null)

          var audioTrackIdx = -1
          var trackFormat: MediaFormat? = null
          for (i in 0 until extractor.trackCount) {
            val fmt = extractor.getTrackFormat(i)
            val mime = fmt.getString(MediaFormat.KEY_MIME) ?: ""
            if (mime.startsWith("audio/")) {
              audioTrackIdx = i
              trackFormat = fmt
              break
            }
          }

          if (audioTrackIdx < 0 || trackFormat == null) {
            onError("Track audio tidak ditemukan dalam file.")
            break
          }

          extractor.selectTrack(audioTrackIdx)
          val mime = trackFormat.getString(MediaFormat.KEY_MIME) ?: ""
          codec = MediaCodec.createDecoderByType(mime)
          codec.configure(trackFormat, null, null, 0)
          codec.start()

          var srcSampleRate = trackFormat.getInteger(MediaFormat.KEY_SAMPLE_RATE)
          var srcChannels = trackFormat.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
          val info = MediaCodec.BufferInfo()
          var inputDone = false
          var outputDone = false
          var resampledScratch = FloatArray(8192)
          var srcFloatScratch = FloatArray(8192)

          while (running.get() && !outputDone) {
            if (!playing.get()) {
              Thread.sleep(20)
              continue
            }

            if (!inputDone) {
              val inIdx = codec.dequeueInputBuffer(5000)
              if (inIdx >= 0) {
                val inBuf = codec.getInputBuffer(inIdx)
                if (inBuf != null) {
                  val sampleSize = extractor.readSampleData(inBuf, 0)
                  if (sampleSize < 0) {
                    codec.queueInputBuffer(
                      inIdx,
                      0,
                      0,
                      0L,
                      MediaCodec.BUFFER_FLAG_END_OF_STREAM
                    )
                    inputDone = true
                  } else {
                    codec.queueInputBuffer(inIdx, 0, sampleSize, extractor.sampleTime, 0)
                    extractor.advance()
                  }
                }
              }
            }

            val outIdx = codec.dequeueOutputBuffer(info, 5000)
            if (outIdx == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
              val outFmt = codec.outputFormat
              if (outFmt.containsKey(MediaFormat.KEY_SAMPLE_RATE)) {
                srcSampleRate = outFmt.getInteger(MediaFormat.KEY_SAMPLE_RATE)
              }
              if (outFmt.containsKey(MediaFormat.KEY_CHANNEL_COUNT)) {
                srcChannels = outFmt.getInteger(MediaFormat.KEY_CHANNEL_COUNT)
              }
            } else if (outIdx >= 0) {
              val outBuf = codec.getOutputBuffer(outIdx)
              if (outBuf != null && info.size > 0) {
                outBuf.position(info.offset)
                outBuf.limit(info.offset + info.size)
                outBuf.order(ByteOrder.LITTLE_ENDIAN)

                val shortCount = info.size / 2
                val srcFrames = shortCount / srcChannels.coerceAtLeast(1)
                if (srcFloatScratch.size < srcFrames * 2) {
                  srcFloatScratch = FloatArray(srcFrames * 2)
                }

                val shortBuf = outBuf.asShortBuffer()
                if (srcChannels == 1) {
                  for (f in 0 until srcFrames) {
                    val v = shortBuf.get(f) / 32768.0f
                    srcFloatScratch[f * 2] = v
                    srcFloatScratch[f * 2 + 1] = v
                  }
                } else {
                  for (f in 0 until srcFrames) {
                    srcFloatScratch[f * 2] = shortBuf.get(f * srcChannels) / 32768.0f
                    srcFloatScratch[f * 2 + 1] = shortBuf.get(f * srcChannels + 1) / 32768.0f
                  }
                }

                val dstSr = targetSampleRate.get()
                val dstFrames: Int
                if (srcSampleRate == dstSr || srcFrames <= 1) {
                  dstFrames = srcFrames
                  if (resampledScratch.size < dstFrames * 2) {
                    resampledScratch = FloatArray(dstFrames * 2)
                  }
                  System.arraycopy(srcFloatScratch, 0, resampledScratch, 0, dstFrames * 2)
                } else {
                  val ratio = srcSampleRate.toDouble() / dstSr.toDouble()
                  dstFrames = (srcFrames / ratio).toInt().coerceAtLeast(1)
                  if (resampledScratch.size < dstFrames * 2) {
                    resampledScratch = FloatArray(dstFrames * 2)
                  }
                  for (f in 0 until dstFrames) {
                    val pos = f * ratio
                    val i0 = pos.toInt().coerceIn(0, srcFrames - 1)
                    val i1 = (i0 + 1).coerceIn(0, srcFrames - 1)
                    val frac = (pos - i0).toFloat()
                    val l0 = srcFloatScratch[i0 * 2]
                    val l1 = srcFloatScratch[i1 * 2]
                    val r0 = srcFloatScratch[i0 * 2 + 1]
                    val r1 = srcFloatScratch[i1 * 2 + 1]
                    resampledScratch[f * 2] = l0 + (l1 - l0) * frac
                    resampledScratch[f * 2 + 1] = r0 + (r1 - r0) * frac
                  }
                }

                // Wait until ring buffer has space
                var offsetSamples = 0
                val totalSamples = dstFrames * 2
                while (running.get() && offsetSamples < totalSamples) {
                  val avail = ringBuffer.availableSamplesToWrite()
                  if (avail >= 256) {
                    val chunk = min(avail, totalSamples - offsetSamples)
                    if (chunk > 0) {
                      val slice = if (offsetSamples == 0) {
                        resampledScratch
                      } else {
                        resampledScratch.copyOfRange(offsetSamples, offsetSamples + chunk)
                      }
                      val written = ringBuffer.writeInterleaved(slice, chunk)
                      offsetSamples += written
                    }
                  } else {
                    Thread.sleep(5)
                  }
                }
              }

              codec.releaseOutputBuffer(outIdx, false)
              if ((info.flags and MediaCodec.BUFFER_FLAG_END_OF_STREAM) != 0) {
                outputDone = true
              }
            }
          }

          codec.stop()
          codec.release()
          codec = null
          extractor.release()
          extractor = null
          // Loop seamlessly if still running
        }
      } catch (_: InterruptedException) {
        // Normal stop
      } catch (e: Exception) {
        onError(e.localizedMessage ?: "Gagal memutar file audio.")
      } finally {
        try {
          codec?.stop()
        } catch (_: Exception) {
        }
        try {
          codec?.release()
        } catch (_: Exception) {
        }
        try {
          extractor?.release()
        } catch (_: Exception) {
        }
      }
    }, "PulseDSP-FileDecoder")
    decoderThread?.start()
  }

  private fun resolveFileName(uri: Uri): String {
    var result = "Audio Track"
    try {
      context.contentResolver.query(uri, null, null, null, null)?.use { cursor ->
        val nameIdx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
        if (nameIdx >= 0 && cursor.moveToFirst()) {
          result = cursor.getString(nameIdx) ?: result
        }
      }
    } catch (_: Exception) {
    }
    return result
  }
}

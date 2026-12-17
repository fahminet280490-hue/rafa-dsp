package com.example.dsp

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.pm.PackageManager
import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioManager
import android.media.AudioRecord
import android.media.AudioTrack
import android.media.MediaRecorder
import android.net.Uri
import android.os.Build
import android.os.Process
import androidx.core.content.ContextCompat
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Low-latency real-time audio engine driving AudioTrack (PERFORMANCE_MODE_LOW_LATENCY)
 * and optional AudioRecord on a dedicated THREAD_PRIORITY_URGENT_AUDIO thread.
 */
class LowLatencyAudioEngine(private val context: Context) {

  private val processor = DspProcessor()
  private val signalGenerator = SignalGenerator()
  private val fileDecoder = AudioFileDecoder(context)

  private val isRunningFlag = AtomicBoolean(false)
  private var audioThread: Thread? = null

  @Volatile private var sourceMode: AudioSourceMode = AudioSourceMode.GENERATOR
  @Volatile private var waveform: GeneratorWaveform = GeneratorWaveform.GROOVE_SYNTH

  private val _isRunning = MutableStateFlow(false)
  val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

  private val _telemetry = MutableStateFlow(MeterTelemetry())
  val telemetry: StateFlow<MeterTelemetry> = _telemetry.asStateFlow()

  private val _audioFileName = MutableStateFlow<String?>(null)
  val audioFileName: StateFlow<String?> = _audioFileName.asStateFlow()

  private val _isFilePlaying = MutableStateFlow(false)
  val isFilePlaying: StateFlow<Boolean> = _isFilePlaying.asStateFlow()

  private val _engineError = MutableStateFlow<String?>(null)
  val engineError: StateFlow<String?> = _engineError.asStateFlow()

  fun updateParams(params: DspParams) {
    processor.updateParams(params)
  }

  fun setSourceMode(mode: AudioSourceMode) {
    sourceMode = mode
    _engineError.value = null
  }

  fun setGeneratorWaveform(wf: GeneratorWaveform) {
    waveform = wf
  }

  fun resetClipIndicators() {
    processor.requestClipReset()
  }

  fun evaluateEqResponseDb(freqHz: Double): Double = processor.evaluateEqResponseDb(freqHz)

  fun loadAudioFile(uri: Uri) {
    _engineError.value = null
    fileDecoder.loadAndPlay(
      uri = uri,
      onDisplayName = { name -> _audioFileName.value = name },
      onError = { err -> _engineError.value = err }
    )
    _isFilePlaying.value = true
    sourceMode = AudioSourceMode.AUDIO_FILE
    if (!isRunningFlag.get()) {
      start()
    }
  }

  fun toggleFilePlayPause() {
    val next = !fileDecoder.isPlaying
    fileDecoder.setPlaying(next)
    _isFilePlaying.value = next
  }

  fun hasMicPermission(): Boolean =
    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
      PackageManager.PERMISSION_GRANTED

  fun start() {
    if (isRunningFlag.get()) return
    _engineError.value = null
    isRunningFlag.set(true)
    _isRunning.value = true

    audioThread = Thread({
      Process.setThreadPriority(Process.THREAD_PRIORITY_URGENT_AUDIO)
      runAudioLoop()
    }, "PulseDSP-AudioEngine").apply {
      priority = Thread.MAX_PRIORITY
      start()
    }
  }

  fun stop() {
    isRunningFlag.set(false)
    _isRunning.value = false
    audioThread?.interrupt()
    try {
      audioThread?.join(500)
    } catch (_: InterruptedException) {
    }
    audioThread = null
    processor.resetState()
    _telemetry.value = _telemetry.value.copy(
      inputPeakDbL = DspConstants.MIN_DB_METER,
      inputPeakDbR = DspConstants.MIN_DB_METER,
      outputPeakDbL = DspConstants.MIN_DB_METER,
      outputPeakDbR = DspConstants.MIN_DB_METER,
      outputRmsDbL = DspConstants.MIN_DB_METER,
      outputRmsDbR = DspConstants.MIN_DB_METER,
      peakHoldDbL = DspConstants.MIN_DB_METER,
      peakHoldDbR = DspConstants.MIN_DB_METER,
      gainReductionDb = 0f,
      cpuLoadPercent = 0f
    )
  }

  fun release() {
    stop()
    fileDecoder.stop()
  }

  private fun queryHardwareAudioConfig(): Pair<Int, Int> {
    val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
    val srStr = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_SAMPLE_RATE)
    val fpbStr = audioManager.getProperty(AudioManager.PROPERTY_OUTPUT_FRAMES_PER_BUFFER)
    val sampleRate = srStr?.toIntOrNull()?.coerceIn(44100, 96000) ?: 48000
    val framesPerBuffer = fpbStr?.toIntOrNull()?.coerceIn(64, 1024) ?: 256
    return sampleRate to framesPerBuffer
  }

  private fun runAudioLoop() {
    val (sampleRate, hardwareBurstFrames) = queryHardwareAudioConfig()
    processor.setSampleRate(sampleRate)
    signalGenerator.setSampleRate(sampleRate)
    fileDecoder.setTargetSampleRate(sampleRate)

    val minTrackBytes = AudioTrack.getMinBufferSize(
      sampleRate,
      AudioFormat.CHANNEL_OUT_STEREO,
      AudioFormat.ENCODING_PCM_FLOAT
    ).coerceAtLeast(hardwareBurstFrames * 2 * 4 * 2)

    val blockFrames = hardwareBurstFrames.coerceIn(128, 512)
    val trackBufferBytes = maxOf(minTrackBytes, blockFrames * 2 * 4 * 2)

    val trackBuilder = AudioTrack.Builder()
      .setAudioAttributes(
        AudioAttributes.Builder()
          .setUsage(AudioAttributes.USAGE_MEDIA)
          .setContentType(AudioAttributes.CONTENT_TYPE_MUSIC)
          .build()
      )
      .setAudioFormat(
        AudioFormat.Builder()
          .setSampleRate(sampleRate)
          .setEncoding(AudioFormat.ENCODING_PCM_FLOAT)
          .setChannelMask(AudioFormat.CHANNEL_OUT_STEREO)
          .build()
      )
      .setBufferSizeInBytes(trackBufferBytes)
      .setTransferMode(AudioTrack.MODE_STREAM)

    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
      trackBuilder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
    }

    val audioTrack = try {
      trackBuilder.build()
    } catch (e: Exception) {
      _engineError.value = "Gagal inisialisasi AudioTrack: ${e.localizedMessage}"
      isRunningFlag.set(false)
      _isRunning.value = false
      return
    }

    var audioRecord: AudioRecord? = null
    var recordUsesFloat = true
    var activeInputMode: AudioSourceMode? = null
    val interleavedBuffer = FloatArray(blockFrames * 2)
    val monoFloatScratch = FloatArray(blockFrames)
    val monoShortScratch = ShortArray(blockFrames)

    val blockBudgetNs = (blockFrames.toDouble() / sampleRate.toDouble()) * 1_000_000_000.0
    var lastTelemetryPublishNs = 0L

    try {
      audioTrack.play()

      while (isRunningFlag.get()) {
        val currentMode = sourceMode

        // Manage AudioRecord lifecycle dynamically when switching to/from MIC_LIVE
        if (currentMode == AudioSourceMode.MIC_LIVE && activeInputMode != AudioSourceMode.MIC_LIVE) {
          audioRecord?.releaseSafely()
          val created = createLowLatencyAudioRecord(sampleRate, blockFrames)
          audioRecord = created?.first
          recordUsesFloat = created?.second ?: true
          if (audioRecord == null) {
            _engineError.value = if (!hasMicPermission()) {
              "Izin mikrofon belum diberikan."
            } else {
              "Mikrofon tidak tersedia pada perangkat ini."
            }
            sourceMode = AudioSourceMode.GENERATOR
          } else {
            audioRecord.startRecording()
          }
          activeInputMode = sourceMode
        } else if (currentMode != AudioSourceMode.MIC_LIVE && activeInputMode == AudioSourceMode.MIC_LIVE) {
          audioRecord?.releaseSafely()
          audioRecord = null
          activeInputMode = currentMode
        } else {
          activeInputMode = currentMode
        }

        // Fill input buffer from active source
        when (activeInputMode) {
          AudioSourceMode.GENERATOR -> {
            signalGenerator.fillInterleaved(interleavedBuffer, blockFrames, waveform)
          }

          AudioSourceMode.AUDIO_FILE -> {
            fileDecoder.readAudioFrames(interleavedBuffer, blockFrames)
          }

          AudioSourceMode.MIC_LIVE -> {
            val rec = audioRecord
            if (rec != null && rec.recordingState == AudioRecord.RECORDSTATE_RECORDING) {
              if (recordUsesFloat) {
                val read = rec.read(monoFloatScratch, 0, blockFrames, AudioRecord.READ_BLOCKING)
                if (read > 0) {
                  for (i in 0 until read) {
                    val v = monoFloatScratch[i]
                    interleavedBuffer[i shl 1] = v
                    interleavedBuffer[(i shl 1) + 1] = v
                  }
                  if (read < blockFrames) {
                    interleavedBuffer.fill(0f, read * 2, blockFrames * 2)
                  }
                } else {
                  interleavedBuffer.fill(0f)
                }
              } else {
                val read = rec.read(monoShortScratch, 0, blockFrames)
                if (read > 0) {
                  for (i in 0 until read) {
                    val v = monoShortScratch[i] / 32768.0f
                    interleavedBuffer[i shl 1] = v
                    interleavedBuffer[(i shl 1) + 1] = v
                  }
                  if (read < blockFrames) {
                    interleavedBuffer.fill(0f, read * 2, blockFrames * 2)
                  }
                } else {
                  interleavedBuffer.fill(0f)
                }
              }
            } else {
              interleavedBuffer.fill(0f)
            }
          }

          else -> interleavedBuffer.fill(0f)
        }

        // Run real-time DSP chain & measure DSP CPU load
        val t0 = System.nanoTime()
        val rawTelemetry = processor.processInterleaved(interleavedBuffer, blockFrames)
        val t1 = System.nanoTime()
        val cpuPct = (((t1 - t0).toDouble() / blockBudgetNs) * 100.0).toFloat().coerceIn(0f, 100f)

        // Write processed float buffer to AudioTrack
        audioTrack.write(interleavedBuffer, 0, blockFrames * 2, AudioTrack.WRITE_BLOCKING)

        // Throttle UI telemetry updates to ~60 Hz
        val now = System.nanoTime()
        if (now - lastTelemetryPublishNs >= 16_000_000L) {
          lastTelemetryPublishNs = now
          _telemetry.value = rawTelemetry.copy(
            latencyMs = (blockFrames.toFloat() / sampleRate.toFloat()) * 1000f,
            cpuLoadPercent = cpuPct
          )
        }
      }
    } catch (_: InterruptedException) {
      // Clean stop
    } catch (e: Exception) {
      _engineError.value = "Error audio engine: ${e.localizedMessage}"
    } finally {
      audioRecord?.releaseSafely()
      try {
        audioTrack.pause()
        audioTrack.flush()
        audioTrack.stop()
      } catch (_: Exception) {
      }
      audioTrack.release()
    }
  }

  @SuppressLint("MissingPermission")
  private fun createLowLatencyAudioRecord(
    sampleRate: Int,
    blockFrames: Int
  ): Pair<AudioRecord, Boolean>? {
    if (!hasMicPermission()) return null

    val sources = intArrayOf(
      MediaRecorder.AudioSource.UNPROCESSED,
      MediaRecorder.AudioSource.VOICE_RECOGNITION,
      MediaRecorder.AudioSource.MIC
    )

    // Attempt 32-bit float capture first, then 16-bit PCM fallback
    for (encoding in intArrayOf(AudioFormat.ENCODING_PCM_FLOAT, AudioFormat.ENCODING_PCM_16BIT)) {
      val bytesPerSample = if (encoding == AudioFormat.ENCODING_PCM_FLOAT) 4 else 2
      val minRecBytes = AudioRecord.getMinBufferSize(
        sampleRate,
        AudioFormat.CHANNEL_IN_MONO,
        encoding
      )
      if (minRecBytes <= 0) continue
      val recBufferBytes = maxOf(minRecBytes, blockFrames * bytesPerSample * 2)

      for (src in sources) {
        try {
          val record = AudioRecord.Builder()
            .setAudioSource(src)
            .setAudioFormat(
              AudioFormat.Builder()
                .setSampleRate(sampleRate)
                .setEncoding(encoding)
                .setChannelMask(AudioFormat.CHANNEL_IN_MONO)
                .build()
            )
            .setBufferSizeInBytes(recBufferBytes)
            .build()

          if (record.state == AudioRecord.STATE_INITIALIZED) {
            return record to (encoding == AudioFormat.ENCODING_PCM_FLOAT)
          }
          record.release()
        } catch (_: Exception) {
        }
      }
    }
    return null
  }

  private fun AudioRecord.releaseSafely() {
    try {
      if (recordingState == AudioRecord.RECORDSTATE_RECORDING) {
        stop()
      }
    } catch (_: Exception) {
    }
    try {
      release()
    } catch (_: Exception) {
    }
  }
}

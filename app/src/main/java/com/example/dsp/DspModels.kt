package com.example.dsp

enum class AudioSourceMode {
  GENERATOR,
  MIC_LIVE,
  AUDIO_FILE
}

enum class GeneratorWaveform(val label: String) {
  GROOVE_SYNTH("Groove"),
  PINK_NOISE("Pink Noise"),
  SINE_1KHZ("1 kHz"),
  FREQ_SWEEP("Sweep")
}

enum class EqPreset(val label: String, val bandsDb: List<Float>) {
  FLAT("Flat", List(15) { 0f }),
  VOCAL_CLARITY(
    "Vocal",
    listOf(-6f, -4f, -2f, 0f, -1f, -1.5f, 0f, 1.5f, 2.5f, 3.5f, 4.5f, 4f, 3f, 2f, 1.5f)
  ),
  WARM_BASS(
    "Warm Bass",
    listOf(4.5f, 5.5f, 4.5f, 3f, 1.5f, 0f, -1f, -1f, 0f, 0.5f, 1f, 1.5f, 2f, 1.5f, 1f)
  ),
  LIVE_SCOOP(
    "V-Scoop",
    listOf(3.5f, 4.5f, 3.5f, 1.5f, -1f, -3f, -4f, -3.5f, -2f, 0f, 2f, 3.5f, 4.5f, 4f, 3f)
  ),
  MASTER_AIR(
    "Master Air",
    listOf(-1f, 1.5f, 2f, 1f, 0f, -0.5f, 0f, 0.5f, 1f, 1.5f, 2f, 2.5f, 3.5f, 4.5f, 5f)
  )
}

object DspConstants {
  val EQ_FREQUENCIES_HZ = floatArrayOf(
    25f, 40f, 63f, 100f, 160f,
    250f, 400f, 630f, 1000f, 1600f,
    2500f, 4000f, 6300f, 10000f, 16000f
  )

  val EQ_BAND_LABELS = listOf(
    "25", "40", "63", "100", "160",
    "250", "400", "630", "1k", "1.6k",
    "2.5k", "4k", "6.3k", "10k", "16k"
  )

  const val EQ_Q_FACTOR = 2.15f
  const val MIN_DB_METER = -60f
  const val MAX_DB_METER = 6f
  const val FADER_MIN_DB = -60f
  const val FADER_MAX_DB = 12f
  const val INPUT_GAIN_MIN_DB = -24f
  const val INPUT_GAIN_MAX_DB = 24f
}

data class DspParams(
  val inputGainDb: Float = 0f,
  val eqEnabled: Boolean = true,
  val eqBandGainsDb: List<Float> = List(15) { 0f },
  val compEnabled: Boolean = true,
  val compThresholdDb: Float = -18f,
  val compRatio: Float = 4.0f,
  val compAttackMs: Float = 10f,
  val compReleaseMs: Float = 120f,
  val compMakeupDb: Float = 2.0f,
  val pan: Float = 0f,
  val faderDb: Float = 0f,
  val isMuted: Boolean = false,
  val isSoloed: Boolean = false,
  val masterBypass: Boolean = false
)

data class MeterTelemetry(
  val inputPeakDbL: Float = -60f,
  val inputPeakDbR: Float = -60f,
  val outputPeakDbL: Float = -60f,
  val outputPeakDbR: Float = -60f,
  val outputRmsDbL: Float = -60f,
  val outputRmsDbR: Float = -60f,
  val peakHoldDbL: Float = -60f,
  val peakHoldDbR: Float = -60f,
  val clipL: Boolean = false,
  val clipR: Boolean = false,
  val gainReductionDb: Float = 0f,
  val sampleRate: Int = 48000,
  val bufferFrames: Int = 256,
  val latencyMs: Float = 5.3f,
  val cpuLoadPercent: Float = 0f
)

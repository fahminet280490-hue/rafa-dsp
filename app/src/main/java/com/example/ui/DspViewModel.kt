package com.example.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.example.dsp.AudioSourceMode
import com.example.dsp.DspConstants
import com.example.dsp.DspParams
import com.example.dsp.EqPreset
import com.example.dsp.GeneratorWaveform
import com.example.dsp.LowLatencyAudioEngine
import com.example.dsp.MeterTelemetry
import kotlinx.coroutines.FlowPreview
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.debounce
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

private val Context.dspDataStore by preferencesDataStore(name = "pulsedsp_settings")

enum class ConsoleTab(val label: String) {
  CHANNEL_STRIP("Channel Strip"),
  EQUALIZER_15("15-Band EQ"),
  COMPRESSOR("Compressor")
}

data class DspConsoleUiState(
  val params: DspParams = DspParams(),
  val sourceMode: AudioSourceMode = AudioSourceMode.GENERATOR,
  val waveform: GeneratorWaveform = GeneratorWaveform.GROOVE_SYNTH,
  val activeTab: ConsoleTab = ConsoleTab.CHANNEL_STRIP,
  val activePresetName: String = "Flat",
  val hasMicPermission: Boolean = false
)

@OptIn(FlowPreview::class)
class DspViewModel(application: Application) : AndroidViewModel(application) {

  private val engine = LowLatencyAudioEngine(application.applicationContext)
  private val dataStore = application.applicationContext.dspDataStore

  private val _uiState = MutableStateFlow(
    DspConsoleUiState(hasMicPermission = engine.hasMicPermission())
  )
  val uiState: StateFlow<DspConsoleUiState> = _uiState.asStateFlow()

  val isEngineRunning: StateFlow<Boolean> = engine.isRunning
  val telemetry: StateFlow<MeterTelemetry> = engine.telemetry
  val audioFileName: StateFlow<String?> = engine.audioFileName
  val isFilePlaying: StateFlow<Boolean> = engine.isFilePlaying
  val engineError: StateFlow<String?> = engine.engineError

  private object Keys {
    val INPUT_GAIN = floatPreferencesKey("input_gain_db")
    val EQ_ENABLED = booleanPreferencesKey("eq_enabled")
    val EQ_BANDS = stringPreferencesKey("eq_bands_csv")
    val COMP_ENABLED = booleanPreferencesKey("comp_enabled")
    val COMP_THRESH = floatPreferencesKey("comp_thresh_db")
    val COMP_RATIO = floatPreferencesKey("comp_ratio")
    val COMP_ATTACK = floatPreferencesKey("comp_attack_ms")
    val COMP_RELEASE = floatPreferencesKey("comp_release_ms")
    val COMP_MAKEUP = floatPreferencesKey("comp_makeup_db")
    val PAN = floatPreferencesKey("pan")
    val FADER = floatPreferencesKey("fader_db")
    val PRESET_NAME = stringPreferencesKey("preset_name")
  }

  init {
    viewModelScope.launch {
      val prefs = dataStore.data.first()
      val savedBands = prefs[Keys.EQ_BANDS]
        ?.split(",")
        ?.mapNotNull { it.toFloatOrNull() }
        ?.takeIf { it.size == 15 }
        ?: List(15) { 0f }

      val restored = DspParams(
        inputGainDb = (prefs[Keys.INPUT_GAIN] ?: 0f)
          .coerceIn(DspConstants.INPUT_GAIN_MIN_DB, DspConstants.INPUT_GAIN_MAX_DB),
        eqEnabled = prefs[Keys.EQ_ENABLED] ?: true,
        eqBandGainsDb = savedBands,
        compEnabled = prefs[Keys.COMP_ENABLED] ?: true,
        compThresholdDb = (prefs[Keys.COMP_THRESH] ?: -18f).coerceIn(-40f, 0f),
        compRatio = (prefs[Keys.COMP_RATIO] ?: 4f).coerceIn(1f, 20f),
        compAttackMs = (prefs[Keys.COMP_ATTACK] ?: 10f).coerceIn(0.5f, 100f),
        compReleaseMs = (prefs[Keys.COMP_RELEASE] ?: 120f).coerceIn(20f, 1000f),
        compMakeupDb = (prefs[Keys.COMP_MAKEUP] ?: 2f).coerceIn(0f, 24f),
        pan = (prefs[Keys.PAN] ?: 0f).coerceIn(-1f, 1f),
        faderDb = (prefs[Keys.FADER] ?: 0f)
          .coerceIn(DspConstants.FADER_MIN_DB, DspConstants.FADER_MAX_DB)
      )
      val presetName = prefs[Keys.PRESET_NAME] ?: "Custom"
      _uiState.update { it.copy(params = restored, activePresetName = presetName) }
      engine.updateParams(restored)
    }

    // Debounced persistence so smooth slider dragging stays ultra-responsive
    viewModelScope.launch {
      _uiState
        .debounce(400L)
        .collect { state ->
          saveParams(state.params, state.activePresetName)
        }
    }
  }

  private suspend fun saveParams(p: DspParams, presetName: String) {
    dataStore.edit { prefs ->
      prefs[Keys.INPUT_GAIN] = p.inputGainDb
      prefs[Keys.EQ_ENABLED] = p.eqEnabled
      prefs[Keys.EQ_BANDS] = p.eqBandGainsDb.joinToString(",")
      prefs[Keys.COMP_ENABLED] = p.compEnabled
      prefs[Keys.COMP_THRESH] = p.compThresholdDb
      prefs[Keys.COMP_RATIO] = p.compRatio
      prefs[Keys.COMP_ATTACK] = p.compAttackMs
      prefs[Keys.COMP_RELEASE] = p.compReleaseMs
      prefs[Keys.COMP_MAKEUP] = p.compMakeupDb
      prefs[Keys.PAN] = p.pan
      prefs[Keys.FADER] = p.faderDb
      prefs[Keys.PRESET_NAME] = presetName
    }
  }

  fun toggleEngine() {
    if (engine.isRunning.value) {
      engine.stop()
    } else {
      engine.start()
    }
  }

  fun selectTab(tab: ConsoleTab) {
    _uiState.update { it.copy(activeTab = tab) }
  }

  fun setSourceMode(mode: AudioSourceMode) {
    _uiState.update { it.copy(sourceMode = mode) }
    engine.setSourceMode(mode)
    if (!engine.isRunning.value && mode != AudioSourceMode.AUDIO_FILE) {
      engine.start()
    }
  }

  fun onMicPermissionResult(granted: Boolean) {
    _uiState.update { it.copy(hasMicPermission = granted) }
    if (granted) {
      setSourceMode(AudioSourceMode.MIC_LIVE)
    }
  }

  fun setGeneratorWaveform(waveform: GeneratorWaveform) {
    _uiState.update { it.copy(waveform = waveform) }
    engine.setGeneratorWaveform(waveform)
    if (_uiState.value.sourceMode != AudioSourceMode.GENERATOR) {
      setSourceMode(AudioSourceMode.GENERATOR)
    } else if (!engine.isRunning.value) {
      engine.start()
    }
  }

  fun loadAudioFile(uri: Uri) {
    _uiState.update { it.copy(sourceMode = AudioSourceMode.AUDIO_FILE) }
    engine.loadAudioFile(uri)
  }

  fun toggleFilePlayPause() {
    engine.toggleFilePlayPause()
  }

  fun setInputGain(db: Float) {
    updateParams { it.copy(inputGainDb = db.coerceIn(DspConstants.INPUT_GAIN_MIN_DB, DspConstants.INPUT_GAIN_MAX_DB)) }
  }

  fun toggleEqEnabled() {
    updateParams { it.copy(eqEnabled = !it.eqEnabled) }
  }

  fun setEqBandGain(bandIndex: Int, gainDb: Float) {
    if (bandIndex !in 0..14) return
    val clamped = gainDb.coerceIn(-12f, 12f)
    _uiState.update { state ->
      val updated = state.params.eqBandGainsDb.toMutableList()
      updated[bandIndex] = clamped
      val newParams = state.params.copy(eqBandGainsDb = updated)
      engine.updateParams(newParams)
      state.copy(params = newParams, activePresetName = "Custom")
    }
  }

  fun applyEqPreset(preset: EqPreset) {
    _uiState.update { state ->
      val newParams = state.params.copy(
        eqEnabled = true,
        eqBandGainsDb = preset.bandsDb
      )
      engine.updateParams(newParams)
      state.copy(params = newParams, activePresetName = preset.label)
    }
  }

  fun toggleCompEnabled() {
    updateParams { it.copy(compEnabled = !it.compEnabled) }
  }

  fun setCompThreshold(db: Float) {
    updateParams { it.copy(compThresholdDb = db.coerceIn(-40f, 0f)) }
  }

  fun setCompRatio(ratio: Float) {
    updateParams { it.copy(compRatio = ratio.coerceIn(1f, 20f)) }
  }

  fun setCompAttack(ms: Float) {
    updateParams { it.copy(compAttackMs = ms.coerceIn(0.5f, 100f)) }
  }

  fun setCompRelease(ms: Float) {
    updateParams { it.copy(compReleaseMs = ms.coerceIn(20f, 1000f)) }
  }

  fun setCompMakeup(db: Float) {
    updateParams { it.copy(compMakeupDb = db.coerceIn(0f, 24f)) }
  }

  fun setPan(pan: Float) {
    updateParams { it.copy(pan = pan.coerceIn(-1f, 1f)) }
  }

  fun setFader(db: Float) {
    updateParams { it.copy(faderDb = db.coerceIn(DspConstants.FADER_MIN_DB, DspConstants.FADER_MAX_DB)) }
  }

  fun toggleMute() {
    updateParams { it.copy(isMuted = !it.isMuted) }
  }

  fun toggleSolo() {
    updateParams { it.copy(isSoloed = !it.isSoloed) }
  }

  fun toggleMasterBypass() {
    updateParams { it.copy(masterBypass = !it.masterBypass) }
  }

  fun resetAllParameters() {
    val flat = DspParams()
    _uiState.update { it.copy(params = flat, activePresetName = "Flat") }
    engine.updateParams(flat)
  }

  fun resetClipIndicators() {
    engine.resetClipIndicators()
  }

  fun evaluateEqCurve(freqHz: Double): Double = engine.evaluateEqResponseDb(freqHz)

  private inline fun updateParams(transform: (DspParams) -> DspParams) {
    _uiState.update { state ->
      val next = transform(state.params)
      engine.updateParams(next)
      state.copy(params = next)
    }
  }

  override fun onCleared() {
    super.onCleared()
    engine.release()
  }
}

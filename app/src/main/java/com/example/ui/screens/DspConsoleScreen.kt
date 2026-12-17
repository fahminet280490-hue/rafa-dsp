package com.example.ui.screens

import android.Manifest
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.defaultMinSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AudioFile
import androidx.compose.material.icons.filled.Equalizer
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.PowerSettingsNew
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.outlined.Compress
import androidx.compose.material.icons.outlined.WarningAmber
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.example.dsp.AudioSourceMode
import com.example.dsp.GeneratorWaveform
import com.example.dsp.MeterTelemetry
import com.example.ui.ConsoleTab
import com.example.ui.DspViewModel
import com.example.ui.components.ChannelStripModule
import com.example.ui.components.CompressorModule
import com.example.ui.components.ConsoleMuteSoloButton
import com.example.ui.components.FifteenBandEqModule
import com.example.ui.components.StereoPeakMeterBridge
import com.example.ui.theme.LocalStudioPalette
import com.example.ui.theme.StudioMonoStyle

@Composable
fun DspConsoleScreen(
  viewModel: DspViewModel
) {
  val palette = LocalStudioPalette.current
  val uiState by viewModel.uiState.collectAsStateWithLifecycle()
  val isRunning by viewModel.isEngineRunning.collectAsStateWithLifecycle()
  val telemetry by viewModel.telemetry.collectAsStateWithLifecycle()
  val audioFileName by viewModel.audioFileName.collectAsStateWithLifecycle()
  val isFilePlaying by viewModel.isFilePlaying.collectAsStateWithLifecycle()
  val engineError by viewModel.engineError.collectAsStateWithLifecycle()

  val micPermissionLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.RequestPermission()
  ) { granted ->
    viewModel.onMicPermissionResult(granted)
  }

  val audioFileLauncher = rememberLauncherForActivityResult(
    contract = ActivityResultContracts.OpenDocument()
  ) { uri ->
    if (uri != null) {
      viewModel.loadAudioFile(uri)
    }
  }

  // Handle back button when on secondary EQ or Compressor tab
  BackHandler(enabled = uiState.activeTab != ConsoleTab.CHANNEL_STRIP) {
    viewModel.selectTab(ConsoleTab.CHANNEL_STRIP)
  }

  BoxWithConstraints(
    modifier = Modifier
      .fillMaxSize()
      .background(MaterialTheme.colorScheme.background)
  ) {
    val isExpandedLayout = maxWidth >= 720.dp

    Scaffold(
      modifier = Modifier.fillMaxSize(),
      containerColor = MaterialTheme.colorScheme.background,
      contentWindowInsets = WindowInsets.statusBars,
      bottomBar = {
        if (!isExpandedLayout) {
          StudioBottomNavBar(
            activeTab = uiState.activeTab,
            onSelectTab = viewModel::selectTab
          )
        }
      }
    ) { innerPadding ->
      Column(
        modifier = Modifier
          .fillMaxSize()
          .padding(innerPadding)
          .let { if (isExpandedLayout) it.windowInsetsPadding(WindowInsets.navigationBars) else it }
          .padding(horizontal = 10.dp, vertical = 6.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
      ) {
        // 1. Studio Top Header & Transport Bar
        StudioHeaderBar(
          isRunning = isRunning,
          masterBypass = uiState.params.masterBypass,
          isSoloed = uiState.params.isSoloed,
          telemetry = telemetry,
          onToggleEngine = viewModel::toggleEngine,
          onToggleBypass = viewModel::toggleMasterBypass,
          onResetAll = viewModel::resetAllParameters
        )

        // 2. Audio Input Source Selector & Source Sub-Controls
        AudioSourceBar(
          sourceMode = uiState.sourceMode,
          waveform = uiState.waveform,
          audioFileName = audioFileName,
          isFilePlaying = isFilePlaying,
          onSelectGenerator = { viewModel.setSourceMode(AudioSourceMode.GENERATOR) },
          onSelectMic = {
            if (uiState.hasMicPermission) {
              viewModel.setSourceMode(AudioSourceMode.MIC_LIVE)
            } else {
              micPermissionLauncher.launch(Manifest.permission.RECORD_AUDIO)
            }
          },
          onPickAudioFile = { audioFileLauncher.launch(arrayOf("audio/*")) },
          onSelectWaveform = viewModel::setGeneratorWaveform,
          onToggleFilePlayPause = viewModel::toggleFilePlayPause
        )

        // Feedback / Error Banner
        AnimatedVisibility(
          visible = engineError != null || uiState.sourceMode == AudioSourceMode.MIC_LIVE
        ) {
          val isErr = engineError != null
          Row(
            modifier = Modifier
              .fillMaxWidth()
              .clip(RoundedCornerShape(8.dp))
              .background(
                if (isErr) palette.clipRed.copy(alpha = 0.14f)
                else palette.amberSolo.copy(alpha = 0.12f)
              )
              .border(
                1.dp,
                if (isErr) palette.clipRed else palette.amberSolo.copy(alpha = 0.5f),
                RoundedCornerShape(8.dp)
              )
              .padding(horizontal = 10.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
          ) {
            Icon(
              imageVector = Icons.Outlined.WarningAmber,
              contentDescription = null,
              tint = if (isErr) palette.clipRed else palette.amberSolo,
              modifier = Modifier.size(16.dp)
            )
            Text(
              text = engineError
                ?: "Mode Mic Live aktif — gunakan headphone untuk mencegah feedback akustik.",
              style = MaterialTheme.typography.bodySmall,
              color = palette.textPrimary
            )
          }
        }

        // 3. Main Adaptive Console Workspace
        if (isExpandedLayout) {
          // Tablet / Landscape Multi-Rack Pro Console
          Row(
            modifier = Modifier
              .weight(1f)
              .fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(10.dp)
          ) {
            Column(
              modifier = Modifier
                .weight(1.45f)
                .fillMaxHeight()
                .verticalScroll(rememberScrollState()),
              verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
              FifteenBandEqModule(
                eqEnabled = uiState.params.eqEnabled,
                bandGainsDb = uiState.params.eqBandGainsDb,
                activePresetName = uiState.activePresetName,
                evaluateEqCurve = viewModel::evaluateEqCurve,
                onToggleEq = viewModel::toggleEqEnabled,
                onBandChange = viewModel::setEqBandGain,
                onSelectPreset = viewModel::applyEqPreset,
                modifier = Modifier.fillMaxWidth()
              )

              CompressorModule(
                compEnabled = uiState.params.compEnabled,
                thresholdDb = uiState.params.compThresholdDb,
                ratio = uiState.params.compRatio,
                attackMs = uiState.params.compAttackMs,
                releaseMs = uiState.params.compReleaseMs,
                makeupDb = uiState.params.compMakeupDb,
                gainReductionDb = telemetry.gainReductionDb,
                onToggleComp = viewModel::toggleCompEnabled,
                onThresholdChange = viewModel::setCompThreshold,
                onRatioChange = viewModel::setCompRatio,
                onAttackChange = viewModel::setCompAttack,
                onReleaseChange = viewModel::setCompRelease,
                onMakeupChange = viewModel::setCompMakeup,
                modifier = Modifier.fillMaxWidth()
              )
            }

            ChannelStripModule(
              params = uiState.params,
              telemetry = telemetry,
              onInputGainChange = viewModel::setInputGain,
              onPanChange = viewModel::setPan,
              onFaderChange = viewModel::setFader,
              onToggleMute = viewModel::toggleMute,
              onToggleSolo = viewModel::toggleSolo,
              onToggleEq = viewModel::toggleEqEnabled,
              onToggleComp = viewModel::toggleCompEnabled,
              onResetClip = viewModel::resetClipIndicators,
              modifier = Modifier
                .weight(1f)
                .fillMaxHeight()
            )
          }
        } else {
          // Compact Handheld Phone Layout
          when (uiState.activeTab) {
            ConsoleTab.CHANNEL_STRIP -> {
              ChannelStripModule(
                params = uiState.params,
                telemetry = telemetry,
                onInputGainChange = viewModel::setInputGain,
                onPanChange = viewModel::setPan,
                onFaderChange = viewModel::setFader,
                onToggleMute = viewModel::toggleMute,
                onToggleSolo = viewModel::toggleSolo,
                onToggleEq = viewModel::toggleEqEnabled,
                onToggleComp = viewModel::toggleCompEnabled,
                onResetClip = viewModel::resetClipIndicators,
                modifier = Modifier
                  .weight(1f)
                  .fillMaxWidth()
              )
            }

            ConsoleTab.EQUALIZER_15 -> {
              Row(
                modifier = Modifier
                  .weight(1f)
                  .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
              ) {
                Box(
                  modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                ) {
                  FifteenBandEqModule(
                    eqEnabled = uiState.params.eqEnabled,
                    bandGainsDb = uiState.params.eqBandGainsDb,
                    activePresetName = uiState.activePresetName,
                    evaluateEqCurve = viewModel::evaluateEqCurve,
                    onToggleEq = viewModel::toggleEqEnabled,
                    onBandChange = viewModel::setEqBandGain,
                    onSelectPreset = viewModel::applyEqPreset,
                    modifier = Modifier.fillMaxWidth()
                  )
                }
                PersistentMiniMeterDock(
                  telemetry = telemetry,
                  isMuted = uiState.params.isMuted,
                  isSoloed = uiState.params.isSoloed,
                  onToggleMute = viewModel::toggleMute,
                  onToggleSolo = viewModel::toggleSolo,
                  onResetClip = viewModel::resetClipIndicators,
                  modifier = Modifier
                    .width(66.dp)
                    .fillMaxHeight()
                )
              }
            }

            ConsoleTab.COMPRESSOR -> {
              Row(
                modifier = Modifier
                  .weight(1f)
                  .fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
              ) {
                Box(
                  modifier = Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .verticalScroll(rememberScrollState())
                ) {
                  CompressorModule(
                    compEnabled = uiState.params.compEnabled,
                    thresholdDb = uiState.params.compThresholdDb,
                    ratio = uiState.params.compRatio,
                    attackMs = uiState.params.compAttackMs,
                    releaseMs = uiState.params.compReleaseMs,
                    makeupDb = uiState.params.compMakeupDb,
                    gainReductionDb = telemetry.gainReductionDb,
                    onToggleComp = viewModel::toggleCompEnabled,
                    onThresholdChange = viewModel::setCompThreshold,
                    onRatioChange = viewModel::setCompRatio,
                    onAttackChange = viewModel::setCompAttack,
                    onReleaseChange = viewModel::setCompRelease,
                    onMakeupChange = viewModel::setCompMakeup,
                    modifier = Modifier.fillMaxWidth()
                  )
                }
                PersistentMiniMeterDock(
                  telemetry = telemetry,
                  isMuted = uiState.params.isMuted,
                  isSoloed = uiState.params.isSoloed,
                  onToggleMute = viewModel::toggleMute,
                  onToggleSolo = viewModel::toggleSolo,
                  onResetClip = viewModel::resetClipIndicators,
                  modifier = Modifier
                    .width(66.dp)
                    .fillMaxHeight()
                )
              }
            }
          }
        }
      }
    }
  }
}

@Composable
private fun StudioHeaderBar(
  isRunning: Boolean,
  masterBypass: Boolean,
  isSoloed: Boolean,
  telemetry: MeterTelemetry,
  onToggleEngine: () -> Unit,
  onToggleBypass: () -> Unit,
  onResetAll: () -> Unit
) {
  val palette = LocalStudioPalette.current

  Row(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(12.dp))
      .background(palette.rackSurface)
      .border(1.dp, palette.border, RoundedCornerShape(12.dp))
      .padding(horizontal = 10.dp, vertical = 6.dp),
    horizontalArrangement = Arrangement.SpaceBetween,
    verticalAlignment = Alignment.CenterVertically
  ) {
    // Brand & Real-time DSP Telemetry
    Column(modifier = Modifier.weight(1f)) {
      Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        Box(
          modifier = Modifier
            .size(8.dp)
            .clip(CircleShape)
            .background(if (isRunning) palette.meterGreen else palette.textMuted)
        )
        Text(
          text = "PulseDSP",
          style = MaterialTheme.typography.titleLarge,
          color = palette.textPrimary
        )
        if (isSoloed) {
          Box(
            modifier = Modifier
              .clip(RoundedCornerShape(4.dp))
              .background(palette.amberSolo)
              .padding(horizontal = 5.dp, vertical = 1.dp)
          ) {
            Text(
              text = "SOLO PFL",
              style = MaterialTheme.typography.labelSmall.copy(fontSize = 9.sp),
              color = Color.Black
            )
          }
        }
      }

      val srKhz = telemetry.sampleRate / 1000f
      Text(
        text = if (isRunning) {
          String.format("%.1fkHz • %.1fms • DSP %.0f%%", srKhz, telemetry.latencyMs, telemetry.cpuLoadPercent)
        } else {
          "STANDBY • 32-BIT FLOAT"
        },
        style = StudioMonoStyle.copy(fontSize = 10.sp),
        color = if (isRunning) palette.cyanActive else palette.textMuted,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis
      )
    }

    // Action Controls (each >= 48dp touch target)
    Row(
      horizontalArrangement = Arrangement.spacedBy(6.dp),
      verticalAlignment = Alignment.CenterVertically
    ) {
      // Master Bypass
      Box(
        modifier = Modifier
          .defaultMinSize(minWidth = 48.dp, minHeight = 48.dp)
          .clip(RoundedCornerShape(8.dp))
          .background(if (masterBypass) palette.amberSolo else palette.panelSurface)
          .border(
            1.dp,
            if (masterBypass) palette.amberSolo else palette.border,
            RoundedCornerShape(8.dp)
          )
          .clickable(onClick = onToggleBypass)
          .testTag("master_bypass_button")
          .padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center
      ) {
        Text(
          text = "BYP",
          style = MaterialTheme.typography.labelMedium,
          color = if (masterBypass) Color.Black else palette.textSecondary
        )
      }

      // Reset All
      IconButton(
        onClick = onResetAll,
        modifier = Modifier.testTag("reset_all_button")
      ) {
        Icon(
          imageVector = Icons.Default.Refresh,
          contentDescription = "Reset semua parameter DSP",
          tint = palette.textSecondary,
          modifier = Modifier.size(20.dp)
        )
      }

      // Engine Start / Stop Power Button
      Row(
        modifier = Modifier
          .defaultMinSize(minWidth = 68.dp, minHeight = 48.dp)
          .clip(RoundedCornerShape(8.dp))
          .background(if (isRunning) palette.meterGreen.copy(alpha = 0.2f) else palette.cyanActive)
          .border(
            1.dp,
            if (isRunning) palette.meterGreen else palette.cyanActive,
            RoundedCornerShape(8.dp)
          )
          .clickable(onClick = onToggleEngine)
          .testTag("engine_power_button")
          .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
      ) {
        Icon(
          imageVector = Icons.Default.PowerSettingsNew,
          contentDescription = if (isRunning) "Matikan DSP Engine" else "Nyalakan DSP Engine",
          tint = if (isRunning) palette.meterGreen else Color.Black,
          modifier = Modifier.size(18.dp)
        )
        Text(
          text = if (isRunning) "RUN" else "START",
          style = MaterialTheme.typography.labelMedium,
          color = if (isRunning) palette.meterGreen else Color.Black
        )
      }
    }
  }
}

@Composable
private fun AudioSourceBar(
  sourceMode: AudioSourceMode,
  waveform: GeneratorWaveform,
  audioFileName: String?,
  isFilePlaying: Boolean,
  onSelectGenerator: () -> Unit,
  onSelectMic: () -> Unit,
  onPickAudioFile: () -> Unit,
  onSelectWaveform: (GeneratorWaveform) -> Unit,
  onToggleFilePlayPause: () -> Unit
) {
  val palette = LocalStudioPalette.current

  Column(
    modifier = Modifier
      .fillMaxWidth()
      .clip(RoundedCornerShape(10.dp))
      .background(palette.rackSurface)
      .border(1.dp, palette.border, RoundedCornerShape(10.dp))
      .padding(horizontal = 8.dp, vertical = 6.dp),
    verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    Row(
      modifier = Modifier.fillMaxWidth(),
      horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
      SourceChip(
        icon = Icons.Default.GraphicEq,
        label = "Signal Gen",
        selected = sourceMode == AudioSourceMode.GENERATOR,
        onClick = onSelectGenerator,
        testTag = "source_generator_chip",
        modifier = Modifier.weight(1f)
      )
      SourceChip(
        icon = Icons.Default.Mic,
        label = "Mic Live",
        selected = sourceMode == AudioSourceMode.MIC_LIVE,
        onClick = onSelectMic,
        testTag = "source_mic_chip",
        modifier = Modifier.weight(1f)
      )
      SourceChip(
        icon = Icons.Default.AudioFile,
        label = "Audio File",
        selected = sourceMode == AudioSourceMode.AUDIO_FILE,
        onClick = onPickAudioFile,
        testTag = "source_file_chip",
        modifier = Modifier.weight(1f)
      )
    }

    // Contextual sub-bar for Signal Generator or Audio File
    if (sourceMode == AudioSourceMode.GENERATOR) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .horizontalScroll(rememberScrollState()),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
      ) {
        GeneratorWaveform.entries.forEach { wf ->
          val active = waveform == wf
          Box(
            modifier = Modifier
              .defaultMinSize(minWidth = 64.dp, minHeight = 48.dp)
              .clip(RoundedCornerShape(6.dp))
              .background(if (active) palette.cyanActive.copy(alpha = 0.16f) else palette.panelSurface)
              .border(
                1.dp,
                if (active) palette.cyanActive else palette.border,
                RoundedCornerShape(6.dp)
              )
              .clickable { onSelectWaveform(wf) }
              .testTag("waveform_${wf.name.lowercase()}")
              .padding(horizontal = 10.dp),
            contentAlignment = Alignment.Center
          ) {
            Text(
              text = wf.label,
              style = MaterialTheme.typography.labelSmall,
              color = if (active) palette.cyanActive else palette.textSecondary
            )
          }
        }
      }
    } else if (sourceMode == AudioSourceMode.AUDIO_FILE) {
      Row(
        modifier = Modifier
          .fillMaxWidth()
          .clip(RoundedCornerShape(6.dp))
          .background(palette.panelSurface)
          .padding(horizontal = 8.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
      ) {
        Text(
          text = audioFileName ?: "Belum ada file audio",
          style = MaterialTheme.typography.bodySmall,
          color = palette.textPrimary,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
          modifier = Modifier.weight(1f)
        )
        Row {
          IconButton(
            onClick = onToggleFilePlayPause,
            modifier = Modifier.testTag("file_play_pause_button")
          ) {
            Icon(
              imageVector = if (isFilePlaying) Icons.Default.Pause else Icons.Default.PlayArrow,
              contentDescription = if (isFilePlaying) "Jeda audio" else "Putar audio",
              tint = palette.cyanActive
            )
          }
          IconButton(
            onClick = onPickAudioFile,
            modifier = Modifier.testTag("pick_another_file_button")
          ) {
            Icon(
              imageVector = Icons.Default.AudioFile,
              contentDescription = "Pilih file audio lain",
              tint = palette.textSecondary
            )
          }
        }
      }
    }
  }
}

@Composable
private fun SourceChip(
  icon: androidx.compose.ui.graphics.vector.ImageVector,
  label: String,
  selected: Boolean,
  onClick: () -> Unit,
  testTag: String,
  modifier: Modifier = Modifier
) {
  val palette = LocalStudioPalette.current
  Row(
    modifier = modifier
      .defaultMinSize(minHeight = 48.dp)
      .clip(RoundedCornerShape(8.dp))
      .background(if (selected) palette.cyanActive.copy(alpha = 0.16f) else palette.panelSurface)
      .border(1.dp, if (selected) palette.cyanActive else palette.border, RoundedCornerShape(8.dp))
      .clickable(onClick = onClick)
      .testTag(testTag)
      .padding(horizontal = 6.dp),
    horizontalArrangement = Arrangement.Center,
    verticalAlignment = Alignment.CenterVertically
  ) {
    Icon(
      imageVector = icon,
      contentDescription = null,
      tint = if (selected) palette.cyanActive else palette.textSecondary,
      modifier = Modifier.size(16.dp)
    )
    Spacer(modifier = Modifier.width(5.dp))
    Text(
      text = label,
      style = MaterialTheme.typography.labelSmall,
      color = if (selected) palette.cyanActive else palette.textSecondary,
      maxLines = 1,
      overflow = TextOverflow.Ellipsis
    )
  }
}

@Composable
private fun PersistentMiniMeterDock(
  telemetry: MeterTelemetry,
  isMuted: Boolean,
  isSoloed: Boolean,
  onToggleMute: () -> Unit,
  onToggleSolo: () -> Unit,
  onResetClip: () -> Unit,
  modifier: Modifier = Modifier
) {
  val palette = LocalStudioPalette.current
  Column(
    modifier = modifier,
    verticalArrangement = Arrangement.spacedBy(6.dp)
  ) {
    ConsoleMuteSoloButton(
      label = "M",
      shortTag = "M",
      active = isMuted,
      activeBg = palette.muteRed,
      activeBorder = palette.clipRed,
      onClick = onToggleMute,
      testTag = "dock_mute_button",
      modifier = Modifier.fillMaxWidth()
    )
    ConsoleMuteSoloButton(
      label = "S",
      shortTag = "S",
      active = isSoloed,
      activeBg = palette.amberSolo,
      activeBorder = palette.amberSolo,
      activeTextColor = Color.Black,
      onClick = onToggleSolo,
      testTag = "dock_solo_button",
      modifier = Modifier.fillMaxWidth()
    )
    StereoPeakMeterBridge(
      telemetry = telemetry,
      onResetClip = onResetClip,
      compact = true,
      modifier = Modifier
        .weight(1f)
        .fillMaxWidth()
    )
  }
}

@Composable
private fun StudioBottomNavBar(
  activeTab: ConsoleTab,
  onSelectTab: (ConsoleTab) -> Unit
) {
  val palette = LocalStudioPalette.current
  NavigationBar(
    containerColor = palette.rackSurface,
    contentColor = palette.textPrimary,
    windowInsets = WindowInsets.navigationBars
  ) {
    ConsoleTab.entries.forEach { tab ->
      val icon = when (tab) {
        ConsoleTab.CHANNEL_STRIP -> Icons.Default.Tune
        ConsoleTab.EQUALIZER_15 -> Icons.Default.Equalizer
        ConsoleTab.COMPRESSOR -> Icons.Outlined.Compress
      }
      NavigationBarItem(
        selected = activeTab == tab,
        onClick = { onSelectTab(tab) },
        icon = { Icon(imageVector = icon, contentDescription = tab.label) },
        label = {
          Text(
            text = tab.label,
            style = MaterialTheme.typography.labelSmall,
            maxLines = 1
          )
        },
        colors = NavigationBarItemDefaults.colors(
          selectedIconColor = palette.cyanActive,
          selectedTextColor = palette.cyanActive,
          indicatorColor = palette.cyanActive.copy(alpha = 0.16f),
          unselectedIconColor = palette.textSecondary,
          unselectedTextColor = palette.textSecondary
        ),
        modifier = Modifier.testTag("nav_tab_${tab.name.lowercase()}")
      )
    }
  }
}

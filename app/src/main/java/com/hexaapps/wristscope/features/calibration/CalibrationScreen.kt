package com.hexaapps.wristscope.features.calibration

import android.Manifest
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleStartEffect
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.Text
import com.hexaapps.wristscope.core.design.BodyText
import com.hexaapps.wristscope.core.design.ListScreen
import com.hexaapps.wristscope.core.design.LocalInstrumentColors
import com.hexaapps.wristscope.core.design.SectionLabel
import com.hexaapps.wristscope.core.design.StatRow
import com.hexaapps.wristscope.core.permissions.Permissions
import com.hexaapps.wristscope.core.utilities.Format
import com.hexaapps.wristscope.domain.models.AppSettings
import com.hexaapps.wristscope.domain.models.InstrumentType

@Composable
fun CalibrationScreen(viewModel: CalibrationViewModel, state: CalibrationState, settings: AppSettings) {
    val context = LocalContext.current
    var denied by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        denied = !granted
        if (granted) viewModel.listen()
    }
    // The microphone must not stay open behind another screen.
    LifecycleStartEffect(viewModel) { onStopOrDispose { viewModel.stopListening() } }

    ListScreen {
        item { ListHeader { Text("Calibration") } }
        state.message?.let { item { BodyText(it, color = LocalInstrumentColors.current.warning) } }
        item { SectionLabel("Sound level") }
        if (!viewModel.microphoneAvailable) {
            item { BodyText("This watch has no microphone.") }
        } else {
            item {
                StatRow("Status", settings.soundCalibration?.let { "Set ${Format.dateTime(it.calibratedAtMs)}" } ?: "Not calibrated")
            }
            settings.soundCalibration?.let { item { StatRow("Offset", "${Format.number(it.offsetDb, 1)} dB") } }
            if (state.listening) {
                item { BodyText("Hold a sound level meter beside the watch with a steady sound playing. Enter the meter's reading.") }
                item { StatRow("Watch", state.measuredDbfs?.let { "${Format.number(it, 1)} dBFS" } ?: "Listening") }
                item { StatRow("Meter dB(${settings.exposure.frequencyWeighting.symbol})", Format.number(state.referenceDb, 1)) }
                item {
                    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(4.dp, Alignment.CenterHorizontally)) {
                        listOf(-5.0 to "-5", -0.5 to "-.5", 0.5 to "+.5", 5.0 to "+5").forEach { (delta, label) ->
                            FilledTonalIconButton(
                                onClick = { viewModel.adjustReference(delta) },
                                modifier = Modifier.size(40.dp).semantics { contentDescription = "Change meter reading by $delta" },
                            ) { Text(label) }
                        }
                    }
                }
                item { StatRow("New offset", state.offsetDb?.let { "${Format.number(it, 1)} dB" } ?: Format.NONE) }
                item {
                    Button(onClick = viewModel::saveSound, enabled = state.measuredDbfs != null, modifier = Modifier.fillMaxWidth()) {
                        Text("Save calibration")
                    }
                }
            } else {
                item {
                    Button(
                        onClick = {
                            if (Permissions.canMeasure(context, InstrumentType.SOUND)) viewModel.listen()
                            else launcher.launch(Manifest.permission.RECORD_AUDIO)
                        },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text("Start listening") }
                }
                if (denied) item { BodyText(Permissions.deniedExplanation(InstrumentType.SOUND)) }
            }
            if (settings.soundCalibration != null) {
                item {
                    Button(
                        onClick = viewModel::clearSound,
                        modifier = Modifier.fillMaxWidth(),
                        colors = ButtonDefaults.filledTonalButtonColors(),
                    ) { Text("Remove calibration") }
                }
            }
        }
        item { SectionLabel("Accelerometer") }
        if (!viewModel.accelerometerAvailable) {
            item { BodyText("This watch has no accelerometer.") }
        } else {
            settings.motionCalibration?.let {
                item { StatRow("Noise at rest", "${Format.number(it.noiseFloorRms, 3)} m/s²") }
                item { StatRow("Gravity", "${Format.number(it.gravityMean, 2)} m/s²") }
            }
            item { BodyText("Lay the watch still on a table. The check takes 6 seconds and sets the level below which vibration is ignored.") }
            item {
                Button(onClick = viewModel::checkRest, enabled = !state.restCheckRunning, modifier = Modifier.fillMaxWidth()) {
                    Text(if (state.restCheckRunning) "Checking" else "Run rest check")
                }
            }
        }
    }
}

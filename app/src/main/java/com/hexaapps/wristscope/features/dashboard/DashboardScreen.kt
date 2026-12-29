package com.hexaapps.wristscope.features.dashboard

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.Text
import com.hexaapps.wristscope.R
import com.hexaapps.wristscope.core.design.Dial
import com.hexaapps.wristscope.core.design.ListScreen
import com.hexaapps.wristscope.core.design.LocalInstrumentColors
import com.hexaapps.wristscope.core.design.StatusDot
import com.hexaapps.wristscope.core.design.statusColor
import com.hexaapps.wristscope.core.design.statusLabel
import com.hexaapps.wristscope.core.utilities.Format
import com.hexaapps.wristscope.domain.calculations.GaugeScale
import com.hexaapps.wristscope.domain.models.AppSettings
import com.hexaapps.wristscope.domain.models.AppearanceMode
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.SessionPhase
import com.hexaapps.wristscope.features.noise.soundDialStyle
import com.hexaapps.wristscope.features.speedometer.speedDialStyle
import com.hexaapps.wristscope.features.vibration.vibrationDialStyle
import com.hexaapps.wristscope.services.monitoring.soundScale

@Composable
fun DashboardScreen(
    modules: List<ModuleState>,
    settings: AppSettings,
    onOpen: (InstrumentType) -> Unit,
    onToggleAppearance: () -> Unit,
    onHistory: () -> Unit,
    onSettings: () -> Unit,
) = ListScreen {
    val active = modules.count { it.phase != SessionPhase.IDLE }
    item {
        ListHeader {
            Text(
                if (active == 0) "WristScope" else "$active measuring",
                color = if (active == 0) LocalInstrumentColors.current.text else LocalInstrumentColors.current.normal,
            )
        }
    }
    modules.forEach { module ->
        item(key = module.type.name) {
            if (settings.appearance == AppearanceMode.ANALOG) AnalogModule(module, settings) { onOpen(module.type) }
            else DigitalModule(module) { onOpen(module.type) }
        }
    }
    item {
        Button(
            onClick = onToggleAppearance,
            modifier = Modifier.fillMaxWidth(),
            colors = ButtonDefaults.outlinedButtonColors(),
            border = ButtonDefaults.outlinedButtonBorder(enabled = true),
            secondaryLabel = { Text("Tap to switch") },
        ) { Text(if (settings.appearance == AppearanceMode.ANALOG) "Analog display" else "Digital display") }
    }
    item {
        Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)) {
            FilledTonalIconButton(onClick = onHistory, modifier = Modifier.size(52.dp)) {
                Icon(painterResource(R.drawable.ic_history), "Measurement history", Modifier.size(24.dp))
            }
            FilledTonalIconButton(onClick = onSettings, modifier = Modifier.size(52.dp)) {
                Icon(painterResource(R.drawable.ic_settings), "Settings", Modifier.size(24.dp))
            }
        }
    }
}

/** A miniature of the real instrument; its needle moves only for a live session. */
@Composable
private fun AnalogModule(module: ModuleState, settings: AppSettings, onClick: () -> Unit) {
    val (scale, style) = when (module.type) {
        InstrumentType.SOUND -> GaugeScale.sound(settings.soundScale()) to soundDialStyle()
        InstrumentType.SPEED -> GaugeScale.speed(settings.speedRange, settings.speedUnit) to speedDialStyle()
        InstrumentType.VIBRATION ->
            GaugeScale.vibration(settings.vibrationSensitivity, settings.accelerationUnit) to vibrationDialStyle()
    }
    Button(
        onClick = onClick,
        modifier = Modifier.fillMaxWidth(),
        colors = ButtonDefaults.filledTonalButtonColors(),
        icon = {
            Dial(scale, module.gaugeValue, style, "${Format.title(module.type)} gauge", Modifier.size(44.dp), showLabels = false)
        },
        secondaryLabel = {
            Text(module.value, maxLines = 2, style = MaterialTheme.typography.labelSmall.copy(fontFeatureSettings = "tnum"))
        },
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            StatusDot(module.status, 7.dp)
            Text(shortTitle(module.type), maxLines = 1)
        }
    }
}

@Composable
private fun DigitalModule(module: ModuleState, onClick: () -> Unit) {
    val colors = LocalInstrumentColors.current
    Button(onClick = onClick, modifier = Modifier.fillMaxWidth(), colors = ButtonDefaults.filledTonalButtonColors()) {
        Column(Modifier.fillMaxWidth().padding(vertical = 2.dp)) {
            Row(Modifier.fillMaxWidth(), Arrangement.SpaceBetween) {
                Text(shortTitle(module.type).uppercase(), style = MaterialTheme.typography.labelSmall, color = colors.muted)
                Text(
                    statusLabel(module.status, module.phase),
                    style = MaterialTheme.typography.labelSmall, color = statusColor(module.status),
                )
            }
            Text(
                module.value,
                maxLines = 1,
                style = MaterialTheme.typography.numeralExtraSmall.copy(
                    fontSize = 20.sp, fontWeight = FontWeight.Medium, fontFeatureSettings = "tnum",
                ),
                color = if (module.phase == SessionPhase.IDLE) colors.muted else colors.text,
            )
        }
    }
}

private fun shortTitle(type: InstrumentType) = when (type) {
    InstrumentType.SOUND -> "Sound"
    InstrumentType.SPEED -> "Speed"
    InstrumentType.VIBRATION -> "Vibration"
}

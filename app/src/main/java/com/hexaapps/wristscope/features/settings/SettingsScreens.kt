package com.hexaapps.wristscope.features.settings

import android.Manifest
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.RadioButton
import androidx.wear.compose.material3.SwitchButton
import androidx.wear.compose.material3.Text
import com.hexaapps.wristscope.core.design.BodyText
import com.hexaapps.wristscope.core.design.ListScreen
import com.hexaapps.wristscope.core.design.StatRow
import com.hexaapps.wristscope.core.permissions.Permissions
import com.hexaapps.wristscope.core.utilities.Format
import com.hexaapps.wristscope.domain.models.AppSettings

@Composable
fun SettingsScreen(
    sections: List<SettingsSection>,
    onSection: (SettingsSection) -> Unit,
    onCalibration: () -> Unit,
    onAbout: () -> Unit,
) = ListScreen {
    item { ListHeader { Text("Settings") } }
    sections.forEach { section -> item { NavigationButton(section.title) { onSection(section) } } }
    item { NavigationButton("Calibration", onClick = onCalibration) }
    item { NavigationButton("About and limits", onClick = onAbout) }
}

@Composable
private fun NavigationButton(label: String, value: String? = null, onClick: () -> Unit) = Button(
    onClick = onClick,
    modifier = Modifier.fillMaxWidth(),
    colors = ButtonDefaults.filledTonalButtonColors(),
    secondaryLabel = value?.let { { Text(it) } },
) { Text(label) }

@Composable
fun SettingsSectionScreen(
    section: SettingsSection,
    settings: AppSettings,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onChoice: (Int) -> Unit,
    onCalibration: () -> Unit,
) {
    val context = LocalContext.current
    ListScreen {
        item { ListHeader { Text(section.title) } }
        if (section == SettingsSection.NOISE) {
            item {
                StatRow("Microphone", if (Permissions.granted(context, Manifest.permission.RECORD_AUDIO)) "Allowed" else "Not allowed")
            }
            item {
                NavigationButton(
                    "Calibration",
                    settings.soundCalibration?.let { "Offset ${Format.number(it.offsetDb, 1)} dB" } ?: "Not calibrated",
                    onCalibration,
                )
            }
        }
        SettingsCatalog.items(section).forEachIndexed { index, setting ->
            item {
                when (setting) {
                    is SettingItem.Toggle -> SwitchButton(
                        checked = setting.get(settings),
                        onCheckedChange = { checked -> onUpdate { setting.set(it, checked) } },
                        modifier = Modifier.fillMaxWidth(),
                    ) { Text(setting.label) }
                    is SettingItem.Choice<*> -> NavigationButton(setting.label, setting.currentText(settings)) { onChoice(index) }
                }
            }
        }
        if (section != SettingsSection.GENERAL) item { BodyText("Sampling and filter changes apply from the next session.") }
    }
}

@Composable
fun SettingChoiceScreen(
    choice: SettingItem.Choice<*>,
    settings: AppSettings,
    onUpdate: ((AppSettings) -> AppSettings) -> Unit,
    onDone: () -> Unit,
) = ListScreen {
    item { ListHeader { Text(choice.label) } }
    val selected = choice.selectedIndex(settings)
    val details = choice.optionDetails()
    choice.optionTexts().forEachIndexed { index, text ->
        item {
            RadioButton(
                selected = index == selected,
                onSelect = {
                    onUpdate { choice.select(it, index) }
                    onDone()
                },
                modifier = Modifier.fillMaxWidth(),
                secondaryLabel = details[index]?.let { { Text(it) } },
            ) { Text(text) }
        }
    }
}

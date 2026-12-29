package com.hexaapps.wristscope.features.about

import androidx.compose.runtime.Composable
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.Text
import com.hexaapps.wristscope.BuildConfig
import com.hexaapps.wristscope.core.design.BodyText
import com.hexaapps.wristscope.core.design.ListScreen
import com.hexaapps.wristscope.core.design.SectionLabel

@Composable
fun AboutScreen() = ListScreen {
    item { ListHeader { Text("About and limits") } }
    item { BodyText("WristScope ${BuildConfig.VERSION_NAME}") }
    listOf(
        "Not a certified instrument" to
            "Use readings for guidance only. Do not rely on them for safety, legal or occupational health decisions.",
        "Sound" to "Watch microphones are built for speech and often clip or compress loud sound. Until you calibrate, levels are " +
            "estimates that can be off by 10 dB or more. Dose and TWA are always estimates.",
        "Speed" to "Speed comes from location fixes. Buildings, tunnels and tree cover weaken it. No speed is shown when the last fix is old.",
        "Vibration" to "The watch measures your wrist, not the machine. Frequencies above a little under half the sampling rate cannot be seen.",
        "Privacy" to "Audio is never recorded. Nothing is sent from the watch. Sessions stay here until you delete or export them.",
    ).forEach { (title, body) ->
        item { SectionLabel(title) }
        item { BodyText(body) }
    }
}

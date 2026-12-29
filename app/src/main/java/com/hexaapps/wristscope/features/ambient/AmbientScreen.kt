package com.hexaapps.wristscope.features.ambient

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.material3.Text

data class AmbientLine(val label: String, val value: String)

/** Snapshot shown while the watch dozes. Replaced about once a minute, never animated. */
data class AmbientSnapshot(val time: String, val lines: List<AmbientLine>, val tick: Int = 0)

@Composable
fun AmbientScreen(snapshot: AmbientSnapshot) {
    // Moving a few pixels each minute protects OLED panels from burn-in.
    val shift = ((snapshot.tick % 5) - 2) * 2
    Column(
        Modifier.fillMaxSize().background(Color.Black).offset(shift.dp, (-shift).dp),
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(snapshot.time, color = Color.LightGray, fontSize = 30.sp, fontWeight = FontWeight.Light)
        snapshot.lines.forEach { line ->
            Text(line.label, color = Color.Gray, fontSize = 11.sp, textAlign = TextAlign.Center)
            Text(line.value, color = Color.LightGray, fontSize = 17.sp, fontWeight = FontWeight.Normal)
        }
    }
}

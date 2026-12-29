package com.hexaapps.wristscope.ui

import android.app.Application
import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.wear.compose.material3.AppScaffold
import com.hexaapps.wristscope.core.design.WristScopeTheme
import com.hexaapps.wristscope.domain.models.AppSettings
import com.hexaapps.wristscope.domain.models.AppearanceMode
import com.hexaapps.wristscope.domain.models.HistoryPoint
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.MonitorState
import com.hexaapps.wristscope.domain.models.MotionContext
import com.hexaapps.wristscope.domain.models.SensorStatus
import com.hexaapps.wristscope.domain.models.SessionPhase
import com.hexaapps.wristscope.domain.models.SoundCalibration
import com.hexaapps.wristscope.domain.models.SoundReading
import com.hexaapps.wristscope.domain.models.SoundScale
import com.hexaapps.wristscope.domain.models.Spectrum
import com.hexaapps.wristscope.domain.models.SpeedReading
import com.hexaapps.wristscope.domain.models.VibrationReading
import com.hexaapps.wristscope.features.ambient.AmbientLine
import com.hexaapps.wristscope.features.ambient.AmbientScreen
import com.hexaapps.wristscope.features.ambient.AmbientSnapshot
import com.hexaapps.wristscope.features.dashboard.DashboardScreen
import com.hexaapps.wristscope.features.dashboard.ModuleState
import com.hexaapps.wristscope.features.instrument.InstrumentActions
import com.hexaapps.wristscope.features.noise.SoundScreen
import com.hexaapps.wristscope.features.speedometer.SpeedScreen
import com.hexaapps.wristscope.features.vibration.VibrationScreen
import java.io.File
import java.util.Locale
import kotlin.math.sin
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config

private const val SMALL_ROUND = "w192dp-h192dp-small-notlong-round-watch-xhdpi-keyshidden-nonav"
private const val SQUARE = "w180dp-h180dp-small-notlong-notround-watch-xhdpi-keyshidden-nonav"
private const val LARGE_ROUND = "w240dp-h240dp-small-notlong-round-watch-xhdpi-keyshidden-nonav"

/** Renders screens with fixed states. Images land in build/screens for visual review. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = SMALL_ROUND)
class ScreensTest {
    @get:Rule val compose = createComposeRule()

    @Before fun locale() = Locale.setDefault(Locale.US)

    private val history = List(60) { HistoryPoint(it * 1000L, 68f + 8 * sin(it / 5f), 80f) }
    private val sound = MonitorState(
        SessionPhase.RUNNING, SensorStatus.MEASURING, 754_000,
        SoundReading(74.6, 41.2, 91.3, 72.4, 104.0, 12.5, 71.0, scale = SoundScale.CALIBRATED), history,
    )
    private val speed = MonitorState(
        SessionPhase.RUNNING, SensorStatus.MEASURING, 754_000,
        SpeedReading(22.9, 0.4, maximumMps = 27.5, averageMps = 17.2, distanceM = 12_940.0, horizontalAccuracyM = 4.0), history,
    )
    private val vibration = MonitorState(
        SessionPhase.RUNNING, SensorStatus.MEASURING, 754_000,
        VibrationReading(
            1.42, 1.1, 2.9, 6.3, 3.0, 1.2, 0.4, -0.8, 0.6, 0.1, 100.0, List(96) { sin(it / 3f) * 2 },
            Spectrum(List(32) { if (it == 9) 1f else 0.1f }, 45.0, 13.4, 0.8), MotionContext.VIBRATION, true,
        ),
        history,
    )
    private val calibrated = AppSettings(soundCalibration = SoundCalibration(110.0, 0))

    private fun show(content: @Composable () -> Unit) = compose.setContent {
        WristScopeTheme { AppScaffold { Box(Modifier.fillMaxSize().background(Color.Black)) { content() } } }
    }

    private fun save(name: String) {
        compose.waitForIdle()
        val file = File("build/screens/$name.png").apply { parentFile!!.mkdirs() }
        file.outputStream().use { compose.onRoot().captureToImage().asAndroidBitmap().compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test fun `sound shows the same value in both modes`() {
        var settings by mutableStateOf(calibrated)
        show { SoundScreen(sound, settings, InstrumentActions()) }
        compose.onNodeWithText("74.6").assertIsDisplayed()
        save("sound-analog")
        settings = settings.copy(appearance = AppearanceMode.DIGITAL)
        compose.waitForIdle()
        compose.onNodeWithText("74.6").assertIsDisplayed()
        compose.onNodeWithContentDescription("Pause").assertIsDisplayed()
        save("sound-digital")
    }

    @Test fun `speed shows the same value in both modes`() {
        var settings by mutableStateOf(AppSettings())
        show { SpeedScreen(speed, settings, InstrumentActions()) }
        compose.onNodeWithText("82.4").assertIsDisplayed()
        save("speed-analog")
        settings = settings.copy(appearance = AppearanceMode.DIGITAL)
        compose.waitForIdle()
        compose.onNodeWithText("82.4").assertIsDisplayed()
        save("speed-digital")
    }

    @Test fun `vibration shows the same value in both modes`() {
        var settings by mutableStateOf(AppSettings())
        show { VibrationScreen(vibration, settings, InstrumentActions()) }
        compose.onNodeWithText("1.42").assertIsDisplayed()
        save("vibration-analog")
        settings = settings.copy(appearance = AppearanceMode.DIGITAL)
        compose.waitForIdle()
        compose.onNodeWithText("1.42").assertIsDisplayed()
        save("vibration-digital")
    }

    @Test fun `other screen shapes render`() {
        var content by mutableStateOf(0)
        RuntimeEnvironment.setQualifiers(SQUARE)
        show { if (content == 0) SpeedScreen(speed, AppSettings(), InstrumentActions()) else SoundScreen(sound, calibrated, InstrumentActions()) }
        compose.onNodeWithText("82.4").assertIsDisplayed()
        save("square-speed-analog")
        content = 1
        compose.waitForIdle()
        save("square-sound-analog")
    }

    @Test @Config(qualifiers = LARGE_ROUND)
    fun `large round screen renders`() {
        show { VibrationScreen(vibration, AppSettings(), InstrumentActions()) }
        compose.onNodeWithText("1.42").assertIsDisplayed()
        save("large-vibration-analog")
    }

    @Test fun `uncalibrated sound is labelled and has no decimals`() {
        show { SoundScreen(sound.copy(reading = sound.reading.copy(scale = SoundScale.ESTIMATED)), AppSettings(), InstrumentActions()) }
        compose.onNodeWithText("75").assertIsDisplayed()
        compose.onNodeWithText("UNCAL EST").assertIsDisplayed()
        save("sound-analog-uncalibrated")
    }

    @Test fun `missing reading shows dashes not zero`() {
        val waiting = MonitorState(SessionPhase.RUNNING, SensorStatus.SIGNAL_LOST, 5_000, SpeedReading(), message = "Searching for satellites")
        show { SpeedScreen(waiting, AppSettings(appearance = AppearanceMode.DIGITAL), InstrumentActions()) }
        compose.onNodeWithText("SPEED  NO SIGNAL").assertIsDisplayed()
        compose.onNodeWithText("0.0").assertDoesNotExist()
        save("speed-digital-no-signal")
    }

    @Test fun `unavailable sensor disables start`() {
        val state = MonitorState(SessionPhase.IDLE, SensorStatus.UNAVAILABLE, 0, VibrationReading(), message = "Not supported on this watch")
        show { VibrationScreen(state, AppSettings(), InstrumentActions()) }
        compose.onNodeWithContentDescription("Start").assertIsNotEnabled()
        compose.onNodeWithText("NO SENSOR").assertIsDisplayed()
    }

    @Test fun `primary control reports taps`() {
        var taps = 0
        show { SoundScreen(MonitorState(SessionPhase.IDLE, SensorStatus.READY, 0, SoundReading()), AppSettings(), InstrumentActions(primary = { taps++ })) }
        compose.onNodeWithContentDescription("Start").performClick()
        assertEquals(1, taps)
        save("sound-analog-idle")
    }

    @Test fun `dashboard in both modes`() {
        var settings by mutableStateOf(AppSettings())
        var opened: InstrumentType? = null
        val modules = listOf(
            ModuleState(InstrumentType.SOUND, SessionPhase.RUNNING, SensorStatus.MEASURING, "74.6 dB(A)", 74.6),
            ModuleState(InstrumentType.SPEED, value = "82.4 km/h max"),
            ModuleState(InstrumentType.VIBRATION, status = SensorStatus.UNAVAILABLE, value = "Not on this watch"),
        )
        show { DashboardScreen(modules, settings, { opened = it }, {}, {}, {}) }
        compose.onNodeWithText("74.6 dB(A)").assertIsDisplayed()
        save("dashboard-analog")
        settings = settings.copy(appearance = AppearanceMode.DIGITAL)
        compose.waitForIdle()
        save("dashboard-digital")
        compose.onNodeWithText("74.6 dB(A)").performClick()
        assertEquals(InstrumentType.SOUND, opened)
    }

    @Test fun `ambient shows static summary`() {
        show { AmbientScreen(AmbientSnapshot("10:09", listOf(AmbientLine("Sound average", "72 dB(A)")))) }
        compose.onNodeWithText("72 dB(A)").assertIsDisplayed()
        save("ambient")
    }
}

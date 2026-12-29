package com.hexaapps.wristscope

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.wear.ambient.AmbientLifecycleObserver
import com.hexaapps.wristscope.core.design.WristScopeTheme
import com.hexaapps.wristscope.core.navigation.WristScopeNavigation
import com.hexaapps.wristscope.core.utilities.Format
import com.hexaapps.wristscope.core.utilities.LocalAmbient
import com.hexaapps.wristscope.domain.models.AppSettings
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.SessionPhase
import com.hexaapps.wristscope.features.ambient.AmbientLine
import com.hexaapps.wristscope.features.ambient.AmbientScreen
import com.hexaapps.wristscope.features.ambient.AmbientSnapshot
import java.util.Date
import kotlinx.coroutines.flow.MutableStateFlow

class MainActivity : ComponentActivity() {
    private val container by lazy { (application as WristScopeApp).container }
    private val requested = MutableStateFlow<InstrumentType?>(null)

    /** Non-null while the watch is in ambient mode. */
    private val ambient = MutableStateFlow<AmbientSnapshot?>(null)
    private var started = false

    private val ambientCallback = object : AmbientLifecycleObserver.AmbientLifecycleCallback {
        override fun onEnterAmbient(ambientDetails: AmbientLifecycleObserver.AmbientDetails) {
            ambient.value = snapshot(0)
            updateInteractive()
        }

        override fun onUpdateAmbient() {
            ambient.value = snapshot((ambient.value?.tick ?: 0) + 1)
        }

        override fun onExitAmbient() {
            ambient.value = null
            updateInteractive()
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        val splash = installSplashScreen()
        super.onCreate(savedInstanceState)
        splash.setKeepOnScreenCondition { container.settings.loaded.value == null }
        lifecycle.addObserver(AmbientLifecycleObserver(this, ambientCallback))
        // A recreated activity restores its own back stack; the launch request was already handled.
        if (savedInstanceState == null) readRequest(intent)

        setContent {
            val settings by container.settings.loaded.collectAsStateWithLifecycle()
            val snapshot by ambient.collectAsStateWithLifecycle()
            val target by requested.collectAsStateWithLifecycle()
            val current = settings ?: return@setContent
            WristScopeTheme(current.accent) {
                CompositionLocalProvider(LocalAmbient provides (snapshot != null)) {
                    // The regular screens stay composed but frozen so nothing is lost on wake.
                    Box {
                        WristScopeNavigation(container, current, target, onRequestHandled = { requested.value = null })
                        snapshot?.let { AmbientScreen(it) }
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        readRequest(intent)
    }

    override fun onStart() {
        super.onStart()
        started = true
        updateInteractive()
    }

    override fun onStop() {
        started = false
        updateInteractive()
        super.onStop()
    }

    private fun updateInteractive() = container.display.setInteractive(started && ambient.value == null)

    private fun readRequest(intent: Intent) {
        val name = intent.getStringExtra(EXTRA_INSTRUMENT) ?: return
        requested.value = InstrumentType.entries.firstOrNull { it.name == name }
    }

    private fun snapshot(tick: Int): AmbientSnapshot {
        val settings = container.settings.loaded.value ?: AppSettings()
        val sound = container.sound.state.value
        val speed = container.speed.state.value
        val vibration = container.vibration.state.value
        fun label(name: String, phase: SessionPhase) = if (phase == SessionPhase.PAUSED) "$name, paused" else name
        // Averages and totals stay true for the minute this is on screen; live values would not.
        val lines = buildList {
            if (sound.phase != SessionPhase.IDLE) {
                val r = sound.reading
                add(AmbientLine(label("Sound average", sound.phase), "${Format.level(r.equivalent, r.scale)} ${Format.levelUnit(r)}"))
            }
            if (speed.phase != SessionPhase.IDLE) {
                add(AmbientLine(label("Distance", speed.phase), Format.distance(speed.reading.distanceM, settings.speedUnit)))
            }
            if (vibration.phase != SessionPhase.IDLE) {
                val unit = settings.accelerationUnit
                add(
                    AmbientLine(
                        label("Vibration RMS", vibration.phase),
                        "${Format.acceleration(vibration.reading.sessionRms, unit)} ${unit.label}",
                    ),
                )
            }
        }
        return AmbientSnapshot(DateFormat.getTimeFormat(this).format(Date()), lines, tick)
    }

    companion object {
        const val EXTRA_INSTRUMENT = "instrument"

        fun intent(context: Context, type: InstrumentType?): Intent =
            Intent(context, MainActivity::class.java).apply { type?.let { putExtra(EXTRA_INSTRUMENT, it.name) } }
    }
}

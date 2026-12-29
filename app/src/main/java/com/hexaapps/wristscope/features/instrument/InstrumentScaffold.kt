package com.hexaapps.wristscope.features.instrument

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.Crossfade
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.LocalWindowInfo
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.TransformingLazyColumnScope
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.FilledTonalIconButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.Text
import com.hexaapps.wristscope.R
import com.hexaapps.wristscope.core.design.BodyText
import com.hexaapps.wristscope.core.design.Face
import com.hexaapps.wristscope.core.design.LocalInstrumentColors
import com.hexaapps.wristscope.core.design.PrimaryControl
import com.hexaapps.wristscope.core.permissions.Permissions
import com.hexaapps.wristscope.core.utilities.collectWhileVisible
import com.hexaapps.wristscope.domain.models.AppSettings
import com.hexaapps.wristscope.domain.models.AppearanceMode
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.MonitorState
import com.hexaapps.wristscope.domain.models.SensorStatus
import com.hexaapps.wristscope.domain.models.SessionPhase

/** Connects an instrument to its monitor: permissions, navigation after stopping, screen timeout. */
@Composable
fun <R : Any> InstrumentRoute(
    type: InstrumentType,
    viewModel: InstrumentViewModel<R>,
    settings: AppSettings,
    onFinished: (Long) -> Unit,
    content: @Composable (MonitorState<R>, InstrumentActions) -> Unit,
) {
    val context = LocalContext.current
    val state by viewModel.state.collectWhileVisible()
    var denied by rememberSaveable { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        denied = !Permissions.canMeasure(context, type)
        if (!denied) viewModel.primary()
    }
    LaunchedEffect(viewModel) { viewModel.finished.collect(onFinished) }

    val view = LocalView.current
    val keepOn = settings.keepScreenOn && state.phase == SessionPhase.RUNNING
    DisposableEffect(keepOn) {
        view.keepScreenOn = keepOn
        onDispose { view.keepScreenOn = false }
    }

    val allowed = Permissions.canMeasure(context, type)
    val shown = when {
        !viewModel.sensorAvailable -> state.copy(status = SensorStatus.UNAVAILABLE, message = "Not supported on this watch")
        state.phase == SessionPhase.IDLE && denied && !allowed -> state.copy(status = SensorStatus.PERMISSION_REQUIRED)
        else -> state
    }
    content(
        shown,
        InstrumentActions(
            primary = {
                val complete = Permissions.request(type).all { Permissions.granted(context, it) }
                // A refused optional permission returns straight away and the session still starts.
                if (state.phase == SessionPhase.RUNNING || complete) viewModel.primary()
                else launcher.launch(Permissions.request(type))
            },
            stop = viewModel::stop,
            reset = viewModel::reset,
            openAppSettings = { context.startActivity(Permissions.appSettingsIntent(context)) },
        ),
    )
}

class InstrumentActions(
    val primary: () -> Unit = {},
    val stop: () -> Unit = {},
    val reset: () -> Unit = {},
    val openAppSettings: () -> Unit = {},
)

/**
 * Shared instrument page: a full-screen face with the main control, and details below it.
 * Swapping [appearance] only swaps the face; state and history are untouched.
 */
@Composable
fun <R> InstrumentScaffold(
    type: InstrumentType,
    state: MonitorState<R>,
    appearance: AppearanceMode,
    actions: InstrumentActions,
    analog: @Composable BoxScope.(Dp) -> Unit,
    digital: @Composable BoxScope.(Dp) -> Unit,
    details: TransformingLazyColumnScope.() -> Unit,
) {
    val listState = rememberTransformingLazyColumnState()
    val screenHeight = with(LocalDensity.current) { LocalWindowInfo.current.containerSize.height.toDp() }
    ScreenScaffold(scrollState = listState, contentPadding = PaddingValues(bottom = 44.dp), timeText = {}) { padding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = padding,
            modifier = Modifier.fillMaxSize(),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            item(key = "face") {
                Box(Modifier.fillMaxWidth().height(screenHeight)) {
                    Crossfade(appearance, label = "appearance") { mode ->
                        Face { unit -> if (mode == AppearanceMode.ANALOG) analog(unit) else digital(unit) }
                    }
                    PrimaryControl(
                        state.phase,
                        enabled = state.status != SensorStatus.UNAVAILABLE,
                        onClick = actions.primary,
                        modifier = Modifier.align(Alignment.BottomCenter).padding(bottom = 1.dp),
                    )
                }
            }
            if (state.phase != SessionPhase.IDLE) item(key = "controls") { SessionControls(actions) }
            if (state.status == SensorStatus.PERMISSION_REQUIRED) {
                item(key = "permission") { BodyText(Permissions.deniedExplanation(type)) }
                item(key = "open-settings") {
                    Button(onClick = actions.openAppSettings, modifier = Modifier.fillMaxWidth().padding(horizontal = 14.dp)) {
                        Text("Open settings")
                    }
                }
            }
            state.message?.let { message ->
                item(key = "message") { BodyText(message, color = LocalInstrumentColors.current.warning) }
            }
            details()
        }
    }
}

@Composable
private fun SessionControls(actions: InstrumentActions) {
    Row(Modifier.fillMaxWidth(), Arrangement.spacedBy(16.dp, Alignment.CenterHorizontally)) {
        FilledTonalIconButton(onClick = actions.reset, modifier = Modifier.size(52.dp)) {
            Icon(painterResource(R.drawable.ic_reset), "Reset measurement", Modifier.size(24.dp))
        }
        FilledTonalIconButton(onClick = actions.stop, modifier = Modifier.size(52.dp)) {
            Icon(
                painterResource(R.drawable.ic_stop), "Stop and save", Modifier.size(28.dp),
                tint = LocalInstrumentColors.current.critical,
            )
        }
    }
}

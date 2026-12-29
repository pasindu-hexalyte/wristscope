package com.hexaapps.wristscope.core.navigation

import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import androidx.navigation.NavHostController
import androidx.wear.compose.material3.AppScaffold
import androidx.wear.compose.navigation.SwipeDismissableNavHost
import androidx.wear.compose.navigation.composable
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.hexaapps.wristscope.AppContainer
import com.hexaapps.wristscope.core.utilities.collectWhileVisible
import com.hexaapps.wristscope.domain.models.AppSettings
import com.hexaapps.wristscope.domain.models.AppearanceMode
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.features.about.AboutScreen
import com.hexaapps.wristscope.features.calibration.CalibrationScreen
import com.hexaapps.wristscope.features.calibration.CalibrationViewModel
import com.hexaapps.wristscope.features.dashboard.DashboardScreen
import com.hexaapps.wristscope.features.dashboard.DashboardViewModel
import com.hexaapps.wristscope.features.history.HistoryScreen
import com.hexaapps.wristscope.features.history.HistoryViewModel
import com.hexaapps.wristscope.features.history.SummaryScreen
import com.hexaapps.wristscope.features.history.SummaryViewModel
import com.hexaapps.wristscope.features.instrument.InstrumentRoute
import com.hexaapps.wristscope.features.instrument.InstrumentViewModel
import com.hexaapps.wristscope.features.noise.SoundScreen
import com.hexaapps.wristscope.features.settings.SettingChoiceScreen
import com.hexaapps.wristscope.features.settings.SettingItem
import com.hexaapps.wristscope.features.settings.SettingsCatalog
import com.hexaapps.wristscope.features.settings.SettingsScreen
import com.hexaapps.wristscope.features.settings.SettingsSection
import com.hexaapps.wristscope.features.settings.SettingsSectionScreen
import com.hexaapps.wristscope.features.speedometer.SpeedScreen
import com.hexaapps.wristscope.features.vibration.VibrationScreen
import com.hexaapps.wristscope.services.monitoring.InstrumentMonitor
import kotlinx.coroutines.launch

object Routes {
    const val DASHBOARD = "dashboard"
    const val HISTORY = "history"
    const val SETTINGS = "settings"
    const val CALIBRATION = "calibration"
    const val ABOUT = "about"
    fun instrument(type: InstrumentType) = "instrument/${type.name}"
    fun summary(id: Long) = "summary/$id"
    fun section(section: SettingsSection) = "settings/${section.name}"
    fun choice(section: SettingsSection, index: Int) = "settings/${section.name}/$index"
}

@Composable
private inline fun <reified VM : ViewModel> screenModel(crossinline create: () -> VM): VM =
    viewModel(factory = viewModelFactory { initializer { create() } })

@Composable
fun WristScopeNavigation(
    container: AppContainer,
    settings: AppSettings,
    /** Instrument requested by a tile or notification. */
    requested: InstrumentType? = null,
    onRequestHandled: () -> Unit = {},
    navController: NavHostController = rememberSwipeDismissableNavController(),
) {
    val scope = rememberCoroutineScope()
    val update: ((AppSettings) -> AppSettings) -> Unit = { change -> scope.launch { container.settings.update(change) } }

    LaunchedEffect(requested) {
        requested?.let {
            navController.navigate(Routes.instrument(it)) {
                popUpTo(Routes.DASHBOARD)
                launchSingleTop = true
            }
            onRequestHandled()
        }
    }

    AppScaffold {
        SwipeDismissableNavHost(navController, startDestination = Routes.DASHBOARD) {
            composable(Routes.DASHBOARD) {
                val model = screenModel {
                    DashboardViewModel(container.sound, container.speed, container.vibration, container.settings, container.sessions)
                }
                val modules by model.modules.collectWhileVisible()
                DashboardScreen(
                    modules, settings,
                    onOpen = { navController.navigate(Routes.instrument(it)) },
                    onToggleAppearance = {
                        container.haptics.confirm()
                        update {
                            it.copy(appearance = if (it.appearance == AppearanceMode.ANALOG) AppearanceMode.DIGITAL else AppearanceMode.ANALOG)
                        }
                    },
                    onHistory = { navController.navigate(Routes.HISTORY) },
                    onSettings = { navController.navigate(Routes.SETTINGS) },
                )
            }
            // One route per instrument keeps each view model typed to its own reading.
            composable(Routes.instrument(InstrumentType.SOUND)) {
                InstrumentRoute(InstrumentType.SOUND, instrumentModel(container, container.sound), settings, navController::openSummary) { state, actions ->
                    SoundScreen(state, settings, actions)
                }
            }
            composable(Routes.instrument(InstrumentType.SPEED)) {
                InstrumentRoute(InstrumentType.SPEED, instrumentModel(container, container.speed), settings, navController::openSummary) { state, actions ->
                    SpeedScreen(state, settings, actions)
                }
            }
            composable(Routes.instrument(InstrumentType.VIBRATION)) {
                InstrumentRoute(InstrumentType.VIBRATION, instrumentModel(container, container.vibration), settings, navController::openSummary) { state, actions ->
                    VibrationScreen(state, settings, actions)
                }
            }
            composable(Routes.HISTORY) {
                val model = screenModel {
                    HistoryViewModel(container.sessions) { container.monitors.map { it.activeSessionId }.toSet() }
                }
                val state by model.state.collectWhileVisible()
                HistoryScreen(state, settings, model::nextFilter) { navController.navigate(Routes.summary(it)) }
            }
            composable("summary/{id}") { entry ->
                val id = entry.arguments?.getString("id")?.toLongOrNull() ?: 0
                val model = screenModel { SummaryViewModel(id, container.sessions, container.exports) }
                val state by model.state.collectWhileVisible()
                SummaryScreen(state, settings, model::export, model::delete) { navController.popBackStack() }
            }
            composable(Routes.SETTINGS) {
                SettingsScreen(
                    availableSections(container),
                    onSection = { navController.navigate(Routes.section(it)) },
                    onCalibration = { navController.navigate(Routes.CALIBRATION) },
                    onAbout = { navController.navigate(Routes.ABOUT) },
                )
            }
            composable("settings/{section}") { entry ->
                val section = SettingsSection.valueOf(entry.arguments?.getString("section")!!)
                SettingsSectionScreen(
                    section, settings, update,
                    onChoice = { navController.navigate(Routes.choice(section, it)) },
                    onCalibration = { navController.navigate(Routes.CALIBRATION) },
                )
            }
            composable("settings/{section}/{index}") { entry ->
                val section = SettingsSection.valueOf(entry.arguments?.getString("section")!!)
                val choice = SettingsCatalog.items(section)[entry.arguments?.getString("index")!!.toInt()]
                SettingChoiceScreen(choice as SettingItem.Choice<*>, settings, update) { navController.popBackStack() }
            }
            composable(Routes.CALIBRATION) {
                val model = screenModel {
                    CalibrationViewModel(container.audioSource, container.motionSource, container.sound, container.vibration, container.settings)
                }
                val state by model.state.collectWhileVisible()
                CalibrationScreen(model, state, settings)
            }
            composable(Routes.ABOUT) { AboutScreen() }
        }
    }
}

@Composable
private fun <R : Any> instrumentModel(container: AppContainer, monitor: InstrumentMonitor<R>): InstrumentViewModel<R> =
    screenModel { InstrumentViewModel(monitor, container.haptics) { container.startSession(monitor.type) } }

private fun NavHostController.openSummary(id: Long) = navigate(Routes.summary(id)) { popUpTo(Routes.DASHBOARD) }

/** Hides settings for sensors this watch does not have. */
private fun availableSections(container: AppContainer) = SettingsSection.entries.filter {
    when (it) {
        SettingsSection.NOISE -> container.sound.isSensorAvailable
        SettingsSection.SPEED -> container.speed.isSensorAvailable
        SettingsSection.VIBRATION -> container.vibration.isSensorAvailable
        SettingsSection.GENERAL, SettingsSection.BATTERY -> true
    }
}

package com.hexaapps.wristscope.ui

import android.Manifest
import android.app.Application
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.navigation.NavHostController
import androidx.test.core.app.ApplicationProvider
import androidx.wear.compose.navigation.rememberSwipeDismissableNavController
import com.hexaapps.wristscope.AppContainer
import com.hexaapps.wristscope.core.design.WristScopeTheme
import com.hexaapps.wristscope.core.navigation.Routes
import com.hexaapps.wristscope.core.navigation.WristScopeNavigation
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.SessionPhase
import com.hexaapps.wristscope.features.settings.SettingItem
import com.hexaapps.wristscope.features.settings.SettingsCatalog
import com.hexaapps.wristscope.features.settings.SettingsSection
import com.hexaapps.wristscope.monitoring.FakeAudio
import com.hexaapps.wristscope.monitoring.FakeLocation
import com.hexaapps.wristscope.monitoring.FakeMotion
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class, qualifiers = "w192dp-h192dp-small-notlong-round-watch-xhdpi-keyshidden-nonav")
class NavigationTest {
    @get:Rule val compose = createComposeRule()
    private lateinit var container: AppContainer
    private lateinit var nav: NavHostController

    @Before fun launch() {
        val app = ApplicationProvider.getApplicationContext<Application>()
        container = AppContainer(app, FakeAudio(), FakeLocation(), FakeMotion(isAvailable = false))
        compose.setContent {
            val settings by container.settings.loaded.collectAsState()
            nav = rememberSwipeDismissableNavController()
            settings?.let { WristScopeTheme { WristScopeNavigation(container, it, navController = nav) } }
        }
        compose.waitUntil(10_000) { container.settings.loaded.value != null }
        compose.waitForIdle()
    }

    private fun go(route: String) {
        compose.runOnUiThread { nav.navigate(route) }
        compose.waitForIdle()
    }

    @Test fun `every screen opens`() {
        val choices = SettingsSection.entries.map { section ->
            Routes.choice(section, SettingsCatalog.items(section).indexOfFirst { it is SettingItem.Choice<*> })
        }
        val routes = InstrumentType.entries.map(Routes::instrument) + SettingsSection.entries.map(Routes::section) + choices +
            listOf(Routes.HISTORY, Routes.SETTINGS, Routes.CALIBRATION, Routes.ABOUT, Routes.summary(1))
        routes.forEach { go(it) }
        assertEquals("summary/{id}", nav.currentDestination?.route)
    }

    @Test fun `dashboard opens an instrument`() {
        compose.onNodeWithText("Sound").performClick()
        compose.waitForIdle()
        assertEquals(Routes.instrument(InstrumentType.SOUND), nav.currentDestination?.route)
        compose.onNodeWithContentDescription("Start").assertIsDisplayed()
    }

    @Test fun `missing sensor is identified and its settings are hidden`() {
        go(Routes.instrument(InstrumentType.VIBRATION))
        compose.onNodeWithText("NO SENSOR").assertIsDisplayed()
        go(Routes.SETTINGS)
        compose.onNodeWithText("Vibration").assertDoesNotExist()
    }

    @Test fun `starting without permission asks instead of measuring`() {
        shadowOf(ApplicationProvider.getApplicationContext<Application>()).denyPermissions(Manifest.permission.RECORD_AUDIO)
        go(Routes.instrument(InstrumentType.SOUND))
        compose.onNodeWithContentDescription("Start").performClick()
        compose.waitForIdle()
        assertEquals(SessionPhase.IDLE, container.sound.state.value.phase)
        assertEquals(0, (container.audioSource as FakeAudio).opened.get())
    }
}

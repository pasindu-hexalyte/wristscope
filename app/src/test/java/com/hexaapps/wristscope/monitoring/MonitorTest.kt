package com.hexaapps.wristscope.monitoring

import android.app.Application
import android.content.Context
import androidx.datastore.preferences.core.PreferenceDataStoreFactory
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.hexaapps.wristscope.core.utilities.Clock
import com.hexaapps.wristscope.core.utilities.DisplayState
import com.hexaapps.wristscope.data.database.WristScopeDatabase
import com.hexaapps.wristscope.data.preferences.SettingsRepository
import com.hexaapps.wristscope.data.repositories.SessionRepository
import com.hexaapps.wristscope.domain.models.AppearanceMode
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.MetricKey
import com.hexaapps.wristscope.domain.models.MonitorState
import com.hexaapps.wristscope.domain.models.SensorStatus
import com.hexaapps.wristscope.domain.models.SessionPhase
import com.hexaapps.wristscope.domain.models.SoundReading
import com.hexaapps.wristscope.services.monitoring.MonitorEnvironment
import com.hexaapps.wristscope.services.monitoring.SoundMonitor
import com.hexaapps.wristscope.services.monitoring.SpeedMonitor
import com.hexaapps.wristscope.services.monitoring.VibrationMonitor
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

/** Session behaviour on real dispatchers with a real database and settings file. */
@RunWith(RobolectricTestRunner::class)
@Config(application = Application::class)
class MonitorTest {
    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Default)
    private val databaseFile = File(context.cacheDir, "test.db")
    private var database = openDatabase()
    private val alerts = CopyOnWriteArrayList<InstrumentType>()
    private val audio = FakeAudio()
    private lateinit var settings: SettingsRepository
    private lateinit var environment: MonitorEnvironment
    private lateinit var sound: SoundMonitor

    /** Robolectric freezes SystemClock, and these tests need time to pass. */
    private val realClock = object : Clock {
        override fun elapsedMs() = System.nanoTime() / 1_000_000
        override fun wallMs() = System.currentTimeMillis()
    }

    private fun openDatabase() =
        Room.databaseBuilder(context, WristScopeDatabase::class.java, databaseFile.path).build()

    @Before fun setUp() {
        settings = SettingsRepository(
            PreferenceDataStoreFactory.create(scope = scope) { File(context.cacheDir, "test.preferences_pb") }, scope,
        )
        environment = MonitorEnvironment(
            scope, Dispatchers.Default, settings, SessionRepository(database.sessions()),
            DisplayState().apply { setInteractive(true) }, realClock, { type, _ -> alerts += type },
        )
        sound = SoundMonitor(environment, audio)
    }

    @After fun tearDown() {
        scope.cancel()
        database.close()
    }

    private suspend fun awaitSound(predicate: (MonitorState<SoundReading>) -> Boolean) =
        withTimeout(10_000) { sound.state.first(predicate) }

    @Test fun `no sensor is touched before start and it is released on stop`() = runBlocking {
        delay(200)
        assertEquals(0, audio.opened.get())
        sound.start()
        awaitSound { it.status == SensorStatus.MEASURING }
        assertEquals(1, audio.open.get())
        sound.pause()
        val paused = awaitSound { it.phase == SessionPhase.PAUSED }
        assertEquals(0, audio.open.get())
        assertNull("a paused reading must not look live", paused.reading.level)
        assertTrue(paused.reading.maximum != null)
        sound.resume()
        awaitSound { it.status == SensorStatus.MEASURING }
        sound.stop()
        awaitSound { it.phase == SessionPhase.IDLE }
        assertEquals(0, audio.open.get())
    }

    @Test fun `switching appearance does not interrupt a session`() = runBlocking {
        sound.start()
        val before = awaitSound { it.reading.level != null }
        settings.update { it.copy(appearance = AppearanceMode.DIGITAL) }
        assertEquals(AppearanceMode.DIGITAL, settings.current().appearance)
        val after = awaitSound { it.elapsedMs > before.elapsedMs + 500 }
        assertEquals(SessionPhase.RUNNING, after.phase)
        assertEquals(before.reading.level!!, after.reading.level!!, 0.5)
        assertEquals("the microphone was never reopened", 1, audio.opened.get())
    }

    @Test fun `a stopped session survives a restart`() = runBlocking {
        sound.start()
        awaitSound { it.reading.equivalent != null && it.elapsedMs > 300 }
        val completed = async(Dispatchers.Default) { sound.completed.first() }
        delay(100)
        sound.stop()
        val id = withTimeout(10_000) { completed.await() }
        database.close()
        database = openDatabase()
        val reopened = SessionRepository(database.sessions())
        val stored = reopened.session(id).first()!!
        assertTrue(stored.completed)
        assertEquals("ESTIMATED", stored.calibration)
        assertTrue(stored.metrics.containsKey(MetricKey.DOSE))
        assertTrue(reopened.points(id).isNotEmpty())
    }

    @Test fun `sensor failure pauses with an error and clears the reading`() = runBlocking {
        sound.start()
        awaitSound { it.reading.level != null }
        audio.failure = "Microphone broke"
        val failed = awaitSound { it.status == SensorStatus.ERROR }
        assertEquals(SessionPhase.PAUSED, failed.phase)
        assertEquals("Microphone broke", failed.message)
        assertNull(failed.reading.level)
        audio.failure = null
        sound.resume()
        awaitSound { it.reading.level != null }
        Unit
    }

    @Test fun `reset clears statistics and keeps measuring`() = runBlocking {
        sound.start()
        awaitSound { it.elapsedMs > 800 && it.reading.level != null }
        sound.reset()
        val state = awaitSound { it.elapsedMs < 500 && it.phase == SessionPhase.RUNNING }
        assertTrue(state.elapsedMs < 500)
        awaitSound { it.reading.level != null }
        Unit
    }

    @Test fun `alert fires once while the level stays high`() = runBlocking {
        settings.update { it.copy(soundAlertDb = 60) }
        sound.start()
        awaitSound { it.alertActive }
        delay(600)
        assertEquals(listOf(InstrumentType.SOUND), alerts.toList())
    }

    @Test fun `speed without a fix stays empty and saves nothing`() = runBlocking {
        val speed = SpeedMonitor(environment, FakeLocation())
        speed.start()
        delay(500)
        assertEquals(SensorStatus.WAITING, speed.state.value.status)
        assertNull(speed.state.value.reading.speedMps)
        speed.stop()
        withTimeout(5_000) { speed.state.first { it.phase == SessionPhase.IDLE } }
        assertTrue(environment.sessions.sessions.first().isEmpty())
    }

    @Test fun `vibration reports level and frequency`() = runBlocking {
        val vibration = VibrationMonitor(environment, FakeMotion())
        vibration.start()
        val state = withTimeout(10_000) { vibration.state.first { it.reading.spectrum?.dominantHz != null } }
        assertEquals(12.0, state.reading.spectrum!!.dominantHz!!, 0.3)
        assertEquals(0.68, state.reading.rms!!, 0.08)
        assertTrue(vibration.isMeasuring)
    }
}

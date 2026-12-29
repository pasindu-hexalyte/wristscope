package com.hexaapps.wristscope.services.monitoring

import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.PowerManager
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import com.hexaapps.wristscope.WristScopeApp
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.domain.models.SessionPhase
import com.hexaapps.wristscope.services.notifications.Notifier
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

/**
 * Keeps the process in the foreground while any instrument has a session. It owns no measurement
 * logic: monitors live in the application container and survive screens coming and going.
 */
class MonitoringService : LifecycleService() {
    private val container by lazy { (application as WristScopeApp).container }
    private var wakeLock: PowerManager.WakeLock? = null
    private var lastStartId = 0

    override fun onCreate() {
        super.onCreate()
        val phases = container.monitors.map { monitor -> monitor.state.map { monitor.type to it.phase } }
        lifecycleScope.launch {
            combine(phases) { it.toMap() }.distinctUntilChanged().collect(::onPhasesChanged)
        }
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        lastStartId = startId
        when (intent?.action) {
            ACTION_START -> {
                val type = InstrumentType.entries.firstOrNull { it.name == intent.getStringExtra(EXTRA_TYPE) }
                if (type != null) startMonitor(type)
            }
            ACTION_STOP_ALL -> container.monitors.forEach { it.stop() }
        }
        stopIfIdle()
        // Android will not let a restarted service reopen the microphone, so do not pretend to.
        return START_NOT_STICKY
    }

    private fun startMonitor(type: InstrumentType) {
        val monitor = container.monitor(type)
        try {
            goForeground(activeTypes() + type)
            monitor.start()
        } catch (e: RuntimeException) {
            // SecurityException or ForegroundServiceStartNotAllowedException, depending on the cause.
            monitor.fail("The system did not allow this measurement to start")
        }
    }

    private fun activeTypes(): Set<InstrumentType> =
        container.monitors.filter { it.state.value.phase != SessionPhase.IDLE }.map { it.type }.toSet()

    private fun onPhasesChanged(phases: Map<InstrumentType, SessionPhase>) {
        val active = phases.filterValues { it != SessionPhase.IDLE }.keys
        updateWakeLock(phases)
        if (active.isEmpty()) stopIfIdle()
        // Narrowing service types can be refused in the background; the current ones stay valid.
        else runCatching { goForeground(active) }
    }

    private fun stopIfIdle() {
        if (activeTypes().isEmpty() && lastStartId != 0) {
            ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
            stopSelf(lastStartId)
        }
    }

    private fun goForeground(types: Set<InstrumentType>) {
        val running = container.monitors.filter { it.type in types }
        val paused = running.isNotEmpty() && running.all { it.state.value.phase == SessionPhase.PAUSED }
        val elapsed = running.maxOfOrNull { it.state.value.elapsedMs } ?: 0
        ServiceCompat.startForeground(
            this,
            Notifier.SESSION_ID,
            container.notifier.ongoing(types.sorted(), paused, elapsed),
            types.fold(0) { acc, type -> acc or serviceType(type) },
        )
    }

    private fun serviceType(type: InstrumentType): Int = when (type) {
        InstrumentType.SOUND -> ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        InstrumentType.SPEED -> ServiceInfo.FOREGROUND_SERVICE_TYPE_LOCATION
        // Motion sensing has no dedicated type before or after API 34; see docs/ARCHITECTURE.md.
        InstrumentType.VIBRATION ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
                ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
            } else 0
    }

    /**
     * Audio and accelerometer samples are lost once the CPU sleeps. Location is delivered by the
     * system and paused sessions have nothing to process, so neither needs the lock.
     */
    @SuppressLint("WakelockTimeout")
    private fun updateWakeLock(phases: Map<InstrumentType, SessionPhase>) {
        val needed = phases[InstrumentType.SOUND] == SessionPhase.RUNNING ||
            phases[InstrumentType.VIBRATION] == SessionPhase.RUNNING
        if (needed && wakeLock == null) {
            wakeLock = getSystemService(PowerManager::class.java)
                .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "WristScope:measurement")
                .apply { acquire() }
        } else if (!needed) releaseWakeLock()
    }

    private fun releaseWakeLock() {
        wakeLock?.takeIf { it.isHeld }?.release()
        wakeLock = null
    }

    override fun onDestroy() {
        releaseWakeLock()
        super.onDestroy()
    }

    companion object {
        private const val ACTION_START = "com.hexaapps.wristscope.START"
        private const val ACTION_STOP_ALL = "com.hexaapps.wristscope.STOP_ALL"
        private const val EXTRA_TYPE = "type"

        /** Must be called while the app is visible, or Android refuses microphone and location access. */
        fun start(context: Context, type: InstrumentType) = ContextCompat.startForegroundService(
            context,
            Intent(context, MonitoringService::class.java).setAction(ACTION_START).putExtra(EXTRA_TYPE, type.name),
        )

        fun stopAllIntent(context: Context): Intent =
            Intent(context, MonitoringService::class.java).setAction(ACTION_STOP_ALL)
    }
}

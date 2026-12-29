package com.hexaapps.wristscope.services.notifications

import android.Manifest
import android.annotation.SuppressLint
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.SystemClock
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.wear.ongoing.OngoingActivity
import androidx.wear.ongoing.Status
import com.hexaapps.wristscope.MainActivity
import com.hexaapps.wristscope.R
import com.hexaapps.wristscope.core.utilities.Format
import com.hexaapps.wristscope.domain.models.InstrumentType
import com.hexaapps.wristscope.services.monitoring.MonitoringService

class Notifier(private val context: Context) {
    private val manager = NotificationManagerCompat.from(context)

    init {
        context.getSystemService(NotificationManager::class.java).createNotificationChannels(
            listOf(
                NotificationChannel(CHANNEL_SESSION, "Active measurement", NotificationManager.IMPORTANCE_LOW),
                NotificationChannel(CHANNEL_ALERT, "Threshold alerts", NotificationManager.IMPORTANCE_HIGH),
                NotificationChannel(CHANNEL_SUMMARY, "Finished sessions", NotificationManager.IMPORTANCE_LOW),
            ),
        )
    }

    /** Session notification plus the watch face indicator. */
    fun ongoing(active: List<InstrumentType>, paused: Boolean, elapsedMs: Long): Notification {
        val title = when (active.size) {
            0 -> "Starting"
            1 -> Format.title(active.first())
            else -> "${active.size} instruments"
        }
        val text = if (paused) "Paused" else "Measuring"
        val open = openApp(active.singleOrNull(), REQUEST_OPEN)
        val stop = PendingIntent.getService(
            context, REQUEST_STOP, MonitoringService.stopAllIntent(context), PendingIntent.FLAG_IMMUTABLE,
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_SESSION)
            .setSmallIcon(R.drawable.ic_instrument)
            .setContentTitle(title)
            .setContentText(text)
            .setContentIntent(open)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(R.drawable.ic_stop, "Stop", stop)
        val status = Status.Builder().addTemplate(if (paused) "#name# paused" else "#name# #time#")
            .addPart("name", Status.TextPart(title))
        // The system draws the running time, so the notification needs no periodic updates.
        if (!paused) status.addPart("time", Status.StopwatchPart(SystemClock.elapsedRealtime() - elapsedMs))
        OngoingActivity.Builder(context, SESSION_ID, builder)
            .setStaticIcon(R.drawable.ic_instrument)
            .setTouchIntent(open)
            .setStatus(status.build())
            .build()
            .apply(context)
        return builder.build()
    }

    fun alert(type: InstrumentType, text: String, silent: Boolean) = post(
        ALERT_ID + type.ordinal,
        NotificationCompat.Builder(context, CHANNEL_ALERT)
            .setSmallIcon(R.drawable.ic_instrument)
            .setContentTitle("${Format.title(type)} limit reached")
            .setContentText(text)
            .setSilent(silent)
            .setAutoCancel(true)
            .setTimeoutAfter(10 * 60_000L)
            .setContentIntent(openApp(type, REQUEST_OPEN)),
    )

    fun finished(type: InstrumentType, text: String) = post(
        SUMMARY_ID + type.ordinal,
        NotificationCompat.Builder(context, CHANNEL_SUMMARY)
            .setSmallIcon(R.drawable.ic_instrument)
            .setContentTitle("${Format.title(type)} session saved")
            .setContentText(text)
            .setSilent(true)
            .setAutoCancel(true)
            .setContentIntent(openApp(null, REQUEST_OPEN)),
    )

    @SuppressLint("MissingPermission")
    private fun post(id: Int, builder: NotificationCompat.Builder) {
        val allowed = Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            context.checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
        if (allowed) manager.notify(id, builder.build())
    }

    private fun openApp(type: InstrumentType?, request: Int): PendingIntent = PendingIntent.getActivity(
        context,
        request + (type?.ordinal?.plus(1) ?: 0),
        MainActivity.intent(context, type).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
        PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
    )

    companion object {
        const val SESSION_ID = 1
        private const val ALERT_ID = 10
        private const val SUMMARY_ID = 20
        private const val REQUEST_OPEN = 100
        private const val REQUEST_STOP = 200
        private const val CHANNEL_SESSION = "session"
        private const val CHANNEL_ALERT = "alert"
        private const val CHANNEL_SUMMARY = "summary"
    }
}

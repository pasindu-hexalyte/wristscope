package com.hexaapps.wristscope.core.permissions

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.hexaapps.wristscope.domain.models.InstrumentType

object Permissions {
    fun required(type: InstrumentType): List<String> = when (type) {
        InstrumentType.SOUND -> listOf(Manifest.permission.RECORD_AUDIO)
        InstrumentType.SPEED -> listOf(Manifest.permission.ACCESS_FINE_LOCATION)
        InstrumentType.VIBRATION -> emptyList()
    }

    /**
     * Everything to ask for when a session starts. Notifications are requested alongside so the
     * ongoing session is visible, but a refusal does not block measuring.
     */
    fun request(type: InstrumentType): Array<String> = buildList {
        addAll(required(type))
        // Android ignores a precise location request that does not include the coarse one.
        if (type == InstrumentType.SPEED) add(Manifest.permission.ACCESS_COARSE_LOCATION)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) add(Manifest.permission.POST_NOTIFICATIONS)
    }.toTypedArray()

    fun granted(context: Context, permission: String): Boolean =
        context.checkSelfPermission(permission) == PackageManager.PERMISSION_GRANTED

    fun canMeasure(context: Context, type: InstrumentType): Boolean = required(type).all { granted(context, it) }

    fun deniedExplanation(type: InstrumentType): String = when (type) {
        InstrumentType.SOUND ->
            "Sound level needs the microphone. Audio is analysed on the watch and never recorded."
        InstrumentType.SPEED ->
            "Speed needs precise location. It is used only during a session and never leaves the watch."
        InstrumentType.VIBRATION -> "This instrument needs no permission."
    }

    fun appSettingsIntent(context: Context): Intent =
        Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", context.packageName, null))
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
}

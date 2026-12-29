package com.hexaapps.wristscope.core.utilities

import android.os.SystemClock

/** Injectable time so sessions can be tested without waiting. */
interface Clock {
    /** Monotonic and running during sleep. Use for durations. */
    fun elapsedMs(): Long
    fun wallMs(): Long
}

object SystemClockSource : Clock {
    override fun elapsedMs() = SystemClock.elapsedRealtime()
    override fun wallMs() = System.currentTimeMillis()
}

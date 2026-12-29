package com.hexaapps.wristscope.domain.calculations

import com.hexaapps.wristscope.domain.models.AccelerationUnit
import com.hexaapps.wristscope.domain.models.SoundScale
import com.hexaapps.wristscope.domain.models.SpeedRange
import com.hexaapps.wristscope.domain.models.SpeedUnit
import com.hexaapps.wristscope.domain.models.VibrationSensitivity
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.log10
import kotlin.math.pow
import kotlin.math.roundToInt

/** Linear dial scale in display units. Needle and tick marks share this mapping. */
data class GaugeScale(val min: Double, val max: Double, val majorStep: Double, val minorPerMajor: Int) {
    val majorCount: Int get() = ((max - min) / majorStep).roundToInt()

    fun fraction(value: Double): Double = ((value - min) / (max - min)).coerceIn(0.0, 1.0)
    fun isOver(value: Double): Boolean = value > max

    companion object {
        /** Picks a 1/2/5 step giving roughly five to eight labels, then rounds the maximum up to it. */
        fun nice(maximum: Double, targetLabels: Int = 6): GaugeScale {
            val rough = maximum / targetLabels
            val decade = 10.0.pow(floor(log10(rough)))
            val step = decade * listOf(1.0, 2.0, 5.0, 10.0).first { it * decade >= rough * 0.999 }
            val top = ceil(maximum / step - 1e-9) * step
            return GaugeScale(0.0, top, step, if ((step / decade).roundToInt() == 2) 4 else 5)
        }

        fun sound(scale: SoundScale): GaugeScale =
            if (scale == SoundScale.DBFS) GaugeScale(-100.0, 0.0, 20.0, 4) else GaugeScale(20.0, 120.0, 20.0, 4)

        fun speed(range: SpeedRange, unit: SpeedUnit): GaugeScale = nice(range.maxKmh / 3.6 * unit.perMps)

        fun vibration(sensitivity: VibrationSensitivity, unit: AccelerationUnit): GaugeScale =
            nice(sensitivity.fullScaleMps2 * unit.perMps2, 5)
    }
}

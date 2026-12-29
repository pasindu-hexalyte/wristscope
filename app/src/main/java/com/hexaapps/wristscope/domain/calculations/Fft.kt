package com.hexaapps.wristscope.domain.calculations

import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

object Fft {
    /** In-place radix-2 transform. Both arrays must share a power-of-two length. */
    fun transform(re: DoubleArray, im: DoubleArray) {
        val n = re.size
        require(n > 0 && n and (n - 1) == 0 && im.size == n) { "FFT length must be a power of two" }
        var j = 0
        for (i in 1 until n) {
            var bit = n shr 1
            while (j and bit != 0) {
                j = j xor bit
                bit = bit shr 1
            }
            j = j xor bit
            if (i < j) {
                re[i] = re[j].also { re[j] = re[i] }
                im[i] = im[j].also { im[j] = im[i] }
            }
        }
        var length = 2
        while (length <= n) {
            val angle = -2 * PI / length
            for (start in 0 until n step length) {
                for (k in 0 until length / 2) {
                    val wr = cos(angle * k)
                    val wi = sin(angle * k)
                    val a = start + k
                    val b = a + length / 2
                    val tr = re[b] * wr - im[b] * wi
                    val ti = re[b] * wi + im[b] * wr
                    re[b] = re[a] - tr
                    im[b] = im[a] - ti
                    re[a] += tr
                    im[a] += ti
                }
            }
            length = length shl 1
        }
    }
}

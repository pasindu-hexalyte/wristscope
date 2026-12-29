package com.hexaapps.wristscope.domain.calculations

import com.hexaapps.wristscope.domain.models.HistoryPoint

/**
 * Bounded session history. When full, neighbouring buckets merge and the bucket length doubles, so
 * an hour-long session costs the same memory and storage as a short one.
 */
class HistoryAggregator(
    initialBucketMs: Long = 1_000,
    private val capacity: Int = 240,
    /** Sound averages energy, so decibel buckets need their own mean. */
    private val mean: (List<Float>) -> Float = { it.average().toFloat() },
) {
    private var bucketMs = initialBucketMs
    private var bucketStart = 0L
    private val pending = mutableListOf<Float>()
    private var pendingMax = Float.NEGATIVE_INFINITY

    var points: List<HistoryPoint> = emptyList()
        private set

    fun add(offsetMs: Long, value: Double, peak: Double = value) {
        if (!value.isFinite()) return
        val start = offsetMs / bucketMs * bucketMs
        if (start != bucketStart) {
            flush()
            bucketStart = start
        }
        pending += value.toFloat()
        pendingMax = maxOf(pendingMax, peak.toFloat())
    }

    fun flush() {
        if (pending.isEmpty()) return
        points = points + HistoryPoint(bucketStart, mean(pending), pendingMax)
        pending.clear()
        pendingMax = Float.NEGATIVE_INFINITY
        if (points.size >= capacity) compact()
    }

    private fun compact() {
        bucketMs *= 2
        points = points.groupBy { it.offsetMs / bucketMs }.map { (index, group) ->
            HistoryPoint(index * bucketMs, mean(group.map { it.average }), group.maxOf { it.maximum })
        }
    }

    companion object {
        fun decibelMean(values: List<Float>): Float =
            (10 * kotlin.math.log10(values.sumOf { Math.pow(10.0, it / 10.0) } / values.size)).toFloat()
    }
}

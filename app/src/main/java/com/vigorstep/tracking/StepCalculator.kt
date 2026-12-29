package com.vigorstep.tracking

import kotlin.math.abs

object StepCalculator {
    fun isStepFromAccelerometer(previousMagnitude: Float, currentMagnitude: Float): Boolean =
        abs(currentMagnitude - previousMagnitude) > 1.8f

    fun stepsSinceBaseline(currentCounterValue: Float, baseline: Float?): Int {
        if (baseline == null) return 0
        return (currentCounterValue - baseline).toInt().coerceAtLeast(0)
    }

    fun keepInRange(value: Int, minimum: Int, maximum: Int): Int =
        value.coerceIn(minimum, maximum)
}

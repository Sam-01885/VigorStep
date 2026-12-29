package com.vigorstep.tracking

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class StepCalculatorTest {
    @Test
    fun accelerometerDetectsMeaningfulMovement() {
        assertTrue(StepCalculator.isStepFromAccelerometer(9.8f, 11.7f))
    }

    @Test
    fun accelerometerIgnoresSmallMovement() {
        assertFalse(StepCalculator.isStepFromAccelerometer(9.8f, 10.2f))
    }

    @Test
    fun stepCounterSubtractsBaseline() {
        assertEquals(125, StepCalculator.stepsSinceBaseline(10125f, 10000f))
    }

    @Test
    fun stepCounterCannotReturnNegativeSteps() {
        assertEquals(0, StepCalculator.stepsSinceBaseline(9950f, 10000f))
    }

    @Test
    fun settingsAreClampedToSafeRanges() {
        assertEquals(30, StepCalculator.keepInRange(30, 1, 180))
        assertEquals(1, StepCalculator.keepInRange(0, 1, 180))
        assertEquals(180, StepCalculator.keepInRange(500, 1, 180))
    }
}

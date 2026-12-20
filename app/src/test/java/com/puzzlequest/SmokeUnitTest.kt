package com.puzzlequest

import org.junit.Assert.assertEquals
import org.junit.Test

class SmokeUnitTest {
    @Test
    fun smokeTest_environmentIsReady() {
        assertEquals(4, 2 + 2)
    }
}

package io.github.jpbaking.smsgateway.design

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Test

class PlacesTest {
    @Test
    fun cardsFillTheShorterSideAndStayThere() {
        val places = Places()
        fun sides(vararg heights: Int) = places.apply { find(heights.toList(), List(heights.size) { false }, 10) }.sides
        assertArrayEquals(intArrayOf(0, 1, 1, 0), sides(300, 100, 250, 50))
        // The first card grew, and nothing jumps across.
        assertArrayEquals(intArrayOf(0, 1, 1, 0), sides(900, 100, 250, 50))
        assertArrayEquals(intArrayOf(0, 1, 1, 1, 1), sides(900, 100, 250, 50, 50))
    }

    @Test
    fun whatTakesTheWholeWidthStartsBelowBothSides() {
        val places = Places()
        assertEquals(430, places.find(listOf(50, 100, 300, 60), listOf(true, false, false, true), 10))
        assertArrayEquals(intArrayOf(0, 0, 1, 0), places.sides)
        assertArrayEquals(intArrayOf(0, 60, 60, 370), places.tops)
    }

    @Test
    fun whatIsEmptyTakesNoGap() {
        val places = Places()
        assertEquals(150, places.find(listOf(0, 100, 0, 40), List(4) { true }, 10))
        assertArrayEquals(intArrayOf(0, 0, 110, 110), places.tops)
        assertEquals(0, places.find(listOf(0), listOf(false), 10))
    }
}

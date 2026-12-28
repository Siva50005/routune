package com.routune.app.location

import com.google.common.truth.Truth.assertThat
import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.usecase.distanceM
import com.routune.app.domain.usecase.lerp
import com.routune.app.testing.FakeDrive.Companion.north
import org.junit.Test

class LocationFilterTest {
    private val filter = LocationFilter()

    private fun fix(seconds: Int, metresNorth: Double, accuracyM: Float = 5f) =
        Fix(north(metresNorth), accuracyM, seconds * 1000L)

    @Test
    fun `distance matches known places`() {
        // Bengaluru to Mysuru is about 129 km in a straight line.
        val km = distanceM(GeoPoint(12.9716, 77.5946), GeoPoint(12.2958, 76.6394)) / 1000
        assertThat(km).isWithin(2.0).of(128.0)
        assertThat(distanceM(north(0.0), north(1234.0))).isWithin(0.1).of(1234.0)
        assertThat(distanceM(north(5.0), north(5.0))).isEqualTo(0.0)
    }

    @Test
    fun `crossing the date line takes the short way`() {
        val a = GeoPoint(0.0, 179.9)
        val b = GeoPoint(0.0, -179.9)
        assertThat(distanceM(a, b)).isLessThan(23_000.0)
        assertThat(kotlin.math.abs(lerp(a, b, 0.5).longitude)).isWithin(1e-6).of(180.0)
    }

    @Test
    fun `movement adds its distance`() {
        assertThat((filter.offer(fix(0, 0.0)) as FilterResult.Moved).addedDistanceM).isEqualTo(0.0)
        assertThat((filter.offer(fix(5, 60.0)) as FilterResult.Moved).addedDistanceM).isWithin(0.1).of(60.0)
    }

    @Test
    fun `wandering while standing still adds nothing`() {
        filter.offer(fix(0, 0.0))
        listOf(3.0, -4.0, 6.0, -2.0, 5.0).forEachIndexed { i, metres ->
            assertThat(filter.offer(fix(5 * (i + 1), metres))).isInstanceOf(FilterResult.Still::class.java)
        }
    }

    @Test
    fun `slow movement is not lost, only added later`() {
        filter.offer(fix(0, 0.0))
        // 1 m/s: single steps are below the threshold, but they are measured from the last kept point.
        val added = (1..20).map { filter.offer(fix(it * 5, it * 5.0)) }
            .filterIsInstance<FilterResult.Moved>().sumOf { it.addedDistanceM }
        assertThat(added).isWithin(0.5).of(100.0)
    }

    @Test
    fun `inaccurate, repeated and impossible readings are dropped`() {
        filter.offer(fix(10, 0.0))
        assertThat(filter.offer(fix(15, 50.0, accuracyM = 120f))).isEqualTo(FilterResult.Inaccurate)
        assertThat(filter.offer(fix(10, 50.0))).isEqualTo(FilterResult.OutOfOrder)
        assertThat(filter.offer(fix(5, 50.0))).isEqualTo(FilterResult.OutOfOrder)
        assertThat(filter.offer(fix(20, 5_000.0))).isEqualTo(FilterResult.ImplausibleSpeed)
        // The jump left no trace: the next good reading is measured from the last good one.
        assertThat((filter.offer(fix(25, 100.0)) as FilterResult.Moved).addedDistanceM).isWithin(0.1).of(100.0)
    }

    @Test
    fun `after a reset the next point starts a new line`() {
        filter.offer(fix(0, 0.0))
        filter.reset()
        assertThat((filter.offer(fix(600, 9_000.0)) as FilterResult.Moved).addedDistanceM).isEqualTo(0.0)
    }
}

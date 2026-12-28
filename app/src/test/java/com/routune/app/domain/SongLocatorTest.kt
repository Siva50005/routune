package com.routune.app.domain

import com.google.common.truth.Truth.assertThat
import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.usecase.SongLocator
import com.routune.app.domain.usecase.distanceM
import com.routune.app.testing.FakeDrive.Companion.north
import com.routune.app.testing.MINUTE
import com.routune.app.testing.T0
import com.routune.app.testing.point
import org.junit.Test

class SongLocatorTest {
    private val locator = SongLocator()
    private val points = listOf(point(T0, 0.0), point(T0 + 10_000, 100.0, accuracyM = 12f), point(T0 + 20_000, 300.0))

    private fun assertNear(actual: GeoPoint, metresNorth: Double) =
        assertThat(distanceM(actual, north(metresNorth))).isLessThan(0.5)

    @Test
    fun `a song that starts between two points is placed between them by time`() {
        val found = locator.locate(points, T0 + 12_500)!!
        assertNear(found.point, 150.0)
        assertThat(found.isApproximate).isFalse()
        // As uncertain as the worse of the two points.
        assertThat(found.accuracyM).isEqualTo(12f)
    }

    @Test
    fun `a song that starts exactly at a point is placed there`() {
        assertNear(locator.locate(points, T0 + 10_000)!!.point, 100.0)
    }

    @Test
    fun `before the first and after the last point the nearest one is used and marked approximate`() {
        val before = locator.locate(points, T0 - 5_000)!!
        val after = locator.locate(points, T0 + 25_000)!!
        assertNear(before.point, 0.0)
        assertNear(after.point, 300.0)
        assertThat(before.isApproximate && after.isApproximate).isTrue()
    }

    @Test
    fun `nothing is interpolated across a long gap`() {
        val gap = listOf(point(T0, 0.0), point(T0 + 4 * MINUTE, 4_000.0))
        val found = locator.locate(gap, T0 + MINUTE)!!
        assertNear(found.point, 0.0)
        assertThat(found.isApproximate).isTrue()
    }

    @Test
    fun `nothing is interpolated across a pause`() {
        val paused = listOf(point(T0, 0.0, segment = 0), point(T0 + 30_000, 2_000.0, segment = 1))
        val found = locator.locate(paused, T0 + 20_000)!!
        assertNear(found.point, 2_000.0)
        assertThat(found.isApproximate).isTrue()
    }

    @Test
    fun `without a point nearby in time there is no place at all`() {
        assertThat(locator.locate(points, T0 + 60 * MINUTE)).isNull()
        assertThat(locator.locate(emptyList(), T0)).isNull()
    }
}

package com.routune.reference.location

import com.google.common.truth.Truth.assertThat
import org.junit.Test

class LocationFilterTest {
    private fun fix(lat: Double, seconds: Long, accuracy: Float = 5f) =
        Fix(lat, 0.0, accuracy, wallTimeMs = seconds * 1000, elapsedRealtimeMs = seconds * 1000)

    @Test
    fun haversine_matchesOneDegreeOfLatitude() {
        assertThat(haversineM(fix(0.0, 0), fix(1.0, 1))).isWithin(1.0).of(111_195.1)
    }

    @Test
    fun walking_addsDistance() {
        val filter = LocationFilter()
        filter.offer(fix(0.0, 0))
        val result = filter.offer(fix(0.0002, 15)) as FilterResult.Accepted
        assertThat(result.addedDistanceM).isWithin(0.1).of(22.24)
    }

    @Test
    fun standingStill_addsNothing() {
        val filter = LocationFilter()
        filter.offer(fix(0.0, 0))
        assertThat(filter.offer(fix(0.00002, 5))).isEqualTo(FilterResult.Rejected(Rejection.JITTER))
    }

    @Test
    fun teleport_isRejected_andDoesNotMoveTheAnchor() {
        val filter = LocationFilter()
        filter.offer(fix(0.0, 0))
        assertThat(filter.offer(fix(1.0, 5))).isEqualTo(FilterResult.Rejected(Rejection.IMPLAUSIBLE_SPEED))
        assertThat(filter.offer(fix(0.0002, 15))).isInstanceOf(FilterResult.Accepted::class.java)
    }

    @Test
    fun inaccurateAndOutOfOrder_areRejected() {
        val filter = LocationFilter()
        assertThat(filter.offer(fix(0.0, 0, accuracy = 200f))).isEqualTo(FilterResult.Rejected(Rejection.INACCURATE))
        filter.offer(fix(0.0, 10))
        assertThat(filter.offer(fix(0.001, 9))).isEqualTo(FilterResult.Rejected(Rejection.OUT_OF_ORDER))
    }

    @Test
    fun positionAt_interpolates_andRefusesLongGaps() {
        val fixes = listOf(fix(0.0, 0), fix(1.0, 10), fix(2.0, 500))
        assertThat(positionAt(fixes, 5_000)!!.first).isWithin(1e-9).of(0.5)
        assertThat(positionAt(fixes, 250_000)).isNull()
        assertThat(positionAt(emptyList(), 0)).isNull()
    }
}

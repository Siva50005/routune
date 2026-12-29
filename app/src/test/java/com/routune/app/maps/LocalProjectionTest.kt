package com.routune.app.maps

import androidx.compose.ui.geometry.Offset
import com.google.common.truth.Truth.assertThat
import com.routune.app.domain.model.GeoPoint
import org.junit.Test

/** The streets and the route are drawn separately, so both have to agree on where a place is. */
class LocalProjectionTest {
    private val chennai = GeoPoint(13.0827, 80.2707)
    private val projection = LocalProjection(chennai)

    @Test
    fun `a place survives the way to the screen and back`() {
        listOf(chennai, GeoPoint(13.2, 80.1), GeoPoint(12.9716, 77.5946), GeoPoint(-33.9, 151.2)).forEach { place ->
            val back = projection.unproject(projection.project(place))
            assertThat(back.latitude).isWithin(2e-5).of(place.latitude)
            assertThat(back.longitude).isWithin(2e-5).of(place.longitude)
        }
    }

    @Test
    fun `going back works across the 180 degree meridian`() {
        val fiji = LocalProjection(GeoPoint(-17.0, 179.9))
        assertThat(fiji.unproject(fiji.project(GeoPoint(-17.0, -179.9))).longitude).isWithin(1e-4).of(-179.9)
    }

    @Test
    fun `the zoom level gives the same scale as the drawing`() {
        val pointsPerMetre = 0.05
        // Web Mercator: at zoom z the world is 512 * 2^z points wide, so a degree is 1/360 of that.
        val degreeInPoints = 512 * Math.pow(2.0, projection.zoom(pointsPerMetre)) / 360
        val drawn = projection.project(GeoPoint(chennai.latitude, chennai.longitude + 0.1)) - Offset.Zero
        assertThat(drawn.x * pointsPerMetre).isWithin(0.5).of(degreeInPoints * 0.1)
    }
}

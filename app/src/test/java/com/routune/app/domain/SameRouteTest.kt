package com.routune.app.domain

import com.google.common.truth.Truth.assertThat
import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.model.JourneySummary
import com.routune.app.domain.model.RoutePoint
import com.routune.app.domain.usecase.distanceM
import com.routune.app.domain.usecase.isSameRoute
import com.routune.app.domain.usecase.lerp
import com.routune.app.domain.usecase.routeHistory
import com.routune.app.domain.usecase.simplify
import com.routune.app.testing.MINUTE
import com.routune.app.testing.T0
import com.routune.app.testing.journey
import com.routune.app.testing.play
import com.routune.app.testing.track
import kotlin.math.sin
import org.junit.Test

class SameRouteTest {
    private val commute = listOf(
        GeoPoint(12.9716, 77.5946), GeoPoint(12.9752, 77.6095), GeoPoint(12.9890, 77.6110), GeoPoint(12.9935, 77.6286),
    )

    private fun travel(corners: List<GeoPoint>, wobbleM: Double = 0.0): List<RoutePoint> =
        corners.zipWithNext().flatMapIndexed { leg, (a, b) ->
            List(50) { i ->
                val at = lerp(a, b, i / 49.0)
                RoutePoint(0, at.latitude + wobbleM / 111_195 * sin(leg * 50 + i * 1.3), at.longitude, 5f, T0 + (leg * 50 + i) * 5_000L)
            }
        }

    private fun length(route: List<RoutePoint>) = route.zipWithNext { a, b -> distanceM(a.position, b.position) }.sum()

    private fun same(a: List<RoutePoint>, b: List<RoutePoint>) =
        isSameRoute(simplify(a, 15.0), length(a), simplify(b, 30.0), length(b))

    @Test
    fun `the same way matches, with GPS wobble and in the other direction`() {
        assertThat(same(travel(commute), travel(commute, wobbleM = 25.0))).isTrue()
        assertThat(same(travel(commute), travel(commute.reversed(), wobbleM = 10.0))).isTrue()
    }

    @Test
    fun `a parallel road, half the way, or a longer trip over it do not match`() {
        val parallel = commute.map { it.copy(latitude = it.latitude + 0.008) }
        assertThat(same(travel(commute), travel(parallel))).isFalse()
        assertThat(same(travel(commute), travel(commute.take(2)))).isFalse()
        assertThat(same(travel(commute), travel(commute + GeoPoint(13.05, 77.70)))).isFalse()
    }

    @Test
    fun `the same two ends by another way do not match`() {
        val other = listOf(commute.first(), GeoPoint(12.9935, 77.5950), commute.last())
        assertThat(same(travel(commute), travel(other))).isFalse()
    }

    @Test
    fun `journeys too short to have a route never match`() {
        val steps = travel(listOf(commute[0], lerp(commute[0], commute[1], 0.1)))
        assertThat(length(steps)).isLessThan(300.0)
        assertThat(same(steps, steps)).isFalse()
        assertThat(isSameRoute(emptyList(), 0.0, emptyList(), 0.0)).isFalse()
    }

    @Test
    fun `songs are ranked by the number of journeys they were heard on`() {
        fun trip(id: String, minutes: Int) = JourneySummary(journey(id, durationMs = minutes * MINUTE), 0, 0, emptyList())
        val often = track("Often", "Ada")
        val looped = track("Looped", "Bo")
        val history = routeHistory(
            listOf(trip("a", 30), trip("b", 32), trip("c", 90)),
            listOf(
                play(often, T0, journeyId = "a"), play(often, T0 + 1, journeyId = "b"),
                play(looped, T0 + 2, journeyId = "c"), play(looped, T0 + 3, journeyId = "c"), play(looped, T0 + 4, journeyId = "c"),
            ),
        )
        assertThat(history.songs.map { it.track.title }).containsExactly("Often", "Looped").inOrder()
        assertThat(history.songs.map { it.trips }).containsExactly(2, 1).inOrder()
        assertThat(history.songs.map { it.plays }).containsExactly(2, 3).inOrder()
        assertThat(history.topArtist).isEqualTo("Bo")
        assertThat(history.usualDurationMs).isEqualTo(32 * MINUTE)
    }
}

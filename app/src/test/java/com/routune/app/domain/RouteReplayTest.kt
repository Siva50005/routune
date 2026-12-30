package com.routune.app.domain

import com.google.common.truth.Truth.assertThat
import com.routune.app.domain.model.PlayLocation
import com.routune.app.domain.usecase.JourneyDetailsForShare
import com.routune.app.domain.usecase.RouteReplay
import com.routune.app.domain.usecase.distanceM
import com.routune.app.domain.usecase.hideEnds
import com.routune.app.domain.usecase.simplify
import com.routune.app.domain.usecase.toLines
import com.routune.app.testing.FakeDrive.Companion.north
import com.routune.app.testing.T0
import com.routune.app.testing.play
import com.routune.app.testing.point
import com.routune.app.testing.track
import org.junit.Test

class RouteReplayTest {
    // Slow at first, then fast: progress has to follow distance, not time.
    private val points = listOf(point(T0, 0.0), point(T0 + 90_000, 100.0), point(T0 + 100_000, 1_000.0))

    @Test
    fun `progress follows distance`() {
        val replay = RouteReplay(points, emptyList())
        assertThat(replay.progressAt(T0 + 90_000)).isWithin(0.001f).of(0.1f)
        assertThat(distanceM(replay.headAt(0.5f)!!, north(500.0))).isLessThan(0.5)
        assertThat(replay.headAt(0f)).isEqualTo(points.first().position)
        assertThat(replay.headAt(1f)).isEqualTo(points.last().position)
    }

    @Test
    fun `each song appears when the line reaches it`() {
        val song = play(track("One"), T0 + 95_000, location = PlayLocation(north(550.0), 5f, false))
        val unplaced = play(track("Two"), T0 + 96_000)
        val replay = RouteReplay(points, listOf(unplaced, song))
        val stop = replay.stops.single()
        // Its number is its place in the timeline, which also lists songs without a place.
        assertThat(stop.index).isEqualTo(2)
        assertThat(distanceM(replay.headAt(stop.progress)!!, stop.point)).isLessThan(1.0)
    }

    @Test
    fun `no line is drawn across a pause`() {
        val paused = listOf(
            point(T0, 0.0), point(T0 + 10_000, 100.0),
            point(T0 + 60_000, 900.0, segment = 1), point(T0 + 70_000, 1_000.0, segment = 1),
        )
        assertThat(paused.toLines().map { it.size }).containsExactly(2, 2).inOrder()
        val replay = RouteReplay(paused, emptyList())
        assertThat(replay.drawnUpTo(1f).map { it.points.size }).containsExactly(2, 2).inOrder()
        assertThat(replay.drawnUpTo(0.25f)).hasSize(1)
        // 200 m were recorded, so the pause takes no part of the animation.
        assertThat(replay.progressAt(T0 + 10_000)).isWithin(0.001f).of(0.5f)
    }

    @Test
    fun `short and empty routes do not break the replay`() {
        assertThat(RouteReplay(emptyList(), emptyList()).headAt(0.5f)).isNull()
        assertThat(RouteReplay(emptyList(), emptyList()).drawnUpTo(0.5f)).isEmpty()
        val still = RouteReplay(points.take(1), listOf(play(track("One"), T0, location = PlayLocation(north(0.0), 5f, true))))
        assertThat(still.headAt(0.5f)).isEqualTo(points.first().position)
        assertThat(still.stops.single().progress).isEqualTo(0f)
    }

    @Test
    fun `simplifying keeps the ends and the corners`() {
        val straight = List(500) { point(T0 + it * 1_000L, it * 10.0) }
        assertThat(simplify(straight, 5.0)).containsExactly(straight.first(), straight.last()).inOrder()
        val corner = straight.map { if (it === straight[250]) it.copy(longitude = it.longitude + 0.01) else it }
        assertThat(simplify(corner, 5.0)).contains(corner[250])
    }

    @Test
    fun `hiding the ends also hides them when the route passes by again`() {
        // Out 1 km, back past the front door, and on to 1 km the other way.
        val metres = (0..1000 step 50) + (950 downTo -1000 step 50)
        val route = metres.mapIndexed { i, m -> point(T0 + i * 5_000L, m.toDouble()) }
        val atHome = play(track("Home"), T0, location = PlayLocation(north(0.0), 5f, false))
        val farOut = play(track("Out"), T0 + 1, location = PlayLocation(north(900.0), 5f, false))
        val shared = hideEnds(JourneyDetailsForShare(route, listOf(atHome, farOut)), trimM = 200.0)

        assertThat(shared.points).isNotEmpty()
        listOf(0.0, -1000.0).forEach { end ->
            assertThat(shared.points.minOf { distanceM(it.position, north(end)) }).isAtLeast(200.0)
        }
        assertThat(shared.plays).containsExactly(farOut)
        assertThat(shared.points.toLines()).hasSize(2)
    }
}

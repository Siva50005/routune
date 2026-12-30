package com.routune.app.domain

import com.google.common.truth.Truth.assertThat
import com.routune.app.domain.model.PlaySource
import com.routune.app.domain.model.RouteColour
import com.routune.app.domain.model.RoutePoint
import com.routune.app.domain.usecase.RouteReplay
import com.routune.app.domain.usecase.RouteShade
import com.routune.app.domain.usecase.colourRoute
import com.routune.app.domain.usecase.distanceM
import com.routune.app.testing.FakeDrive.Companion.north
import com.routune.app.testing.MINUTE
import com.routune.app.testing.T0
import com.routune.app.testing.play
import com.routune.app.testing.point
import com.routune.app.testing.track
import org.junit.Test

class RouteColoursTest {
    /** Ten minutes north at 10 m/s, read every five seconds. */
    private val drive = List(121) { point(T0 + it * 5_000L, it * 50.0) }

    @Test
    fun `a plain route has no colours of its own`() {
        val route = colourRoute(drive, emptyList(), RouteColour.PLAIN, 2.0)
        assertThat(route.shades).isNull()
        assertThat(RouteReplay(route.points, emptyList(), route.shades).drawnUpTo(1f).single().shade).isNull()
    }

    @Test
    fun `the colour changes exactly where the song did`() {
        val one = play(track("One"), T0 + 62_000, MINUTE, id = "one")
        val two = play(track("Two"), T0 + 62_000 + MINUTE, 2 * MINUTE, id = "two")
        val route = colourRoute(drive, listOf(one, two), RouteColour.SONG, 2.0)
        val runs = RouteReplay(route.points, emptyList(), route.shades).drawnUpTo(1f)
        assertThat(runs.map { it.shade }).containsExactly(
            RouteShade.Silent, route.shadeByPlay["one"], route.shadeByPlay["two"], RouteShade.Silent,
        ).inOrder()
        // 62 s at 10 m/s, between two readings.
        assertThat(distanceM(runs[1].points.first(), north(620.0))).isLessThan(2.0)
        assertThat(distanceM(runs[2].points.first(), north(1_220.0))).isLessThan(2.0)
        // Each colour begins where the one before it ended, so the line has no holes.
        runs.zipWithNext { a, b -> assertThat(a.points.last()).isEqualTo(b.points.first()) }
        assertThat(route.shadeByPlay["one"]).isNotEqualTo(route.shadeByPlay["two"])
    }

    @Test
    fun `a song that comes round again keeps its colour, and one added by hand has none`() {
        val plays = listOf(
            play(track("One"), T0, MINUTE, id = "a"), play(track("Two"), T0 + MINUTE, MINUTE, id = "b"),
            play(track("One"), T0 + 2 * MINUTE, MINUTE, id = "c"),
            play(track("Mine"), T0 + 4 * MINUTE, MINUTE, id = "d").copy(source = PlaySource.MANUAL),
        )
        val route = colourRoute(drive, plays, RouteColour.SONG, 2.0)
        assertThat(route.shadeByPlay["a"]).isEqualTo(route.shadeByPlay["c"])
        assertThat(route.shadeByPlay).doesNotContainKey("d")
    }

    @Test
    fun `artists beyond the colours share one, and an unknown artist is not guessed`() {
        val plays = List(10) { play(track("Song $it", "Artist $it"), T0 + it * 30_000L, 30_000L - it * 1_000, id = "$it") } +
            play(track("Nameless", null), T0 + 6 * MINUTE, MINUTE, id = "x")
        val route = colourRoute(drive, plays, RouteColour.ARTIST, 2.0)
        assertThat(route.artists.map { it.first }).containsExactlyElementsIn(List(8) { "Artist $it" }).inOrder()
        assertThat(route.shadeByPlay["9"]).isEqualTo(RouteShade.Other)
        assertThat(route.shadeByPlay["x"]).isEqualTo(RouteShade.Other)
        assertThat(route.hasOthers).isTrue()
    }

    @Test
    fun `slow and fast stretches get the ends of the scale`() {
        // Three minutes at 2 m/s, then three at 20 m/s.
        var at = 0.0
        val points = List(73) { i ->
            point(T0 + i * 5_000L, at).also { at += if (i < 36) 10.0 else 100.0 }
        }
        val route = colourRoute(points, emptyList(), RouteColour.SPEED, 2.0)
        val runs = RouteReplay(route.points, emptyList(), route.shades).drawnUpTo(1f)
        assertThat(runs.first().shade).isEqualTo(RouteShade.Speed(0))
        assertThat(runs.last().shade).isEqualTo(RouteShade.Speed(RouteShade.SPEED_STEPS - 1))
        assertThat(route.topSpeedMps).isWithin(0.5).of(20.0)
        assertThat(runs.size).isAtMost(5)
    }

    @Test
    fun `speed is never measured across a pause`() {
        val before = List(20) { point(T0 + it * 5_000L, it * 50.0) }
        // Ten minutes later and 40 km further on, as after a flight with the recording paused.
        val after = List(20) { point(T0 + 10 * MINUTE + it * 5_000L, 40_000 + it * 50.0, segment = 1) }
        val route = colourRoute(before + after, emptyList(), RouteColour.SPEED, 2.0)
        assertThat(route.topSpeedMps).isWithin(0.5).of(10.0)
        val runs = RouteReplay(route.points, emptyList(), route.shades).drawnUpTo(1f).filter { it.points.size > 1 }
        assertThat(runs.sumOf { run -> run.points.zipWithNext { a, b -> distanceM(a, b) }.sum() }).isWithin(5.0).of(1_900.0)
    }

    @Test
    fun `short routes and routes that never moved can be coloured`() {
        val still: List<RoutePoint> = List(5) { point(T0 + it * 5_000L, 0.0) }
        RouteColour.entries.forEach { mode ->
            assertThat(colourRoute(emptyList(), emptyList(), mode, 2.0).points).isEmpty()
            assertThat(colourRoute(drive.take(1), emptyList(), mode, 2.0).points).hasSize(1)
            assertThat(colourRoute(still, listOf(play(track("One"), T0)), mode, 2.0).points).isNotEmpty()
        }
    }
}

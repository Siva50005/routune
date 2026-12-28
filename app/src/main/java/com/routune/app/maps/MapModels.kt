package com.routune.app.maps

import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.model.Track

/** A song on the map. [index] is its number in the timeline. */
data class MapSong(val playId: String, val index: Int, val track: Track, val point: GeoPoint)

sealed interface MapFocus {
    /** Everything in view. */
    data class Fit(val points: List<GeoPoint>) : MapFocus

    /** One place, with about [spanM] metres across the map. */
    data class Place(val point: GeoPoint, val spanM: Double) : MapFocus

    /** Moves along with the head of the route. */
    data class Follow(val spanM: Double) : MapFocus
}

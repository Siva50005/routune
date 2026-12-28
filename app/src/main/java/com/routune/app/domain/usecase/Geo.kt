package com.routune.app.domain.usecase

import com.routune.app.domain.model.GeoPoint
import kotlin.math.asin
import kotlin.math.cos
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

private const val EARTH_RADIUS_M = 6_371_008.8

/** Great-circle distance. */
fun distanceM(a: GeoPoint, b: GeoPoint): Double {
    val dLat = Math.toRadians(b.latitude - a.latitude)
    val dLon = Math.toRadians(b.longitude - a.longitude)
    val h = sin(dLat / 2).pow(2) +
        cos(Math.toRadians(a.latitude)) * cos(Math.toRadians(b.latitude)) * sin(dLon / 2).pow(2)
    return 2 * EARTH_RADIUS_M * asin(min(1.0, sqrt(h)))
}

fun lerp(a: GeoPoint, b: GeoPoint, t: Double): GeoPoint {
    // Take the short way round when a step crosses the 180 degree meridian.
    val rawDLon = b.longitude - a.longitude
    val dLon = if (rawDLon > 180) rawDLon - 360 else if (rawDLon < -180) rawDLon + 360 else rawDLon
    val lon = a.longitude + dLon * t
    return GeoPoint(
        latitude = a.latitude + (b.latitude - a.latitude) * t,
        longitude = if (lon > 180) lon - 360 else if (lon < -180) lon + 360 else lon,
    )
}

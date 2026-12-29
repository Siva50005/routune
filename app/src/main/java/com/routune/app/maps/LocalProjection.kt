package com.routune.app.maps

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.routune.app.domain.model.GeoPoint
import kotlin.math.PI
import kotlin.math.atan
import kotlin.math.cos
import kotlin.math.exp
import kotlin.math.ln
import kotlin.math.log2
import kotlin.math.tan

/**
 * Flat map coordinates in metres around [origin], in the same Mercator projection web maps use.
 * Measuring from a nearby origin keeps the numbers small enough for exact drawing.
 */
class LocalProjection(private val origin: GeoPoint) {
    private val scale = EARTH_RADIUS_M * cos(Math.toRadians(origin.latitude))
    private val originY = mercatorY(origin.latitude)

    fun project(point: GeoPoint): Offset {
        val rawDLon = point.longitude - origin.longitude
        // The short way round for routes across the 180 degree meridian.
        val dLon = if (rawDLon > 180) rawDLon - 360 else if (rawDLon < -180) rawDLon + 360 else rawDLon
        return Offset(
            x = (Math.toRadians(dLon) * scale).toFloat(),
            y = ((originY - mercatorY(point.latitude)) * scale).toFloat(),
        )
    }

    fun unproject(flat: Offset): GeoPoint {
        val longitude = origin.longitude + Math.toDegrees(flat.x / scale)
        val y = originY - flat.y / scale
        return GeoPoint(Math.toDegrees(2 * atan(exp(y)) - PI / 2), (longitude + 540).mod(360.0) - 180)
    }

    /** The zoom level, in MapLibre's 512-point tiles, at which one projected metre is [pointsPerMetre] points wide. */
    fun zoom(pointsPerMetre: Double): Double = log2(2 * PI * scale * pointsPerMetre / 512)

    fun bounds(points: List<GeoPoint>): Rect? {
        if (points.isEmpty()) return null
        val flat = points.map(::project)
        return Rect(flat.minOf { it.x }, flat.minOf { it.y }, flat.maxOf { it.x }, flat.maxOf { it.y })
    }

    private fun mercatorY(latitude: Double) = ln(tan(PI / 4 + Math.toRadians(latitude.coerceIn(-85.0, 85.0)) / 2))

    private companion object {
        const val EARTH_RADIUS_M = 6_378_137.0
    }
}

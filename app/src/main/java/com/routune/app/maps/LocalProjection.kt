package com.routune.app.maps

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import com.routune.app.domain.model.GeoPoint
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.ln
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

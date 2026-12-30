package com.routune.app.data.database

import com.routune.app.domain.model.GeoPoint
import com.routune.app.domain.model.Journey
import com.routune.app.domain.model.JourneyStatus
import com.routune.app.domain.model.PlayLocation
import com.routune.app.domain.model.PlaySource
import com.routune.app.domain.model.PlaybackEvent
import com.routune.app.domain.model.ProviderCapability
import com.routune.app.domain.model.ProviderId
import com.routune.app.domain.model.RoutePoint
import com.routune.app.domain.model.Track
import com.routune.app.domain.model.TravelType
import com.routune.app.domain.model.WeatherCondition
import com.routune.app.domain.model.WeatherSample
import java.util.Locale

fun JourneyEntity.toDomain() = Journey(
    id = id,
    title = title,
    startedAtMs = startedAtMs,
    endedAtMs = endedAtMs,
    zoneId = zoneId,
    distanceM = distanceM,
    status = JourneyStatus.valueOf(status),
    pausedMs = pausedMs,
    pausedAtMs = pausedAtMs,
    lastAliveMs = lastAliveMs,
    segment = segment,
    isDemo = isDemo,
    travelType = travelType?.let(TravelType::valueOf),
)

fun Journey.toEntity() = JourneyEntity(
    id = id,
    title = title,
    startedAtMs = startedAtMs,
    endedAtMs = endedAtMs,
    zoneId = zoneId,
    distanceM = distanceM,
    status = status.name,
    pausedMs = pausedMs,
    pausedAtMs = pausedAtMs,
    lastAliveMs = lastAliveMs,
    segment = segment,
    isDemo = isDemo,
    travelType = travelType?.name,
)

fun WeatherSampleEntity.toDomain() = WeatherSample(
    timeMs = timeMs,
    temperatureC = temperatureC,
    condition = condition?.let(WeatherCondition::valueOf),
    isDay = isDay,
    precipitationMm = precipitationMm,
    windKmh = windKmh,
)

fun WeatherSample.toEntity(journeyId: String) =
    WeatherSampleEntity(journeyId, timeMs, temperatureC, condition?.name, isDay, precipitationMm, windKmh)

fun LocationPointEntity.toDomain() = RoutePoint(segment, latitude, longitude, accuracyM, timeMs)

fun RoutePoint.toEntity(journeyId: String) = LocationPointEntity(
    journeyId = journeyId,
    segment = segment,
    latitude = latitude,
    longitude = longitude,
    accuracyM = accuracyM,
    timeMs = timeMs,
)

fun TrackEntity.toDomain() = Track(
    id = id,
    provider = ProviderId.valueOf(provider),
    title = title,
    artist = artist,
    album = album,
    durationMs = durationMs,
    externalId = externalId,
    artworkFile = artworkFile,
)

fun Track.toEntity() = TrackEntity(id, provider.name, title, artist, album, durationMs, externalId, artworkFile)

fun PlayWithTrack.toDomain() = PlaybackEvent(
    id = play.id,
    journeyId = play.journeyId,
    track = track.toDomain(),
    startedAtMs = play.startedAtMs,
    endedAtMs = play.endedAtMs,
    listenedMs = play.listenedMs,
    startPositionMs = play.startPositionMs,
    isPlaying = play.isPlaying,
    location = if (play.latitude != null && play.longitude != null) {
        PlayLocation(GeoPoint(play.latitude, play.longitude), play.locationAccuracyM, play.isLocationApproximate)
    } else {
        null
    },
    source = PlaySource.valueOf(play.source),
)

fun PlaybackEvent.toEntity() = PlaybackEventEntity(
    id = id,
    journeyId = journeyId,
    trackId = track.id,
    startedAtMs = startedAtMs,
    endedAtMs = endedAtMs,
    listenedMs = listenedMs,
    startPositionMs = startPositionMs,
    isPlaying = isPlaying,
    latitude = location?.point?.latitude,
    longitude = location?.point?.longitude,
    locationAccuracyM = location?.accuracyM,
    isLocationApproximate = location?.isApproximate ?: false,
    source = source.name,
)

fun MusicProviderEntity.toDomain() = ProviderCapability(
    provider = ProviderId.valueOf(provider),
    lastSeenMs = lastSeenMs,
    reportsTitle = reportsTitle,
    reportsArtist = reportsArtist,
    reportsArtwork = reportsArtwork,
    reportsDuration = reportsDuration,
)

/** "segment,latitude,longitude" joined by ";". */
fun List<RoutePoint>.encodePreview(): String =
    joinToString(";") { String.format(Locale.ROOT, "%d,%.5f,%.5f", it.segment, it.latitude, it.longitude) }

fun decodePreview(encoded: String?): List<RoutePoint> = encoded.orEmpty().split(";").mapNotNull { part ->
    val fields = part.split(",")
    if (fields.size != 3) return@mapNotNull null
    val latitude = fields[1].toDoubleOrNull() ?: return@mapNotNull null
    val longitude = fields[2].toDoubleOrNull() ?: return@mapNotNull null
    RoutePoint(fields[0].toIntOrNull() ?: 0, latitude, longitude, accuracyM = 0f, timeMs = 0)
}

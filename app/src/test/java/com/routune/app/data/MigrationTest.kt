package com.routune.app.data

import android.content.Context
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import androidx.sqlite.execSQL
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.google.common.truth.Truth.assertThat
import com.routune.app.data.artwork.ArtworkStore
import com.routune.app.data.database.RoutuneDatabase
import com.routune.app.data.repository.RoomJourneyRepository
import com.routune.app.domain.model.TravelType
import com.routune.app.domain.model.WeatherCondition
import com.routune.app.domain.model.WeatherSample
import com.routune.app.testing.MINUTE
import com.routune.app.testing.T0
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** Builds an old database from its exported schema, then opens it with today's app, which checks the result. */
@RunWith(AndroidJUnit4::class)
class MigrationTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    private fun createVersion(version: Int, vararg inserts: String) {
        val file = context.getDatabasePath(RoutuneDatabase.FILE_NAME).apply { parentFile?.mkdirs() }
        val schema = Json.parseToJsonElement(File("schemas/${RoutuneDatabase::class.qualifiedName}/$version.json").readText())
            .jsonObject.getValue("database").jsonObject
        BundledSQLiteDriver().open(file.path).use { db ->
            fun run(entry: JsonObject, table: String) =
                db.execSQL(entry.getValue("createSql").jsonPrimitive.content.replace("\${TABLE_NAME}", table))
            schema.getValue("entities").jsonArray.map { it.jsonObject }.forEach { entity ->
                val table = entity.getValue("tableName").jsonPrimitive.content
                run(entity, table)
                entity["indices"]?.jsonArray?.forEach { run(it.jsonObject, table) }
            }
            schema.getValue("setupQueries").jsonArray.forEach { db.execSQL(it.jsonPrimitive.content) }
            inserts.forEach { db.execSQL(it) }
            db.execSQL("PRAGMA user_version = $version")
        }
    }

    @Test
    fun `journeys from version 1 survive, and get their preview when listed`() = runBlocking {
        createVersion(
            1,
            "INSERT INTO journeys (id, title, started_at_ms, ended_at_ms, zone_id, distance_m, status, paused_ms, " +
                "last_alive_ms, segment, is_demo) VALUES ('old', 'Coast road', $T0, ${T0 + MINUTE}, 'UTC', 500.0, " +
                "'FINISHED', 0, ${T0 + MINUTE}, 0, 0)",
            "INSERT INTO location_points (journey_id, segment, latitude, longitude, accuracy_m, time_ms) VALUES " +
                "('old', 0, 12.97, 77.59, 5, $T0), ('old', 0, 12.98, 77.60, 5, ${T0 + MINUTE})",
            "INSERT INTO tracks (id, provider, title, artist) VALUES ('t', 'SPOTIFY', 'One', 'Ada')",
            "INSERT INTO playback_events (id, journey_id, track_id, started_at_ms, listened_ms, is_playing, " +
                "is_location_approximate, source) VALUES ('p', 'old', 't', $T0, 1000, 0, 0, 'MEDIA_SESSION')",
        )

        val database = RoutuneDatabase.build(context, Dispatchers.IO)
        val repository =
            RoomJourneyRepository(database.journeyDao(), database.musicDao(), ArtworkStore(context, Dispatchers.IO))
        val summary = repository.observeSummaries().first().single()
        assertThat(summary.journey.title).isEqualTo("Coast road")
        assertThat(summary.songCount).isEqualTo(1)
        assertThat(summary.preview).hasSize(2)
        assertThat(database.journeyDao().get("old")?.previewRoute).isNotNull()
        database.close()
    }

    @Test
    fun `journeys from version 2 survive, with travel type and weather unknown`() = runBlocking {
        createVersion(
            2,
            "INSERT INTO journeys (id, title, started_at_ms, ended_at_ms, zone_id, distance_m, status, paused_ms, " +
                "last_alive_ms, segment, is_demo, preview_route) VALUES ('old', 'Coast road', $T0, ${T0 + MINUTE}, 'UTC', " +
                "500.0, 'FINISHED', 0, ${T0 + MINUTE}, 0, 0, '')",
            "INSERT INTO location_points (journey_id, segment, latitude, longitude, accuracy_m, time_ms) VALUES " +
                "('old', 0, 12.97, 77.59, 5, $T0), ('old', 0, 12.98, 77.60, 5, ${T0 + MINUTE})",
            "INSERT INTO tracks (id, provider, title, artist) VALUES ('t', 'SPOTIFY', 'One', 'Ada')",
            "INSERT INTO playback_events (id, journey_id, track_id, started_at_ms, listened_ms, is_playing, " +
                "is_location_approximate, source) VALUES ('p', 'old', 't', $T0, 1000, 0, 0, 'MEDIA_SESSION')",
        )

        val database = RoutuneDatabase.build(context, Dispatchers.IO)
        val repository =
            RoomJourneyRepository(database.journeyDao(), database.musicDao(), ArtworkStore(context, Dispatchers.IO))
        val old = repository.details("old")!!
        assertThat(old.journey.title).isEqualTo("Coast road")
        assertThat(old.journey.travelType).isNull()
        assertThat(old.points).hasSize(2)
        assertThat(old.plays.single().track.title).isEqualTo("One")
        assertThat(old.weather).isEmpty()

        val rain = WeatherSample(T0, 21.5, WeatherCondition.RAIN, isDay = false, precipitationMm = 1.2, windKmh = null)
        repository.setTravelType("old", TravelType.TRAIN)
        repository.saveWeather("old", listOf(rain))
        assertThat(repository.details("old")!!.journey.travelType).isEqualTo(TravelType.TRAIN)
        assertThat(repository.details("old")!!.weather).containsExactly(rain)
        database.close()
    }
}

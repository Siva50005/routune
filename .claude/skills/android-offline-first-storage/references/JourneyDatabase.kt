package com.routune.reference.storage

import android.content.Context
import androidx.room3.ColumnInfo
import androidx.room3.Dao
import androidx.room3.Database
import androidx.room3.Embedded
import androidx.room3.Entity
import androidx.room3.ForeignKey
import androidx.room3.Index
import androidx.room3.Insert
import androidx.room3.PrimaryKey
import androidx.room3.Query
import androidx.room3.Relation
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.room3.Transaction
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow

@Entity(tableName = "journey")
data class JourneyEntity(
    @PrimaryKey val id: String,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "ended_at") val endedAt: Long?,
    @ColumnInfo(name = "distance_m") val distanceM: Double,
    /** RECORDING, INTERRUPTED or FINISHED. Stored as text so that reordering an enum is harmless. */
    val status: String,
)

@Entity(
    tableName = "route_point",
    foreignKeys = [
        ForeignKey(
            entity = JourneyEntity::class,
            parentColumns = ["id"],
            childColumns = ["journey_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("journey_id", "wall_time_ms")],
)
data class RoutePointEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "journey_id") val journeyId: String,
    /** Raised after each pause or gap, so the map never draws a line across it. */
    val segment: Int,
    val latitude: Double,
    val longitude: Double,
    @ColumnInfo(name = "accuracy_m") val accuracyM: Float,
    @ColumnInfo(name = "wall_time_ms") val wallTimeMs: Long,
)

@Entity(
    tableName = "track_play",
    foreignKeys = [
        ForeignKey(
            entity = JourneyEntity::class,
            parentColumns = ["id"],
            childColumns = ["journey_id"],
            onDelete = ForeignKey.CASCADE,
        ),
    ],
    indices = [Index("journey_id", "started_at")],
)
data class TrackPlayEntity(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    @ColumnInfo(name = "journey_id") val journeyId: String,
    /** SPOTIFY or YOUTUBE_MUSIC. */
    val provider: String,
    /** Where the data came from, for example MEDIA_SESSION. Decides what may be kept and exported. */
    val source: String,
    val title: String,
    val artist: String?,
    val album: String?,
    @ColumnInfo(name = "started_at") val startedAt: Long,
    @ColumnInfo(name = "listened_ms") val listenedMs: Long,
    /** Null when there was no fix close enough. Never invent a place. */
    val latitude: Double?,
    val longitude: Double?,
)

data class JourneyWithTracks(
    @Embedded val journey: JourneyEntity,
    @Relation(parentColumns = ["id"], entityColumns = ["journey_id"]) val tracks: List<TrackPlayEntity>,
)

@Dao
interface JourneyDao {
    @Insert
    suspend fun insertJourney(journey: JourneyEntity)

    @Insert
    suspend fun insertPoint(point: RoutePointEntity)

    @Insert
    suspend fun insertPlay(play: TrackPlayEntity)

    @Query("UPDATE journey SET distance_m = distance_m + :addedM WHERE id = :journeyId")
    suspend fun addDistance(journeyId: String, addedM: Double)

    /** The point and the running total change together or not at all. */
    @Transaction
    suspend fun recordPoint(point: RoutePointEntity, addedM: Double) {
        insertPoint(point)
        addDistance(point.journeyId, addedM)
    }

    /** Recovery after process death: at most one journey is RECORDING. */
    @Query("SELECT * FROM journey WHERE status = 'RECORDING' LIMIT 1")
    suspend fun activeJourney(): JourneyEntity?

    @Transaction
    @Query("SELECT * FROM journey ORDER BY started_at DESC")
    fun observeJourneys(): Flow<List<JourneyWithTracks>>

    @Query("SELECT * FROM route_point WHERE journey_id = :journeyId ORDER BY wall_time_ms, id")
    suspend fun route(journeyId: String): List<RoutePointEntity>

    @Query("DELETE FROM journey WHERE id = :journeyId")
    suspend fun delete(journeyId: String)
}

@Database(
    entities = [JourneyEntity::class, RoutePointEntity::class, TrackPlayEntity::class],
    version = 1,
    exportSchema = true,
)
abstract class JourneyDatabase : RoomDatabase() {
    abstract fun journeyDao(): JourneyDao
}

/** No fallbackToDestructiveMigration: this database is the user's only copy. */
fun journeyDatabase(context: Context): JourneyDatabase =
    Room.databaseBuilder<JourneyDatabase>(context, "routune.db")
        .setDriver(BundledSQLiteDriver())
        .setQueryCoroutineContext(Dispatchers.IO)
        .build()

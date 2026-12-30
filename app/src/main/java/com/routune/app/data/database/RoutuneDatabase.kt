package com.routune.app.data.database

import android.content.Context
import androidx.room3.Database
import androidx.room3.Room
import androidx.room3.RoomDatabase
import androidx.sqlite.driver.bundled.BundledSQLiteDriver
import kotlinx.coroutines.CoroutineDispatcher

@Database(
    entities = [
        JourneyEntity::class,
        LocationPointEntity::class,
        TrackEntity::class,
        PlaybackEventEntity::class,
        MusicProviderEntity::class,
        WeatherSampleEntity::class,
    ],
    version = 3,
    exportSchema = true,
)
abstract class RoutuneDatabase : RoomDatabase() {
    abstract fun journeyDao(): JourneyDao
    abstract fun musicDao(): MusicDao

    companion object {
        const val FILE_NAME = "routune.db"

        /** No fallbackToDestructiveMigration, ever: this file is the user's only copy. */
        fun build(context: Context, io: CoroutineDispatcher): RoutuneDatabase =
            Room.databaseBuilder<RoutuneDatabase>(context, FILE_NAME)
                .setDriver(BundledSQLiteDriver())
                .setQueryCoroutineContext(io)
                .addMigrations(MIGRATION_1_2, MIGRATION_2_3)
                .build()
    }
}

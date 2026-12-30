package com.routune.app.data.database

import androidx.room3.migration.Migration
import androidx.sqlite.SQLiteConnection
import androidx.sqlite.execSQL

/** Adds the thumbnail route. Existing journeys keep NULL, and their preview is built when first listed. */
val MIGRATION_1_2 = object : Migration(1, 2) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE journeys ADD COLUMN preview_route TEXT")
    }
}

/** Adds how the user travelled, and the weather. Both start out unknown for existing journeys. */
val MIGRATION_2_3 = object : Migration(2, 3) {
    override suspend fun migrate(connection: SQLiteConnection) {
        connection.execSQL("ALTER TABLE journeys ADD COLUMN travel_type TEXT")
        connection.execSQL(
            "CREATE TABLE IF NOT EXISTS `weather_samples` (`journey_id` TEXT NOT NULL, `time_ms` INTEGER NOT NULL, " +
                "`temperature_c` REAL NOT NULL, `condition` TEXT, `is_day` INTEGER NOT NULL, `precipitation_mm` REAL, " +
                "`wind_kmh` REAL, PRIMARY KEY(`journey_id`, `time_ms`), FOREIGN KEY(`journey_id`) " +
                "REFERENCES `journeys`(`id`) ON UPDATE NO ACTION ON DELETE CASCADE )",
        )
    }
}

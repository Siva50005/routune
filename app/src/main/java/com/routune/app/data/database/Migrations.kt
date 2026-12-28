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

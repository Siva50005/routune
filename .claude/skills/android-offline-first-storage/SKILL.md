---
name: android-offline-first-storage
description: Local data for Routune. Use when creating or changing Room entities, DAOs, relations, queries or migrations, DataStore preferences, repositories, album artwork caching, backup rules, or journey export and import.
---

# Offline-first storage

Working code, compiled against the pinned versions: [references/JourneyDatabase.kt](references/JourneyDatabase.kt).
Its DAO test is in `android-testing-quality/references/JourneyDaoTest.kt`.

Routune has no server. **The phone holds the only copy**, so losing data is the worst bug this app can have.

## Room 3, not Room 2

Routune uses `androidx.room3` (stable since July 2026). Most examples online are for Room 2:

| Room 2 | Room 3 |
|---|---|
| `androidx.room.*` | `androidx.room3.*` |
| Plugin `androidx.room`, block `room { }` | Plugin `androidx.room3`, block `room3 { }` |
| `room-ktx` | Not needed |
| Driver optional | `.setDriver(BundledSQLiteDriver())` is required |
| `Migration.migrate(SupportSQLiteDatabase)` | Receives a `SQLiteConnection` and is a suspend function |
| `runInTransaction`, `withTransaction` | `withWriteTransaction` |
| `@Relation(parentColumn, entityColumn)` | `@Relation(parentColumns = [..], entityColumns = [..])` |
| Blocking DAO functions | Only `suspend` or `Flow` |

WorkManager still pulls in Room 2 for itself. That is expected. Never import `androidx.room.` in Routune's code.

## Schema

- Tables: `journey`, `route_point`, `track_play`. Points and plays belong to a journey, with a cascading delete.
- Index every foreign key together with the column it is sorted by.
- Journey ids are random UUIDs, so an import never collides. Points use auto-increment.
- Times are UTC milliseconds, distances metres, both named with the unit. Also keep the journey's time zone id.
- Store enums as text.
- Unknown is `NULL`, never `0`, `""` or `(0, 0)`.
- Store facts, and calculate the rest. The running distance is the one exception, updated in the same transaction.

## DAOs

- Reads for the UI return `Flow`. Writes are `suspend`.
- `@Transaction` on every relation query and every multi-step write.
- Never load route points for a list of journeys. A long trip has tens of thousands.
- No SQL built from strings.

## Migrations

1. Set the schema directory with `room3 { schemaDirectory("$projectDir/schemas") }` and **commit the JSON files**.
2. Raise `version`. Use `@AutoMigration` for added tables or columns, a manual `Migration` for the rest.
3. Test it with `MigrationTestHelper` from the oldest shipped version, checking the data as well as the schema.
4. **Never call `fallbackToDestructiveMigration`** in any form. It would erase users' journeys.

Before the first release, version 1 can be edited freely. After it, every schema change is a migration.

## DataStore

For settings only: theme, units, onboarding done. One instance per file, provided by Hilt. Expose a typed `Flow<UserSettings>`, and handle `CorruptionException` with a default. Journeys never go in DataStore, and `SharedPreferences` isn't used.

## Artwork

- Save files under `filesDir/artwork/`, named by a hash of the content. The database holds the file name, never the image.
- Scale to 512 px at most and compress as WebP. Write to a temporary file and then rename, so a crash can't leave half an image.
- Delete files that no play refers to any more.
- Coil displays them.
- **Only save artwork received through MediaSession.** Images from the Spotify SDK or Web API may not be kept. See `spotify-android-integration`.

## Repositories

- Return domain models as `Flow` from Room, always. Room is the source of truth even while recording.
- Every feature works in airplane mode, except map tiles, which need a connection. Show the route on a plain background when tiles are missing.
- There is no `INTERNET` use other than Google Maps, and Spotify if it is turned on. Anything new needs Shiva's agreement.

## Backup

Set `android:dataExtractionRules` explicitly. Android's automatic backup copies app data to the user's Google account, which contradicts "stored locally" unless the user knows. Default: exclude the database and artwork from cloud backup, allow device-to-device transfer, and exclude anything secret from both.

## Export and import

- Use the Storage Access Framework (`CreateDocument`, `OpenDocument`). It needs no storage permission.
- Format: one `.routune` ZIP holding `manifest.json` with a `formatVersion`, `journeys.json`, and `artwork/`. Offer GPX for the route alone.
- Stream it. Don't build it in memory.
- Import treats the file as hostile: check the version, limit entry count and total unpacked size, and reject any path that leaves the target folder. Then write in one transaction, so it all arrives or none does.
- If a journey already exists, ask: skip, or keep both.
- Tell the user that an export contains exact locations and isn't encrypted.

Sources: developer.android.com `/jetpack/androidx/releases/room3`, `/training/data-storage/room`, `/topic/libraries/architecture/datastore`

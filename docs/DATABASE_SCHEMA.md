# Database

Room 3 over the bundled SQLite, in `routune.db`. Version 3. The exact schema of every version is in `app/schemas/`, and is committed.

```mermaid
erDiagram
    journeys ||--o{ location_points : "route"
    journeys ||--o{ playback_events : "soundtrack"
    tracks ||--o{ playback_events : "song"
    journeys ||--o{ weather_samples : "weather"
    journeys {
        text id PK
        text title "null until named"
        int started_at_ms
        int ended_at_ms "null while open"
        text zone_id
        real distance_m
        text status
        int paused_ms
        int paused_at_ms
        int last_alive_ms
        int segment
        int is_demo
        text preview_route
        text travel_type "null until said"
    }
    weather_samples {
        text journey_id PK
        int time_ms PK
        real temperature_c
        text condition "null if unknown"
        int is_day
        real precipitation_mm
        real wind_kmh
    }
    location_points {
        int id PK
        text journey_id FK
        int segment
        real latitude
        real longitude
        real accuracy_m
        int time_ms
    }
    tracks {
        text id PK
        text provider
        text title
        text artist "null if not reported"
        text album
        int duration_ms
        text external_id
        text artwork_file
    }
    playback_events {
        text id PK
        text journey_id FK
        text track_id FK
        int started_at_ms
        int ended_at_ms
        int listened_ms
        int start_position_ms
        int is_playing
        real latitude "null if unknown"
        real longitude
        real location_accuracy_m
        int is_location_approximate
        text source
    }
    music_providers {
        text provider PK
        int last_seen_ms
        int reports_title
        int reports_artist
        int reports_artwork
        int reports_duration
    }
```

Settings are in DataStore, not here. They are a handful of single values with nothing to join.

## Rules

- **Times** are UTC milliseconds. `zone_id` keeps the zone the journey was made in, so its times read the same after travelling. Within a journey, all times come from the since-boot clock converted once, so correcting the phone's clock doesn't move songs along the route.
- **One open journey at most.** Creating one returns the open one if it exists, in a single transaction.
- **`status`** is `RECORDING`, `PAUSED`, `INTERRUPTED` (Android stopped the recording) or `FINISHED`. `FINISHED` is written last, after everything it depends on.
- **`segment`** goes up after each pause or gap. Points in different segments are never joined, and no distance is counted between them.
- **A point and its distance** are saved in one transaction.
- **`listened_ms`** is time observed playing, not the length of the song.
- **`source`** is `MEDIA_SESSION`, `MANUAL` or `DEMO`. There is deliberately no value for Spotify's SDK.
- **`tracks.id`** is derived from player, title and artist, so a song is stored once however often it plays.
- **`travel_type`** is `CAR`, `BIKE`, `WALK` or `TRAIN`, and only ever what the user chose.
- **Weather** is what the service answered for a full hour. An hour without an answer has no row.
- Ids are UUIDs, so journeys made on two phones could be merged by a future sync. Points use a counting id because there are thousands and nothing refers to them.

## Deleting

Deleting a journey takes its points, plays and weather with it. A song can't be deleted while a play refers to it. After each delete, songs and cover files that nothing uses are removed.

## Indices

`journeys(status)`, `journeys(started_at_ms)`, `location_points(journey_id, time_ms)`, `playback_events(journey_id, started_at_ms)`, `playback_events(track_id)`.

## Migrations

| | |
|---|---|
| 1 to 2 | Adds `preview_route`, the small route shown in lists. Older journeys get theirs when first listed |
| 2 to 3 | Adds `travel_type` and the table `weather_samples`. Both are unknown for older journeys |

To change the schema: change the entity, raise the version in `RoutuneDatabase`, write a migration in `Migrations.kt` and register it, build once to export the new schema, and add a case to `MigrationTest`. Never use a destructive migration. The phone holds the only copy.

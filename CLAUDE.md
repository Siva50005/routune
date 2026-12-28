# Routune: Your Journey, Your Soundtrack

A native Android app that records a journey by GPS, notices which songs play along the way, and replays the trip as an animated map with its soundtrack. Everything stays on the phone.

**Status:** version 1.0.0 is built: every screen, recording, music detection, recap, history, export and settings. Not yet tried on a real phone, with a real player, or with a Maps key or Spotify client ID. `docs/ARCHITECTURE.md` explains how it fits together.

## Use the project skills

Load the matching skill **before** planning, writing or reviewing code on its topic, without being asked. Load several when a task crosses topics.

| Working on | Skill |
|---|---|
| Any Kotlin, architecture, coroutines, Hilt, Gradle | `android-kotlin-engineering` |
| Any screen, navigation, state, animation, accessibility | `jetpack-compose-ui` |
| Look and feel, blur, colour, type, motion | `premium-glassmorphism-ui` |
| GPS, permissions, the tracking service, distance, time | `android-location-tracking` |
| Detecting music, notification access, song changes | `android-media-integration` |
| Anything about Spotify, including its terms | `spotify-android-integration` |
| Maps, routes, markers, replay, API key | `google-maps-android` |
| Room, DataStore, artwork, backup, export | `android-offline-first-storage` |
| Any test, build check, performance, battery | `android-testing-quality` |

Google's official skills go deeper on: `navigation-3`, `adaptive`, `edge-to-edge`, `jetpack-compose-performance`, `r8-analyzer`, `testing-setup`, `android-permissions-security` and `android-intent-security`. Run the two security skills over any change to the manifest, a permission or an intent. If one disagrees with this file, this file wins.

The `references/*.kt` files in the skills are patterns that compile. Where the app already has its own version, follow the app.

## Stack

Versions live in `gradle/libs.versions.toml` and nowhere else.

- Kotlin, Coroutines and Flow. AGP 9 with built-in Kotlin, KSP, Gradle Kotlin DSL
- Jetpack Compose, Material 3, Navigation 3, Haze for blur
- Room 3 (`androidx.room3`, not `androidx.room`), DataStore
- Hilt
- Play Services Location, Maps Compose
- `android.media.session` for music; Spotify App Remote as a live-only extra
- `minSdk` 29, `targetSdk` 37, `compileSdk` 37.1, JDK 21 to run Gradle

Library knowledge goes stale. Before using an API you aren't sure of, check the official docs. Any developer.android.com page is available as Markdown by adding `.md` to its address.

## Architecture

- MVVM with one-way data flow: UI -> domain (only when needed) -> data. Domain code has no Android imports.
- Room is the single source of truth. The tracking service writes to it, the UI observes it, and they never call each other.
- Only repositories touch data sources, GPS and media sessions included.
- One Activity. One foreground service, of type `location`, running only while a journey is recorded.
- Assume the process can die on any line. Persist first, then act.

One `:app` module, package `com.routune.app`, in the layout Shiva asked for: `domain/{model,repository,usecase}`, `data/{database,repository,preferences,artwork,export}`, `location`, `music`, `maps`, `notifications`, `di`, `presentation/{theme,components,navigation,...}` with one package per feature.

- `JourneyLifecycle` is the only place a journey starts, pauses, resumes or ends. Screens and the notification both go through it.
- The service watches the open journey in Room and records while it says RECORDING. It keeps no state of its own.
- `RouteRecorder` knows nothing about music, and `PlayRecorder` nothing about GPS. `PlaceSongs` joins them by time.
- Every map goes through `JourneyMap`, which uses Google Maps with a key and Routune's own drawing without one.

## Code

- Official Kotlin style, 4 spaces, trailing commas, 120 columns.
- Immutable by default. Sealed types for state. No `!!`, no `GlobalScope`, no kapt.
- Inject dispatchers and the clock.
- Names carry units: `distanceM`, `startedAtMs`. Never mix wall time with elapsed time.
- User-visible text goes in `strings.xml`.
- Comments say why, not what.
- No deprecated APIs without a comment naming the reason.

## Design

- Premium, calm, iOS-inspired glass on Material 3. Glass is for floating elements; content sits on solid surfaces.
- Light and dark are both designed. Colours, type and spacing come from tokens.
- Blur needs Android 12. A solid look must be just as finished, and is always used over a live map.
- Contrast 4.5:1, touch targets 48 dp, font scale 2.0, TalkBack, and reduced motion are requirements, not extras.

## Data

- Local first. No account, no server, no analytics, no ads. Network use is Google Maps, and Spotify if enabled. Anything more needs Shiva's agreement.
- Every feature except map tiles works offline.
- The phone holds the only copy. Never use a destructive migration. Commit Room schemas and test every migration.
- Unknown is `NULL`. Never invent a place, an artist or a time.
- Record where each song's data came from (`source`), since that decides what may be kept.
- Users can export and delete everything. Importing an export isn't built yet.

## Security and privacy

- Keys go in `secrets.properties`, which Git ignores. `local.defaults.properties` holds placeholders only. Never print, log or commit a real key, token or keystore.
- No Spotify client secret in the app, ever.
- Restrict the Maps key by package name, SHA-1 and API.
- Request the fewest permissions, when they are needed, with a reason. No background location permission. Routune never reads notifications, although it needs notification access.
- Components are `exported="false"` unless there's a reason. PendingIntents are immutable.
- Coordinates, song titles and tokens never reach logs.
- New dependencies: official or well-known maintainers, stable releases only. No new MCP server, plugin or marketplace without Shiva's agreement.

## What the integrations can't do

Don't promise or invent anything beyond this.

- **YouTube Music** has no public API for what is playing. Android's MediaSession is the only supported way, and only gives what the app publishes.
- **Spotify** App Remote reports the current track, not history. Its terms forbid keeping a database of Spotify content, bar mixing it with other services, and bar syncing its audio to visuals. Development mode is limited to 5 users.
- **Google Maps** attribution must stay visible, and tiles can't be stored.
- **Android** may stop the service. Detect gaps and show them honestly.

**Decided by Shiva, 28 December 2026:** MediaSession detects and records songs for both players. Spotify App Remote is added as an extra for live use only, off until the user connects it. Nothing obtained from it is saved, exported or shown in a recap, and the app works fully without it.

## Testing

- Logic, ViewModels and DAOs have JVM tests. A bug fix starts with a failing test.
- Before saying something is done, run:

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

- `GalleryTest` draws every screen into `app/build/reports/screens/`. Look at the pictures after any visual change.
- An emulator runs in the cloud without hardware support, but very slowly. `docs/TESTING.md` has the recipe. Say which device checks weren't run.
- Report real results. A failed or skipped check is reported as failed or skipped.

## Environment

`docs/DEVELOPMENT_ENVIRONMENT.md` covers set-up. In a fresh cloud session, run `scripts/setup-android-sdk.sh` if `$ANDROID_HOME` is missing.

---
name: android-testing-quality
description: Testing and quality checks for Routune. Use when writing or running any test, setting up test dependencies, simulating GPS or music playback, checking a build before a commit or pull request, or measuring performance and battery use.
---

# Testing and quality

Working tests that pass against the pinned versions:

- [references/LocationFilterTest.kt](references/LocationFilterTest.kt): GPS logic
- [references/TrackTransitionDetectorTest.kt](references/TrackTransitionDetectorTest.kt): song changes
- [references/JourneyDaoTest.kt](references/JourneyDaoTest.kt): Room 3 on the JVM

`testing-setup` is Google's skill for installing frameworks and screenshot tests. Load it when setting those up.

## What runs where

| Kind | Where | Tools |
|---|---|---|
| Logic, ViewModels | JVM, always | JUnit 4, Truth, coroutines-test, Turbine |
| Room | JVM with Robolectric and the bundled driver (needs `sqlite-bundled-jvm`) | as above |
| Compose behaviour | JVM with Robolectric | `ui-test-junit4` |
| Migrations, service, permissions, real maps | Emulator or phone | AndroidX Test, UI Automator |
| Speed, battery | A real phone, release build | Macrobenchmark, Perfetto |

**The cloud machine has no emulator** (no `/dev/kvm`). There, run everything on the JVM and say clearly which device tests were not run. Never report a device test as passed without a device.

## Rules

- Test behaviour, not implementation. Name tests `action_expectedResult`.
- Prefer fakes to mocks. Use MockK only for a type that can't be faked.
- Every bug fix begins with a test that fails.
- No `Thread.sleep`, no real clock, no network. Inject the time and the dispatcher.
- Never skip, delete or loosen a test to get a green build.

## Coroutines

- `runTest { }` with virtual time. Swap `Dispatchers.Main` using a JUnit rule and `Dispatchers.setMain`.
- For `StateFlow`, assert on `.value`. With `WhileSubscribed`, start a collector in `backgroundScope` first, or nothing flows.
- For a sequence of emissions, use Turbine.
- Test cancellation: does the location flow remove its callback?

## Room

- In-memory database with `BundledSQLiteDriver`, closed after each test.
- Test ordering, cascades and transactions, not that Room can insert a row.
- One migration test for each version step.

## Compose

- Use `createComposeRule()` with the stateless screen and fake state.
- Find by text, role or content description, so the test checks accessibility too. `testTag` is the last resort.
- Cover loading, empty, error, content, font scale 1.5, and `StateRestorationTester`.
- A map can't render in Robolectric. Put it behind a slot and test what surrounds it.

## Simulating a journey

- **JVM:** feed `Fix` lists to `LocationFilter`. Keep a few recorded routes as fixtures, with locations moved so that nobody's home is in the repository.
- **Emulator:** Extended controls > Location > Routes, or `adb emu geo fix <longitude> <latitude>`.
- **Instrumented:** `FusedLocationProviderClient.setMockMode(true)` and `setMockLocation`.
- Must be covered: tunnel, standing still, a teleporting fix, pause and resume, crossing midnight, a time zone change, a reboot.

## Simulating music

- **JVM:** feed `PlaybackSnapshot`s to the detector.
- **Device:** a small debug-only app or service that publishes a `MediaSession` makes the test repeatable. The provider list needs a debug entry for its package.
- **By hand before a release:** Spotify and YouTube Music, each with next, pause, repeat-one, an advert, Bluetooth, and switching between the two while recording.

## Before every commit

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Before a release, also `:app:assembleRelease`, because R8 can break what debug builds hide. Lint errors fail the build. A lint baseline is not a place to hide new problems.

## Performance and battery

Targets to confirm on a mid-range phone. They are goals, not measurements:

| Metric | Goal |
|---|---|
| Cold start to first frame | under 1 s |
| Replay and scrolling | no frame overrun at P95 |
| One hour of recording, screen off | under 5% battery |

- Macrobenchmark with `StartupTimingMetric` and `FrameTimingMetric`, on a phone. Emulator numbers mean nothing.
- Battery: `adb shell dumpsys batterystats --reset`, unplug, record for an hour, then `adb bugreport` or a Perfetto power trace.
- Memory: Android 17 enforces per-app limits. Record a six-hour simulated journey and check the heap stays flat.

Sources: developer.android.com `/training/testing`, `/kotlin/flow/test`, `/training/data-storage/room/testing-db`, `/topic/performance/benchmarking/macrobenchmark-overview`

---
name: android-location-tracking
description: GPS journey recording for Routune. Use when working on location permissions, FusedLocationProviderClient, the foreground tracking service, distance, GPS filtering or smoothing, battery use, background limits, recovery after process death, or matching timestamps to places.
---

# Location tracking

Working code, compiled against the pinned versions:

- [references/LocationFilter.kt](references/LocationFilter.kt): filter, distance, and placing a song on the route. Pure Kotlin, tested.
- [references/TrackingService.kt](references/TrackingService.kt): FusedLocation as a Flow, and the foreground service.

## Permissions

```xml
<uses-permission android:name="android.permission.ACCESS_COARSE_LOCATION" />
<uses-permission android:name="android.permission.ACCESS_FINE_LOCATION" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE" />
<uses-permission android:name="android.permission.FOREGROUND_SERVICE_LOCATION" />
<uses-permission android:name="android.permission.POST_NOTIFICATIONS" />

<service
    android:name=".tracking.TrackingService"
    android:exported="false"
    android:foregroundServiceType="location" />
```

- **Don't request `ACCESS_BACKGROUND_LOCATION`.** A location service that the user starts while the app is visible keeps receiving fixes with the screen off, on while-in-use permission alone. Asking for more brings a Play review and scares users.
- Request coarse and fine together, in response to the Start button, after a sentence that says why. The user may grant only approximate location: then explain that a route needs precise location and offer to ask again.
- Don't set the `onlyForLocationButton` flag. It would block continuous tracking.
- `POST_NOTIFICATIONS` can be refused and the service still runs.

**Google Play.** Apps that target Android 17 and need lasting precise location must file a declaration in Play Console, mandatory from 27 January 2027 according to Google's help page. Real-time tracking is one of its accepted examples. The foreground service type needs its own declaration.

## Foreground service rules

- Start it only from a visible activity. Starting a location service from the background throws `SecurityException` on Android 14+, and any foreground service `ForegroundServiceStartNotAllowedException` on Android 12+. Catch both.
- Call `startForeground` straight away in `onStartCommand`, with the `location` type.
- The `location` type has no six-hour limit. That limit covers `dataSync` and `mediaProcessing`, so don't record under those types.
- Don't start recording from `BOOT_COMPLETED`.
- The notification shows time and distance and has Pause and Stop. Update it no more than once every few seconds.
- Stop the service as soon as the journey ends.

## Requesting updates

| Situation | Priority | Interval | Min distance |
|---|---|---|---|
| Recording | `HIGH_ACCURACY` | 5 s | 5 m |
| Stationary for 3 min | `BALANCED_POWER_ACCURACY` | 30 s | 20 m |
| Battery saver on | `HIGH_ACCURACY` | 15 s | 15 m |

These are starting values, not measurements. Tune them on real journeys.

- Use `LocationRequest.Builder`. `LocationRequest.create()` is deprecated.
- Check settings first with `SettingsClient.checkLocationSettings` and show the resolution dialog if GPS is off.
- `setMaxUpdateDelayMillis` batches fixes and saves power. Handle **every** item in `result.locations`.
- Check Google Play services with `GoogleApiAvailability`, and explain if it is missing.

## Filtering

In this order: drop fixes worse than 50 m, drop fixes that go back in time, drop impossible speeds, ignore movement smaller than the accuracy. Distance adds up accepted fixes only.

- Store accepted fixes unsmoothed. Smooth for display only, so that a better algorithm can be applied to old journeys.
- After a pause, or 60 s with no fix, call `reset()` and raise the segment number. Never draw a line or add distance across the gap.
- High speed isn't an error by itself. Trains and planes are journeys.

## Time

Three clocks, never mixed:

| Clock | Use |
|---|---|
| `elapsedRealtimeNanos` | Order, intervals, matching songs to fixes. Never jumps, but resets at reboot |
| `Location.time` (UTC) | What is stored and shown |
| Journey time zone id | Showing local time later; save it with the journey |

- Media callbacks are stamped with `SystemClock.elapsedRealtime()`, the same clock, so songs and fixes can be compared directly.
- Place a song with `positionAt`: interpolate between the fixes either side. If the nearest is over 60 s away, store no place. Never guess one.
- Fixes arrive late when batched. Work out a song's place when the next fix lands, not when the song starts.

## Process death and recovery

- Write each accepted fix to Room at once, in one transaction with the running distance. Nothing important lives only in the service.
- `START_STICKY` may recreate the service with a **null intent**, and Android 14+ may then refuse the location type. Treat a restart as a bonus. On refusal, mark the journey `INTERRUPTED` and show a "Tap to resume" notification; the tap makes the start legal again.
- On every app launch, look for a journey still marked `RECORDING` with no running service, and offer Resume or Finish.
- After a reboot elapsed time starts again: open a new segment.
- Some manufacturers kill services regardless. Detect the gap and say so honestly. Don't use exact alarms or wakelock tricks to get round it, and don't ask for a battery optimisation exemption in the normal flow.

## Test

Unit-test filter and time logic with plain data. On a device: `adb emu geo fix <lon> <lat>` (longitude first) or a GPX route on an emulator; screen off for 10 minutes; `adb shell am kill <package>` while recording; permission revoked while recording; airplane mode.

Sources: developer.android.com `/develop/background-work/services/fgs/*`, `/develop/sensors-and-location/location/*`; Google Play help 9799150 and 17033915

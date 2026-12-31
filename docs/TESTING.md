# Testing

```bash
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
```

Tests run on the computer, without a phone. Database and screen tests use Robolectric, which downloads Android itself on the first run.

| Area | Test |
|---|---|
| Creating, starting and ending a journey, saving points, pause and resume, recovery, provider switching | `JourneyRecordingTest` |
| Distance and GPS filtering | `LocationFilterTest` |
| Song changes, duplicates, repeats, adverts | `TrackTransitionDetectorTest` |
| Telling players apart | `ProviderIdentificationTest`, `MediaSessionMusicProviderTest` |
| Placing songs by time, interpolation, gaps | `SongLocatorTest` |
| Statistics | `JourneyStatsTest` |
| Replay, simplifying, hiding the ends | `RouteReplayTest` |
| Route colours | `RouteColoursTest` |
| Recognising a route travelled before | `SameRouteTest` |
| Weather: what is asked, reading the answers, asking once | `WeatherTest` |
| Lyrics: reading the three formats, finding the right song in both services, the credit, what is asked and when, following the player | `LyricsTest` |
| Migrations | `MigrationTest` |
| Repositories, deleting, export, share picture | `RoomJourneyRepositoryTest`, `SettingsRepositoryTest` |
| Screens | `ScreensTest` |

`JourneyRecordingTest` uses the real recorder and a real database, with a simulated drive and simulated players on a clock the test controls. Those stand-ins exist only under `src/test`. The app itself has no fake GPS or fake player.

`GalleryTest` draws every main screen into `app/build/reports/screens/`. Look at them after a visual change. It doesn't compare them with anything.

## Demo journey

A debug build has **Settings > Developer > Add a demo journey**, to see the recap without travelling. Its songs and artists are invented. It has a Demo badge, is left out of the totals, and doesn't exist in a release build.

## Simulating GPS

**On an emulator**, use Extended controls > Location to play a route or a GPX file, or send points yourself:

```bash
adb emu geo fix 77.5946 12.9716     # longitude first
```

**On a phone**, turn on Developer options, choose a mock location app under *Select mock location app*, and play a route in it. Turn it off afterwards.

## An emulator without hardware support

Cloud machines without `/dev/kvm` can run one, at a fraction of normal speed. Expect ten minutes to start and several seconds for each tap. It is good for checking that something works, not how smooth it is.

```bash
sdkmanager "emulator" "system-images;android-34;google_atd;x86_64"
avdmanager create avd -n r34 -k "system-images;android-34;google_atd;x86_64"
ANDROID_I_WANT_MY_TCG=yes emulator -avd r34 -accel off -no-window -no-audio -gpu swiftshader_indirect
adb root && adb shell setprop debug.hwui.drawing_enabled 1   # this image draws nothing until told to; then restart the app
```

The Android 11 image starts too, but its system restarts by itself again and again.

The share picture takes several minutes there, because it is painted by an emulated processor.

## What was checked for 1.0.0

On that Android 14 emulator, with the optimised APK, simulated GPS and a throwaway player app that publishes a real media session under Spotify's package name:

- Onboarding, starting, distance, route, notification, song changes with covers
- Screen off: route and a song change were both recorded
- `kill -9` on the process with the screen off: Android brought the recorder back in about two seconds, with every song kept
- Pause, resume, end, recap, the share sheet, history after a full stop, installing an update over it

Not checked: anything in the list below.

## What was checked for 1.1.0

On the same Android 14 emulator, with the optimised APK (plus the x86_64 engine it needs) and real map tiles:

- Installed over 1.0.0 with the same key: journeys, statistics and an unfinished recording were kept, and the recording carried on.
- An old journey's recap shows its route and songs over streets with names. The replay moves over the same map.
- While recording with simulated GPS, the map follows and shows streets, areas and stops, in the light theme.
- With the OpenGL build of MapLibre this emulator garbled every name; the default Vulkan build draws them correctly. That is why the app uses it.

Not checked: Vulkan on a real phone, and how much data and battery the map uses on a long journey.

The map needs the network inside the emulator. Behind a proxy: `adb root`, `adb reverse tcp:3128 tcp:<proxy port>`, `adb shell settings put global http_proxy localhost:3128`. Build with `-Proutune.emulator=true`, because the normal APK holds only phone engines.

## What was checked for 1.2.0

On the same Android 14 emulator, with the optimised APK and real map tiles:

- Installed over 1.1.0 with the same key: the database moved from version 2 to 3, and every journey, point and song was kept.
- A journey started with Bike chosen says "By bike" in its recap. A recap switches between plain, speed and song colours, over real streets.
- A route travelled twice, once in each direction, is recognised as the same route.
- A video of a 17 km trip, made and saved to Movies/Routune: H.264, 1080x1920, no sound track. Leaving half-way removes the unfinished file.
- The first video stood still after two seconds, because OpenGL read memory that had been freed. No unit test can see this, so watch a whole video after any change to `FrameEncoder`.

The emulator needs about five seconds for each frame, so that video was made with a throwaway build at 6 frames per second. The app makes 30.

Checked with unit tests and rendered screens only: the battery saver's timing, the artist colours, and the weather card.

Not checked: how much battery the saver saves, how long a phone takes to make a video, and a real answer from Open-Meteo. From the test machine it only answered that the shared address had used up its day.

## What was checked for 1.3.0

On the same Android 14 emulator, with the optimised APK and the real lyrics services:

- Installed over 1.2.0 with the same key: every journey was kept.
- With lyrics off and a song playing, the app contacted only the map server.
- With lyrics on, a Tamil, a Malayalam and an English song showed the line that belongs to the position, after playing, pausing, jumping and skipping. LRCLIB spells the artists of the first two differently.
- With LRCLIB blocked, Unison took over and its credit showed before the first line.
- After the journey no lyrics were found in the app's files.
- The emulator showed no picture this time, so its screens were read as text. How the line looks was checked in the `GalleryTest.lyrics*` pictures, and its movement hasn't been seen on a screen yet.
- To know what the app contacts, point the emulator's proxy at a small logger of host names.

1.3.0 was then used on a real phone and stayed blank after starting a journey with lyrics on: the screen waited for the lyrics, which waited for a player. The checks above missed it because music was always playing first. In 1.3.1, on the emulator with lyrics on, the recording screen opens in full with no player running, and lyrics follow once a song plays. **Always try a new feature once without music.**

## On a phone

These need a real phone and can't be automated here. Tick them off before a release.

**Recording**
- [ ] Walk or drive for 15 minutes with the screen locked. The route has no unexplained gaps
- [ ] Swipe the app away during a journey. The notification stays and the route continues
- [ ] Pause and end from the notification
- [ ] `adb shell am kill com.routune.app`, or restart the phone, during a journey. It carries on or offers to resume
- [ ] Record for an hour and look at the battery use

**Music**
- [ ] Spotify: play, skip, pause for a minute, repeat a song. Each play is listed once
- [ ] YouTube Music: the same. Connections shows Working, or Partly working and what is missing
- [ ] Start a journey with music already playing, and switch players in the middle
- [ ] Start with music access off, and add a song by hand

**New in 1.3.0**
- [ ] With lyrics on and no music playing, start a journey. The recording screen opens at once
- [ ] Turn lyrics on, start a journey and play songs in both players. The line matches the voice
- [ ] Pause, skip and jump within a song. The lyrics follow
- [ ] Compare the battery use of an hour with the recording screen open, with and without lyrics

**New in 1.2.0**
- [ ] Make a video, watch it, save it, and share it to Instagram or WhatsApp
- [ ] Turn weather on. A recap shows it, with the link to Open-Meteo
- [ ] Record a long trip with the battery saver on, and compare the route and the battery with one without

**With a Maps key**: streets appear in dark and light, covers sit on the route, and the camera follows in the replay.

**With a Spotify client ID**: connect, turn music access off, and see "Live from Spotify, not saved". After the journey, that song isn't in it.

**Look and feel**: Android 12 or newer for the blur, largest font size, TalkBack, and system animations off.

To see detection from the outside, run `adb shell dumpsys media_session` while music plays. If a player isn't listed there with its metadata, no app can see it.

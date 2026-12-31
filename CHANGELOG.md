# Changelog

Versions follow [Semantic Versioning](https://semver.org): the last number for fixes, the middle one for new features, the first for changes that break something. Each version has a branch such as `version/1.1.0`, and `main` is always the newest. How to make one: [docs/SETUP.md](docs/SETUP.md#releasing-a-version).

## 1.3.1 (2026-12-31)

### Fixed
- With lyrics turned on, the recording screen stayed blank until a song played. It now opens at once, with or without music.

Installs over every earlier version. The database is unchanged.

## 1.3.0 (2026-12-31)

### Added
- **Live lyrics** under the song on the recording screen. Each line glides in, and colour flows across it with the voice. Some songs have the time of every word; for others the flow within a line is an estimate. With battery saver or reduced motion, lines only fade.
- Lyrics come from two open services. Songs are also found when an artist is spelled differently or only the film is the same, which is common for Tamil, Telugu, Malayalam and Hindi songs.
- Lyrics are off until you turn them on in Settings, because the title, artist, album and length of each song are then sent to LRCLIB.net and, for songs it doesn't know or has no word times for, to Unison. They are never saved, shared or exported.

Installs over every earlier version. The database is unchanged.

## 1.2.0 (2026-12-30)

### Added
- **Travel type.** Say whether you go by car, bike, foot or train before you start, or later from the journey's menu. It shows in the history, the recap, the shared picture and the export.
- **Battery saver**, in Settings: off, for long trips (it begins once a journey has recorded for an hour), or always. It checks the position about every 15 seconds.
- **Route colours.** Colour a finished route by speed, by song or by artist. The colours carry over to the replay, the shared picture and the video.
- **Songs of this route.** When you have travelled the same way more than once, in either direction, its recap leads to every song heard along it.
- **Replay as a video**, upright and up to 30 seconds, for Reels, Shorts or Status. It has no sound, because the songs are protected by copyright.
- **Weather during the journey**, from Open-Meteo.com. It is off until you turn it on, because it sends rough places (rounded to about 11 km) and dates.

### Changed
- The database is now version 3. Existing journeys are kept, with travel type and weather unknown.

Installs over 1.0.0 and 1.1.0.

## 1.1.0 (2026-12-29)

### Added
- A real map with streets, places and names behind your route, while recording, in the recap and in the replay. It comes from OpenStreetMap, needs no key, and has a light and a dark look.
- Places you have looked at are kept on the phone for a while, so they also show without a connection. **Delete everything** erases them too.

### Changed
- Without a connection, the route is drawn on the plain background of 1.0.0 until streets can be loaded. Phones without Vulkan, which are rare on Android 10 and later, keep that background too.
- Connections and help describe the new map. The steps for a Google Maps key are now only in the documentation.

Installs over 1.0.0 and keeps every journey. The database is unchanged.

## 1.0.0 (2026-12-28)

First version: GPS recording, song detection for Spotify and YouTube Music, animated recap, share picture, history, export and settings.

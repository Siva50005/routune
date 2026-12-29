# Changelog

Versions follow [Semantic Versioning](https://semver.org): the last number for fixes, the middle one for new features, the first for changes that break something. Each version is a git tag such as `v1.1.0`. How to make one: [docs/SETUP.md](docs/SETUP.md#releasing-a-version).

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

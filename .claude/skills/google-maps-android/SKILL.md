---
name: google-maps-android
description: Google Maps in Routune. Use when showing a map, drawing or animating a route, styling the map, adding song markers, moving the camera, building the journey recap or replay, exporting map images or video, or setting up and restricting the Maps API key.
---

# Google Maps

Working code, compiled against the pinned versions: [references/RouteReplay.kt](references/RouteReplay.kt)
(growing route, moving marker, safe camera set-up).

## Set-up

- `com.google.maps.android:maps-compose` brings the Maps SDK with it. Add `maps-compose-utils` for clustering. Minimum API 24.
- Shiva creates the key in Google Cloud: billing on, **Maps SDK for Android** enabled.

```xml
<meta-data android:name="com.google.android.geo.API_KEY" android:value="${MAPS_API_KEY}" />
```

- The Secrets Gradle plugin reads `MAPS_API_KEY` from `secrets.properties`, which Git ignores, and falls back to `local.defaults.properties`, which is committed and holds only a placeholder.
- **The key can always be read out of an APK. Restrictions are the protection:** application restriction = Android apps, with the package name and SHA-1 of each signing key; API restriction = Maps SDK for Android only. Use separate debug and release keys, and set a quota and a budget alert.
- A blank beige map with the Google logo nearly always means a key problem. Search Logcat for `Google Maps Android API`.

## Compose rules

- `CameraPositionState` is the source of truth for the camera.
- Wait for `onMapLoaded` before moving the camera to bounds, or it fails.
- Map content is a different composition: only `@GoogleMapComposable` functions go inside `GoogleMap { }`. Overlay UI goes beside it in a `Box`.
- Hoist state out of the map and `remember` `MapUiSettings` and `MapProperties`.
- One full map per screen. In lists use a saved static image, or Lite mode (`GoogleMapOptions().liteMode(true)`).
- For something the composables lack, use `MapEffect`.

## Styling

- Use a cloud **map ID** with a light and a dark style, and `mapColorScheme = ComposeMapColorScheme.FOLLOW_SYSTEM`. Advanced markers need a map ID as well.
- JSON `MapStyleOptions` is the offline alternative. Don't combine it with a map ID.
- Mute roads, labels and points of interest, so the route is the brightest thing on the map.
- The map can't be blurred by Compose. See `premium-glassmorphism-ui`.

## Routes

- Simplify before drawing: `PolyUtil.simplify(points, toleranceMetres)`, off the main thread. Aim for at most about 1,000 points on screen, and keep the originals in Room.
- One `Polyline` per segment. Never join across a pause or a signal gap.
- Round caps and joints. For a glow, draw a wide translucent line under the bright one. Colour by song with `StyleSpan`.
- `width` is in screen pixels, so convert from dp.

## Song markers

- `AdvancedMarker` with a `PinConfig` or `iconView` for most, `MarkerComposable` for fully custom ones. `MarkerComposable` renders to a bitmap: pass **keys** that change with its content, and load images first, or it captures an empty frame.
- Cluster above roughly 30 markers.
- Set `contentDescription`, and offer the same information as a list.
- Artwork rules differ by provider; check `spotify-android-integration` before drawing album art in a round pin.

## Replay animation

- One `Animatable` from 0 to 1 is the only clock. Route head, active song and camera all derive from it, so pause, scrub and speed come free.
- Map progress to **time** if stops should feel like stops, or to **distance** for constant speed. Let the design choose; the reference uses point count, the simplest.
- Follow the head with `camera.move` on a throttled update. Overlapping `animate` calls cancel each other and stutter.
- Smooth the bearing, taking the short way round 360 degrees, and ignore it at walking pace.
- Offer Skip, and show the finished route straight away when animations are off.

## Location overlay

`MapProperties(isMyLocationEnabled = true)` throws without permission, so check first. While recording, draw the position from Routune's own filtered fixes, so the dot matches the line.

## Exporting a recap

- `GoogleMap.snapshot` gives a still image. Keep the Google logo and attribution visible: never crop, cover or remove them. Use `contentPadding` to move them.
- Google's published guidelines allow videos made for recreation or entertainment with attribution; promotional use needs approval.
- Map tiles may not be cached or stored for offline use. Store Routune's own coordinates, not Google's map.
- A shared recap reveals where the user lives. Offer to trim the first and last few hundred metres, on by default.
- Recap video has no Spotify audio. See `spotify-android-integration`.

## Cost

Google changes its prices. Look up the current Maps SDK for Android price before estimating, and don't quote one from memory.

Sources: github.com/googlemaps/android-maps-compose 10.1.0; developers.google.com/maps/documentation/android-sdk; Google geo guidelines (about.google/brand-resource-center)

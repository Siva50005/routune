---
name: spotify-android-integration
description: Spotify on Android for Routune. Use before writing anything that touches Spotify, including the App Remote SDK, sign-in, OAuth, PKCE, redirect URIs, player state, track metadata, album artwork, tokens, connection errors, storing Spotify data, or Spotify's developer terms and branding rules.
---

# Spotify integration

Working code, compiled against the official AAR: [references/SpotifyConnection.kt](references/SpotifyConnection.kt)

## Read this first: Spotify's terms conflict with Routune's core idea

Checked December 2026. These bind anyone who registers a Spotify app and uses its SDK or Web API. This is a reading of public documents, not legal advice.

| Rule | Effect on Routune |
|---|---|
| Developer Terms IV.3.1.1: "you may not create persistent copies of, store, aggregate or create compilations or databases of Spotify Content"; "You may not store Spotify Content indefinitely" | A permanent journey log of titles and artwork obtained **from the SDK** is not allowed |
| Developer Policy III.5: no integration with streams or content from another service | Mixing SDK data with YouTube Music in one product is at risk |
| Policy III.6: no synchronising recordings with visual media | A recap must not play Spotify audio in time with the animation |
| Policy III.13: no analysing content to make listening metrics or statistics | No "top artists on this trip" from SDK data |
| Policy VI.3 | Never use "Wrapped" or anything like it as a name |
| Policy I.1.2 and Terms V.8 | Delete the user's Spotify personal data within 5 days of disconnection |
| Development mode, since 2026 | The owner needs Premium, one client ID per developer, at most **5 listed users**. A public release needs Spotify to approve extended access |

**Decided by Shiva, 28 December 2026:** detect and record Spotify songs through Android MediaSession, exactly like YouTube Music (`android-media-integration`). That data comes from Android, not from Spotify's platform. App Remote is an extra for live use, such as the now-playing card and playback controls while recording. It is off until the user connects it, sits behind its own interface, and the app works fully without it. Shipping it next to YouTube Music support still carries some risk under Policy III.5, so check the current policy before a public release. Tag every stored play with its `source`, and never write SDK-sourced metadata or artwork to Room or to an export.

If a request would break a rule above, say so and offer the MediaSession route. Don't quietly implement it.

## Facts about the SDK

- App Remote **0.8.0**, July 2023, is still the latest. Spotify calls it beta. It is not on Maven: take `spotify-app-remote-release-0.8.0.aar` from github.com/spotify/android-sdk only.
  SHA-256 `b5a6dd880eaf01f63a871cba9ef7af77c341f8a94ffc8fdf2e9021f9a9d4c198`
- It also needs `com.google.code.gson:gson`, and `-dontwarn com.fasterxml.jackson.**` for release builds.
- Sign-in library: `com.spotify.android:auth:5.0.0` on Maven Central. Needed only for the Web API. App Remote can ask for consent itself with `showAuthView(true)`.
- It talks to the installed Spotify app. The app must be installed and signed in, and a connection must be online to begin.

**It provides:** current track (name, artists, album, duration, URI, image URI), paused or playing, position, playback commands, and images through `imagesApi`.

**It does not provide:** listening history, play timestamps, audio data, audio features, genres, lyrics, or lookup of any track by URI. Don't invent these. Several Web API endpoints are closed to new apps too, so check the current reference before proposing one.

## Set-up (Shiva does this once)

1. Create an app at developer.spotify.com/dashboard.
2. Add the package name with the SHA-1 of **each** signing key: debug, release, and the Play App Signing key.
3. Register the redirect URI. HTTPS App Links are what Spotify recommends. Custom schemes are officially allowed for mobile, but a developer has reported them failing in the browser sign-in flow. Plain `http` is refused, except loopback addresses.
4. Add test users by e-mail under User Management.
5. Put `SPOTIFY_CLIENT_ID` and `SPOTIFY_REDIRECT_URI` in `secrets.properties`. The client ID isn't secret, but keep it out of Git anyway. The **client secret is never used in the app**: no file, no BuildConfig, no log.

## Connecting

- `connect` in `onStart`, `disconnect` in `onStop`, or tie it to the recording service. Never leave a connection open when idle.
- `showAuthView(true)` only after the user taps Connect. Reconnect with `false`.
- `onFailure` is also how a later disconnection arrives. Resume a coroutine only once.
- Retry `SpotifyDisconnectedException` with growing delays, a few times. Don't retry the errors that need the user.

| Problem | Show |
|---|---|
| Not installed | Link to the Play Store |
| Not signed in | "Open Spotify and sign in" |
| Not authorised | The Connect button again |
| Authentication failed | Developer error: package name, SHA-1 or redirect URI |
| Offline mode | "Turn off offline mode in Spotify" |

## Player state

`playerStates()` in the reference is a Flow. `PlayerState.track` can be null. Check `isEpisode` and `isPodcast`. Feed it to the same `TrackTransitionDetector`, so there is one definition of a play. If both sources are on, one wins per provider; never record both.

## Tokens (only if the Web API is added)

- Authorization Code with PKCE: `AuthorizationResponse.Type.CODE` with `setPkceInformation(...)`. The implicit `TOKEN` flow has been withdrawn.
- Request the fewest scopes. App Remote needs `app-remote-control` only.
- Encrypt a refresh token with an Android Keystore key. `androidx.security:security-crypto` is deprecated, so use Keystore directly and keep the ciphertext in DataStore. Exclude it from backup.
- Tokens never appear in logs, exports or crash reports. Disconnect deletes them.

## Showing Spotify content

- Show the Spotify logo and link back to the track ("Open Spotify").
- Artwork is used as supplied: no crop, blur, overlay, distortion or animation. Corners are 4 dp, or 8 dp on large screens. Taking a background colour from it is allowed.
- Titles aren't edited. If one is cut short, the full text must be reachable.
- Don't place Spotify items right beside another service's items. Group by provider.

Sources: developer.spotify.com `/terms`, `/policy`, `/documentation/design`, `/documentation/android`, blog posts of 2026-02-06 and 2025-02-12; github.com/spotify/android-sdk; commonsware.com 2025-04-12 on redirect schemes

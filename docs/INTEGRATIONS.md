# Integrations

| | Detects songs | Saved in journeys | Needs |
|---|---|---|---|
| Media sessions (Spotify, YouTube Music) | Yes | Yes | Notification access |
| Spotify App Remote | No, live display and controls only | **Never** | Client ID, Spotify Premium for the developer account |
| OpenStreetMap | | | Nothing |
| Google Maps, instead of it | | | API key |

## Media sessions

Every music app on Android publishes a *media session*, which is what draws the player on the lock screen. Android lets another app read it only with **notification access**. It is the one official way to see what plays in both apps.

Routune's `SessionAccessService` exists only to hold that permission. It asks Android not to deliver any notifications, and has no code that reads one.

`MusicProvider` is the interface for one player. `MediaSessionMusicProvider` implements it, and `SpotifyMusicProvider` and `YouTubeMusicProvider` are that class with a package name:

| Player | Package |
|---|---|
| Spotify | `com.spotify.music` |
| YouTube Music | `com.google.android.apps.youtube.music` |

To add a player that publishes a media session, add it to `ProviderId`, subclass `MediaSessionMusicProvider`, bind it in `AppModule`, and name its package under `<queries>` in the manifest.

**From reports to songs.** Players repeat themselves, and may send a title before its artist. `TrackTransitionDetector` waits until a song has stayed the same for 1.5 seconds, then counts it from when it first appeared. Pausing keeps it one play. Starting it again near its end makes a second play. With two players going, the one started last counts, unless a preferred player is chosen in Settings.

### What it can't do

- It sees only what the player tells Android. Some YouTube Music versions leave out the artist, the cover or the length. Routune shows "Partly working" and names what is missing. It never fills gaps with guesses.
- YouTube Music has no public API for what is playing. Nothing better exists.
- Music played *through* a speaker or computer, without the phone's app playing it, may not be seen.
- A cover given only as a web address isn't downloaded, because the request would tell a server what you listen to.
- Songs played before Start or after End aren't known.

### Set-up on the phone

Routune > Settings > Connections > Turn on music access. On Android 13 and later the switch is greyed out for apps installed from a file until you allow it: `Settings > Apps > Routune > ⋮ > Allow restricted settings`.

## Spotify App Remote (optional)

Spotify's official SDK, version 0.8.0, is in `app/libs/`. It came from [Spotify's GitHub release](https://github.com/spotify/android-sdk/releases). It is Apache 2.0, and its SHA-256 is:

```
b5a6dd880eaf01f63a871cba9ef7af77c341f8a94ffc8fdf2e9021f9a9d4c198
```

It adds one thing: while Routune is on screen and music access is *off*, the live journey can still show and control what Spotify is playing. That view is labelled "Live from Spotify, not saved". `SpotifyLive` has no connection to the database, so nothing from it can end up in a journey.

To set it up:

1. In the [Spotify dashboard](https://developer.spotify.com/dashboard), create an app and choose the Android SDK.
2. Add package `com.routune.app` with the SHA-1 of each signing key, and a redirect address of your choice.
3. Under User Management, add the e-mail of each tester. Development mode allows up to 5.
4. Put `SPOTIFY_CLIENT_ID` and `SPOTIFY_REDIRECT_URI` in `secrets.properties`, build again, and press **Connect Spotify** in Connections.

Spotify's own app handles the sign-in and keeps the tokens. Routune never sees a password or a token, and stores only that you connected. The dashboard's **client secret must never be put in this project**.

### Spotify's terms

These are readings of the [terms](https://developer.spotify.com/terms) and [policy](https://developer.spotify.com/policy), not legal advice. Check them again before a public release.

- They don't allow keeping a database of Spotify content, combining it with other services, or syncing it to visuals. That is why nothing from the SDK is saved, exported or shown in a recap.
- They restrict features and names that resemble Spotify Wrapped. The app says "Journey" and "recap" on screen. Keep "Wrap" out of the store listing.
- More than 5 users needs Spotify's approval.

## Maps

`JourneyMap` is used everywhere a map appears, and picks what is underneath:

- **OpenStreetMap**, normally. [MapLibre Native](https://github.com/maplibre/maplibre-native) 13.9.0 (its default build, which needs Vulkan; without it the route keeps the plain background) draws tiles from [OpenFreeMap](https://openfreemap.org), which is free, needs no key and has [terms](https://openfreemap.org/tos/) but no guarantee of being available. Any server with the OpenMapTiles layers can replace it: change `HOST` in `scripts/make-map-styles.py`.
- **Google Maps**, when the build has a key and the phone has Play services.

`StreetMap` is only the ground. The route, the covers and the camera belong to `DrawnJourneyMap`, which moves the streets along. That keeps the animation the same with and without a connection.

The two styles in `app/src/main/assets/map` are generated from OSM Liberty. Edit the script and not the files. The credit on the map is a licence condition and must stay visible.

The shared picture has no map tiles. It uses the drawn route. The shared video has one still map behind it, made by MapLibre's `MapSnapshotter`, with the same credit.

## Weather

[Open-Meteo](https://open-meteo.com/en/docs), without a key or an account, and only when the user turned it on. `JourneyWeather` decides whether and what to ask, and `OpenMeteoWeather` asks: the forecast address for journeys of the last 60 days, and the archive for older ones.

- **Free for non-commercial use only**, up to 10,000 requests a day in all. Its paid plan is needed for anything else.
- Its data is licensed CC BY 4.0. A link with the text "Weather data by Open-Meteo.com" must be shown next to it.
- It answers for the area around a place and for full hours. It isn't a measurement from the phone.

Another service can replace it behind `WeatherSource`.

## Lyrics

[LRCLIB](https://lrclib.net/docs) and [Unison](https://github.com/better-lyrics/unison), two free services that people fill together, without a key or an account, and only when the user turned lyrics on. `LiveLyrics` follows the player and decides when to ask, `LyricsServices` asks LRCLIB first and Unison only when it can add something, `SongNames` tells whether two spellings are the same song, and `LyricsLine` draws.

In a check of 74 well-known songs on 2026-12-31, LRCLIB's search had timed lyrics for 15 of 15 Hindi, 14 of 16 Tamil, 13 of 15 Telugu, 15 of 16 Malayalam and 12 of 12 English ones. Unison had timed lyrics for 3 Hindi and 9 English ones, the English ones with the time of each word, and none in the other languages.

- **Unison's [terms](https://github.com/better-lyrics/unison/blob/HEAD/LICENSE-DATA.md)** allow projects that aren't sold and open source apps, not companies. The app must show "Lyrics from Unison" with a link to the song, and the name of the person who sent it in with a link to them. `LyricsLine` shows this before the first line and after the last.
- Other services were left out because they pass on lyrics from private addresses of Apple Music, KuGou, NetEase, Deezer or Musixmatch. Musixmatch's own API costs money.

- The song and its position come from Android's media sessions. Nothing from Spotify's SDK is used, because Spotify's policy names lyrics as something its content may not be combined with. Check that policy before a public release.
- **LRCLIB's documentation doesn't mention rights to the lyrics.** They belong to their writers and publishers. For personal use this is a small risk. Publishing the app needs a licensed source, which can replace it behind `LyricsSource`.
- Lyrics are never stored, shared, exported or put in a picture or video. Tests use made-up words.
- `/api/get` asks for the exact song. If that fails, `/api/search` is used, and first with the artist and then with the title alone. A result counts only with the same title, a length within two seconds, and a shared artist or film. Artists may be spelled slightly differently or cut short.
- `lyricsfile` is YAML and holds the time of each word for some songs. Otherwise `syncedLyrics` gives the time of each line, and the flow within a line is an estimate.

## Not yet tried live

These parts are written against the official documentation and tested with stand-ins. No account, key or phone was available to try them for real:

- Detection with the real Spotify and YouTube Music apps
- Spotify App Remote with a real client ID
- Google Maps with a real key

[Testing](TESTING.md#on-a-phone) has a checklist for each.

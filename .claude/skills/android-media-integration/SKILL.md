---
name: android-media-integration
description: Detecting what music is playing on the phone, for YouTube Music and Spotify, through Android MediaSession. Use when working on MediaSessionManager, MediaController, PlaybackState, MediaMetadata, NotificationListenerService, notification access, song change detection, duplicate events, or missing track metadata.
---

# Media detection

Working code, compiled against the pinned versions:

- [references/TrackTransitionDetector.kt](references/TrackTransitionDetector.kt): callbacks to clean song starts and ends. Pure Kotlin, tested.
- [references/MediaSessionObserver.kt](references/MediaSessionObserver.kt): session access, listener service, provider list.

## What is possible

**YouTube Music has no public API or SDK that reports what is playing.** The YouTube Data API doesn't either. MediaSession is the only supported route. Never add an unofficial YouTube Music library, scrape its notifications, or use an accessibility service.

MediaSession gives whatever the player chooses to publish: usually title, artist, album, duration, artwork and position. It does not promise a track id, a link, a genre or a play history, and it can't see music on another device.

The same mechanism works for Spotify with no Spotify SDK. See `spotify-android-integration` for when the SDK is worth adding.

## Access

`getActiveSessions()` needs an enabled notification listener. The other permission, `MEDIA_CONTENT_CONTROL`, is for system apps only.

```xml
<service
    android:name=".media.SessionAccessService"
    android:exported="false"
    android:label="@string/session_access_label"
    android:permission="android.permission.BIND_NOTIFICATION_LISTENER_SERVICE">
    <intent-filter>
        <action android:name="android.service.notification.NotificationListenerService" />
    </intent-filter>
    <!-- Ask Android not to deliver any notifications: Routune only needs session access. -->
    <meta-data
        android:name="android.service.notification.disabled_filter_types"
        android:value="conversations|alerting|ongoing|silent" />
</service>
```

- **Routune never reads notifications.** Don't override `onNotificationPosted`. Say this plainly on the screen that asks for access, because Android's own warning is alarming.
- The user turns access on in system settings. Open `Settings.ACTION_NOTIFICATION_LISTENER_DETAIL_SETTINGS` (API 30+, with the component name extra), or `ACTION_NOTIFICATION_LISTENER_SETTINGS` before that. Check again on resume.
- Sideloaded builds on Android 13+ may show the switch greyed out until the user allows restricted settings in App info. This affects testers, not Play installs.
- Access can be revoked at any time. Recording then continues without music and the UI says so.
- The app must work fully without this access, as a route recorder.
- Listeners don't work in a work profile, nor on low-RAM devices on Android 10 and below.

## Observing sessions

1. Register `OnActiveSessionsChangedListener`, then read `getActiveSessions` once for the current state.
2. Keep only supported packages: `com.spotify.music` and `com.google.android.apps.youtube.music`. Plain YouTube is a different package and is left out on purpose.
3. Attach one `MediaController.Callback` per session token. Detach when the session goes, or callbacks leak and events double.
4. Collect only while a journey is recording.
5. If two supported players are active, take the one in `STATE_PLAYING`. If both are playing, use the first in the list, which the system orders by priority.

Use the framework `android.media.session` classes here. Media3's `MediaController` is for controlling a player you connect to, not for listing other apps' sessions.

## Playback state

- `position` is a past value. Extrapolate with `lastPositionUpdateTime` (elapsed real time) and `playbackSpeed`.
- Only `STATE_PLAYING` counts as listening. Buffering, paused and connecting don't.
- State and metadata arrive separately and in either order. Handle both by taking a full snapshot.

## Song changes and duplicates

`TrackTransitionDetector` owns this logic. Don't repeat it elsewhere.

- Identity is package + title + artist. Media ids are optional and differ between players.
- Players publish in pieces (title, then artist, then artwork), so a track counts once it has been stable for 1.5 s. **Schedule `tick()` for that moment**, because no further callback may come. The event keeps the time of first sight, so the place on the map is right.
- Skipping quickly through songs records only the one that stayed.
- Pause and resume is one play. Repeat-one gives a second play; dragging back to the start doesn't.
- Save the start straight away and update the listened time at the end, so a crash loses little.

## Missing or odd metadata

| Case | Do |
|---|---|
| No title | Don't record |
| No artist | Record with no artist; never fill in a guess |
| No duration, or 0 | Unknown; skip repeat detection |
| Adverts | Often have a title like the brand and a short duration. Skip when the session marks an advert; otherwise allow the user to delete the entry |
| Podcasts and videos | Record them as they are; don't label them as songs |
| Artwork | May be a bitmap, a URI or absent. Scale it down before saving and use a designed placeholder |

`METADATA_KEY_ART_URI` can point to a remote address. Loading it contacts that server, so prefer the bitmap.

## Test

The detector has JVM tests. Add a case there for every new oddity before fixing it. On a device, play real music and compare with `adb shell dumpsys media_session`.

Sources: developer.android.com `/reference/android/media/session/MediaSessionManager`, `/reference/android/service/notification/NotificationListenerService`, `/reference/android/media/session/PlaybackState`

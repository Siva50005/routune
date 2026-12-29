# Privacy

**Routune has no server.** It has no account, analytics, crash reporting or advertising. Journeys leave the phone only when you share or export them.

## What is stored

| What | Where |
|---|---|
| Journeys, GPS points, songs, times | `routune.db`, in the app's private storage |
| Album covers | `files/artwork/`, private |
| Your name for the greeting, theme and other choices | `files/datastore/`, private |
| The last picture made for sharing | `cache/shared/`, private, replaced each time |

Other apps can't read these. They are protected by the phone's own storage encryption, not by an extra password. Anyone who can unlock the phone and open Routune can see them.

## What each permission is for

| Permission | Why | Without it |
|---|---|---|
| Precise location | The route. Used only between Start and End | No journey can be recorded |
| Notifications | Shows that recording is on, with Pause and End | Recording still works |
| Notification access | Android's condition for seeing which song is playing | Songs can be added by hand |
| Foreground service (location) | Keeps recording with the screen off | |
| Internet, network state | Map streets and names, and Spotify's SDK | |

Routune doesn't ask for background location. It has no code that reads notifications, and asks Android not to deliver any.

## What uses the network

- **The street map**, while a map is on screen and only for places not loaded before. Routune asks [OpenFreeMap](https://openfreemap.org) for the map pieces in view. Its server therefore sees the phone's internet address and which areas are asked for, and those follow your route when you record or replay it. It is never sent the route itself, times, songs or an account. Its [privacy policy](https://openfreemap.org/privacy/) says normal requests are logged without address or location, and failed ones may be kept with both for 7 days. The pieces are kept in a file on the phone (up to about 50 MB) that is left out of backups and erased by **Delete everything**.
- **Google Maps**, only in a build with a key, and then instead of the street map. Google then learns which parts of the map are viewed and processes them under its own [privacy policy](https://policies.google.com/privacy).
- **Google Play services** supplies the location, following the phone's own location settings.
- **Spotify's SDK**, only if you connect it. It talks to the Spotify app on the phone.

Routune itself sends nothing. It doesn't download covers from the web.

## Backup

Journeys are left out of Google's cloud backup. Moving to a new phone directly, by cable or Wi-Fi, may carry them over. **If the phone is lost, so are the journeys**, unless you exported them.

## Sharing and exporting

- The shared picture hides both ends of the route unless you turn that off, so it doesn't show where you live. It is made on the phone, and goes only to the app you pick.
- An export holds exact places and times and isn't encrypted. Routune says so before saving it.

## Deleting

Deleting a journey removes its route, its plays, and any songs and covers no other journey uses. **Settings > Delete all local data** removes everything and resets the settings. There is no copy to restore from.

Logs never contain places, song titles or tokens.

# Privacy

**Routune has no server.** It has no account, analytics, crash reporting or advertising. Journeys leave the phone only when you share or export them.

## What is stored

| What | Where |
|---|---|
| Journeys, GPS points, songs, times | `routune.db`, in the app's private storage |
| Album covers | `files/artwork/`, private |
| Your name for the greeting, theme and other choices | `files/datastore/`, private |
| The weather of a journey, and how you travelled | `routune.db`, private |
| The last picture and video made for sharing | `cache/shared/`, private, replaced each time |

Other apps can't read these. They are protected by the phone's own storage encryption, not by an extra password. Anyone who can unlock the phone and open Routune can see them.

## What each permission is for

| Permission | Why | Without it |
|---|---|---|
| Precise location | The route. Used only between Start and End | No journey can be recorded |
| Notifications | Shows that recording is on, with Pause and End | Recording still works |
| Notification access | Android's condition for seeing which song is playing | Songs can be added by hand |
| Foreground service (location) | Keeps recording with the screen off | |
| Internet, network state | Map streets and names, the weather and lyrics if you turn them on, and Spotify's SDK | |

Routune doesn't ask for background location. It has no code that reads notifications, and asks Android not to deliver any.

## What uses the network

- **The street map**, while a map is on screen and only for places not loaded before. Routune asks [OpenFreeMap](https://openfreemap.org) for the map pieces in view. Its server therefore sees the phone's internet address and which areas are asked for, and those follow your route when you record or replay it. It is never sent the route itself, times, songs or an account. Its [privacy policy](https://openfreemap.org/privacy/) says normal requests are logged without address or location, and failed ones may be kept with both for 7 days. The pieces are kept in a file on the phone (up to about 50 MB) that is left out of backups and erased by **Delete everything**.
- **The weather**, only after you turn it on, and once for each journey you open. Routune asks [Open-Meteo](https://open-meteo.com) for the hours of the journey. It sends the dates and up to six places along the way, each rounded to a tenth of a degree (about 11 km), and the server sees the phone's internet address. It is never sent the exact route, the exact times, songs or a name. Its [terms](https://open-meteo.com/en/terms) say that log files may hold coordinates and are deleted after 90 days.
- **Lyrics**, only after you turn them on, and only while the recording screen is open with a song playing. Routune asks [LRCLIB](https://lrclib.net) once for each song. It sends the title, artist, album and length, and the server sees the phone's internet address. It is never sent a place, a route or a name. LRCLIB's [documentation](https://lrclib.net/docs) doesn't say what it logs. Lyrics are kept in memory only: they are never saved, shared or exported. When LRCLIB doesn't know the song, or has no time for each word, Routune asks [Unison](https://unison.betterlyrics.org) too, with the title, first artist and length. Tapping a name in the credit of a Unison lyric opens Unison's website in your browser.
- **A shared video** fetches the map pieces behind the route in the same way as the street map.
- **Google Maps**, only in a build with a key, and then instead of the street map. Google then learns which parts of the map are viewed and processes them under its own [privacy policy](https://policies.google.com/privacy).
- **Google Play services** supplies the location, following the phone's own location settings.
- **Spotify's SDK**, only if you connect it. It talks to the Spotify app on the phone.

Routune sends nothing else. It doesn't download covers from the web.

## Backup

Journeys are left out of Google's cloud backup. Moving to a new phone directly, by cable or Wi-Fi, may carry them over. **If the phone is lost, so are the journeys**, unless you exported them.

## Sharing and exporting

- The shared picture and video hide both ends of the route unless you turn that off, so they don't show where you live. They are made on the phone, and go only to the app you pick. A video shows the streets around the route.
- **Save to phone** puts the video in the phone's Movies folder. Other apps with access to videos can see it there, and deleting the journey doesn't delete it.
- An export holds exact places and times and isn't encrypted. Routune says so before saving it.

## Deleting

Deleting a journey removes its route, its plays, and any songs and covers no other journey uses. **Settings > Delete all local data** removes everything and resets the settings. There is no copy to restore from.

Logs never contain places, song titles or tokens.

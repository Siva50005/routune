# Architecture

One Gradle module, one Activity, one foreground service. Data flows one way: screens call ViewModels, ViewModels call the domain, and everything that happened comes back out of the database.

```mermaid
flowchart LR
    subgraph Screens
        UI[Compose screens] --> VM[ViewModels]
    end
    VM --> LC[JourneyLifecycle]
    N[Notification buttons] --> LC
    LC -->|status| DB[(Room)]
    LC -->|start| S[LocationTrackingService]
    DB -->|open journey| S
    S --> T[JourneyTracker]
    T --> R[RouteRecorder]
    T --> P[PlayRecorder]
    GPS[LocationSource] --> R
    M[MusicSessionManager] --> P
    SP[Spotify session] --> M
    YT[YouTube Music session] --> M
    R -->|points| DB
    P -->|plays| DB
    T --> PS[PlaceSongs]
    PS -->|places| DB
    DB -->|flows| VM
```

| Package | What is in it |
|---|---|
| `domain` | Models, repository interfaces, and the rules: distance, placing songs, statistics, replay, the journey's life. Plain Kotlin |
| `data` | Room, DataStore, covers, the share picture and video, weather, lyrics, export |
| `location` | GPS source, filter, route recorder, tracker and service |
| `music` | Players, choosing between them, song changes, play recorder, live lyrics. `music/spotify` is the optional SDK |
| `maps` | One map interface over OpenStreetMap or Google Maps |
| `notifications`, `di` | The recording notification, Hilt modules |
| `presentation` | Theme, shared components, navigation, one package per feature |

Repository interfaces are the seam for a future sync. An implementation that also talks to a server could replace the Room one without the screens or the recorder noticing.

## Recording survives the app

**The database is the truth, not memory.** Pressing Start writes a journey with the status `RECORDING` and then starts the service. The service watches that row. It records while the row says `RECORDING`, waits when it says `PAUSED`, and leaves when the journey ends. A screen, a notification button and a restart all work by changing the same row through `JourneyLifecycle`.

Each GPS point is saved when it arrives and each song when it starts, so at any moment only seconds can be lost.

| What happens | What Routune does |
|---|---|
| Screen off, app swiped away | Nothing changes. The service has its own notification |
| Android ends the process and restarts the service | Recording carries on in a new segment. The gap isn't counted |
| Android ends it and doesn't restart it, or the phone reboots | On the next opening the journey is shown as cut off, to resume or finish. Finished later, it ends when it was cut off |
| Start pressed twice | The same journey opens |
| Location taken away while recording | Music is still recorded |
| Music access taken away | The route is still recorded |

GPS and music run side by side under a supervisor, and neither knows about the other.

**No background location permission.** A location service started while the app is on screen keeps its access afterwards.

## From readings to a route

`LocationFilter` drops readings that are worse than 50 m, out of order, or would need more than 90 m/s. Movement smaller than the chosen minimum, or than half the reading's own uncertainty, counts as standing still and adds no distance. After three minutes in one place, readings are taken every 20 seconds until movement returns. More than a minute without a usable reading starts a new segment.

## Placing songs

Both clocks matter. GPS readings and media reports are stamped with the since-boot clock, and `SessionClock` converts both to wall time with one fixed offset.

`SongLocator` finds where a song started:

1. Between two points up to 60 seconds apart in the same segment, it interpolates by time.
2. Otherwise it takes the nearest point within ten minutes and marks the place as approximate.
3. Otherwise the song has no place, and the app says so.

A song waits to be placed until a point *after* its start exists. Ending the journey settles any that are still waiting.

## Battery saver

Checks the position every 15 seconds instead of every 5. That is well under the 60 seconds after which a silence counts as a gap, so the route stays in one piece. *Long trips* is decided at each reading from the time recorded so far, so it also works after Android restarted the recorder.

## Routes travelled before

`isSameRoute` compares the small previews saved with each journey. Two journeys match when four fifths of each runs beside the other, within a distance that grows with the length of the route. Direction doesn't matter. Nothing is stored: matches are worked out when a recap opens, so renaming, deleting and importing never leave stale groups.

## The replay

`RouteReplay` turns a journey into one number from 0 to 1. The line, the moving dot, the camera and the covers all read that number, so they can't drift apart. Progress follows distance, not time, so waiting at a light doesn't stall the animation.

For drawing, the route is simplified and lightly smoothed. The database keeps every reading, and distance is never measured from the smoothed line.

`colourRoute` gives each stretch of the line a meaning: a step of speed, a song, an artist, or silence. The palette turns it into a colour, so the map, the picture and the video can't disagree. The line is cut exactly where a song began, and speed is measured over about 40 seconds so that one shaky reading can't colour it.

## The video

`VideoScenes` paints any moment of the video onto a canvas, and `FrameEncoder` hands each picture to the phone's own H.264 encoder through OpenGL with its exact time. A slow phone therefore takes longer, but never drops a picture. There is no sound track in the file.

## Design

Tokens are in `presentation/theme`. `GlassSurface` is the only glass in the app, and is for things that float. It blurs what is behind it on Android 12 and later. Over a map and on older versions it is almost solid, with the same shape, edge and shadow. When system animations are off, every animation shows its end state and the recap opens finished.

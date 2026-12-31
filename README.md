# Routune

**Your journey. Your soundtrack.**

Press Start when you set off. Routune draws your route, notices which songs play in Spotify and YouTube Music, and puts each one on the map where it began. When you arrive, it plays the whole trip back as an animated map with its soundtrack.

Your journeys stay on the phone. There is no account, no server, no analytics and no advertising.

## What it does

- Records a journey by GPS with the screen off or the app closed, with pause and resume
- Detects songs from Spotify and YouTube Music through Android's media sessions, or lets you add them by hand
- Replays the journey: an intro, the route drawing itself, and covers appearing where each song started. The map and the timeline follow each other
- Keeps a history you can sort, rename, share and delete, with statistics worked out only from what was recorded
- Colours the route by speed, song or artist
- Gathers the songs of a route you travel often
- Makes a picture or a silent video to share, on the phone, that can hide where you started and ended
- Adds the weather, if you want it to, and remembers whether you went by car, bike, foot or train
- Shows the line being sung while you record, if you turn lyrics on
- Saves battery on long trips
- Survives being closed by Android: nothing is recorded twice, and gaps are shown as gaps
- Dark and light, with reduced motion and large text

## Try it

You need Android 10 or newer. Android 12 or newer also shows the glass blur.

```bash
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

It builds and runs without any key. Then:

1. Allow precise location, and turn on music access when Routune asks. On Android 13 and later that switch can be greyed out for an app installed from a file. `Settings > Apps > Routune > ⋮ > Allow restricted settings` unlocks it.
2. Press **Start journey**, play something, and go for a walk.
3. To see the recap without going outside, a debug build has **Settings > Developer > Add a demo journey**. Its songs are invented, and it is marked Demo everywhere.

Streets and names come from OpenStreetMap and need no key. [Spotify's live controls](docs/INTEGRATIONS.md#spotify-app-remote-optional) are an optional extra.

## Documentation

| | |
|---|---|
| [Setup](docs/SETUP.md) | Building, keys, signing, installing |
| [Architecture](docs/ARCHITECTURE.md) | How the parts fit together, and why |
| [Integrations](docs/INTEGRATIONS.md) | Spotify, YouTube Music and maps, and what each can't do |
| [Database](docs/DATABASE_SCHEMA.md) | Tables, rules and migrations |
| [Privacy](docs/PRIVACY.md) | What is stored, where, and what never happens |
| [Changelog](CHANGELOG.md) | What changed in each version |
| [Testing](docs/TESTING.md) | Automated tests, simulated GPS, checks on a phone |
| [Development environment](docs/DEVELOPMENT_ENVIRONMENT.md) | The cloud machine and your PC |

Built with Kotlin, Jetpack Compose, Material 3, Room, Hilt, Play Services Location and MapLibre. The typeface is Inter ([licence](docs/licenses/Inter-OFL.txt)), and the icons are Google's Material Symbols (Apache 2.0). Routune is not affiliated with Spotify or Google.

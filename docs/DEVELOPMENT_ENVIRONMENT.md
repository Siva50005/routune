# Development environment

Checked on 28 December 2026. No app code exists yet.

## In short

Code is written, built and tested in the cloud. Your PC needs nothing for that. To see the app running you need an Android phone, because the cloud machine can't run an emulator.

## Claude Code skills

Claude loads these by itself when a task matches. They live in `.claude/skills/`.

**Written for Routune (9):** `android-kotlin-engineering`, `jetpack-compose-ui`, `premium-glassmorphism-ui`, `android-location-tracking`, `android-media-integration`, `spotify-android-integration`, `google-maps-android`, `android-offline-first-storage`, `android-testing-quality`

**Installed from Google (8):** `navigation-3`, `edge-to-edge`, `adaptive`, `jetpack-compose-performance`, `r8-analyzer`, `testing-setup`, `android-permissions-security`, `android-intent-security`. They are unmodified copies from [android/skills](https://github.com/android/skills), Apache 2.0. The exact commit is in `.claude/skills/THIRD_PARTY.md`.

**Looked at and left out:** community Android plugins (not from Android, Google or Anthropic, and not needed), Anthropic's `kotlin-lsp` (optional editor support), and Google's `play-policy-insights`, `android-cli` and `android-profiler`. `play-policy-insights` is worth another look before release. No MCP servers were added.

## Cloud machine

| Component | Result |
|---|---|
| Java JDK | OpenJDK 21.0.13, already there |
| Gradle | 9.9.4 through the project's wrapper, checksum-pinned. The machine's own 8.14.9 is too old |
| Android SDK | Platform 37.1 and build tools 36.0.0 installed, about 500 MB |
| Platform tools and ADB | 37.0.3 installed. No device to connect to |
| Kotlin | 2.4.21, supplied by Gradle. No separate install needed |
| Emulator | **Not available.** The machine has no hardware virtualisation (`/dev/kvm`) |
| Android Studio | Not applicable in the cloud |

The Android SDK isn't kept between cloud sessions. Reinstall it with this, which takes about 10 seconds and accepts Google's SDK licence:

```bash
./scripts/setup-android-sdk.sh
export ANDROID_HOME=/opt/android-sdk
```

The cloud environment must allow `dl.google.com`. That was added with your approval.

### What was tested

A throwaway project, which isn't part of this repository, compiled every Kotlin example in the nine skills with the versions in `gradle/libs.versions.toml`.

| Check | Result |
|---|---|
| Debug build | Passed |
| Release build with R8 shrinking | Passed (unsigned) |
| Unit tests | 14 of 14 passed |
| Lint | No errors. Its warnings: a newer Kotlin exists, and the test project has no icon |

**Not tested:** anything on a phone or emulator. That includes GPS recording, detecting songs, live maps, blur, battery use and signing in to Spotify.

## Main versions

`gradle/libs.versions.toml` is the full list. All are stable releases.

| | |
|---|---|
| Android Gradle plugin / Gradle | 9.5.3 / 9.9.4 |
| Kotlin / KSP | 2.4.21 / 2.3.16 |
| Compose BOM / Navigation 3 | 2026.12.00 / 1.2.2 |
| Hilt / Room 3 / DataStore | 2.61 / 3.0.3 / 1.3.0 |
| Play Services Location / Maps Compose | 21.4.0 / 10.1.0 |
| Android versions | Minimum 10 (API 29), target API 37 |

Kotlin 2.5.0 is out, but Hilt 2.61 fails to build with it. The build problems already found and solved are in `.claude/skills/android-kotlin-engineering/references/build-setup.md`.

Spotify App Remote 0.8.0 is a file downloaded from Spotify's GitHub, not a Gradle dependency. It isn't in this repository. Download it when work on the Spotify extra begins, and check its SHA-256 against the one in the `spotify-android-integration` skill.

## Your Windows PC

Nothing was installed or changed. Your home folder has `.android`, `.gradle` and `.jdks` folders, so some Android or Java tools may have been used there before. Their contents weren't checked.

### Recommended: a phone, without Android Studio

1. Download [SDK Platform Tools for Windows](https://developer.android.com/tools/releases/platform-tools). It is a small zip with `adb`.
2. On an Android 10 or newer phone, open Settings, About phone, and tap Build number seven times. Turn on USB debugging in Developer options.
3. Connect the phone, accept its prompt, and run `adb devices`. The phone should be listed.
4. Install a build with `adb install app-debug.apk`.

Use Android 12 or newer if you can: the glass blur needs it.

### Optional: Android Studio

[Google asks for](https://developer.android.com/studio/install) 8 GB free for Android Studio alone and 16 GB with an emulator. With 11 GB left on C:, the emulator won't fit and Studio alone would nearly fill the drive. Gradle's downloads for this project add about 4 GB on top. If you have another drive, install Studio and the SDK there, and move the caches by setting the `GRADLE_USER_HOME` and `ANDROID_USER_HOME` environment variables to folders on it. In Studio, choose Android SDK Platform 37.1 and Build Tools 36.0.0.

## What only you can do

1. **GitHub repository.** Choose or create one, so this work can be pushed.
2. **Google Maps key.** In [Google Cloud](https://console.cloud.google.com/), turn on billing and Maps SDK for Android, then create a key. Restrict it to that API and to the app's package name and SHA-1. Set a budget alert.
3. **Put keys in `secrets.properties`,** in the project's root folder. Git ignores it. Start from `local.defaults.properties`. Don't paste keys into chat.
4. **Spotify set-up,** before work on the Spotify extra begins. See below.
5. **Before release:** a signing key kept outside Git, and Play Console declarations for the location service and, for apps targeting Android 17, for precise location.

### Spotify

You chose on 28 December 2026 to add Spotify's SDK as an extra.

- Android's MediaSession detects and saves songs, for Spotify and YouTube Music alike. The user turns on notification access for this.
- Spotify's SDK adds live details and playback controls while the user is connected. Nothing from it is saved or used in a recap, because [Spotify's developer terms](https://developer.spotify.com/terms) don't allow keeping a database of its content.
- Its [policy](https://developer.spotify.com/policy) also restricts mixing Spotify content with other services. Check this again before a public release. This is a reading of the terms, not legal advice.

You will need:

1. Spotify Premium on the account that owns the developer app.
2. An app in the [Spotify dashboard](https://developer.spotify.com/dashboard), with the package name, the SHA-1 of each signing key and a redirect address.
3. Up to 5 test users, added by e-mail. More than 5 needs Spotify's approval.
4. `SPOTIFY_CLIENT_ID` and `SPOTIFY_REDIRECT_URI` in `secrets.properties`. Never put the client secret in the app.

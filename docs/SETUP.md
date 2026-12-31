# Setup

## Build

You need JDK 21 and an Android SDK with platform 37.1 and build tools 36.0.0. Android Studio is optional. Gradle comes with the project.

```bash
export ANDROID_HOME=/path/to/android-sdk     # Windows: set ANDROID_HOME, and use gradlew.bat
./gradlew :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The app builds and runs with no keys at all. Each key below switches on one extra.

## Where keys go

Copy `local.defaults.properties` to `secrets.properties` in the project's root folder and edit the copy. Git ignores `secrets.properties`. Never put a real value in `local.defaults.properties`, which is committed.

```properties
MAPS_API_KEY=your-key
SPOTIFY_CLIENT_ID=your-client-id
SPOTIFY_REDIRECT_URI=your-redirect-address
```

Build again after changing it. A key inside an APK can always be read by someone who has the APK, so its restrictions protect it, not its secrecy.

## Google Maps

Optional. Routune shows OpenStreetMap without any key. With a key, it shows Google Maps instead.

1. In [Google Cloud Console](https://console.cloud.google.com/) create a project and turn on billing. Set a budget alert.
2. Enable **Maps SDK for Android**.
3. Create an API key. Restrict it to **Android apps**, with package `com.routune.app` and the SHA-1 of every key you sign with, and to **Maps SDK for Android** only.
4. Set `MAPS_API_KEY` in `secrets.properties` and build again.

Grey map with a Google logo? The package name, SHA-1 or API restriction doesn't match, or billing is off. `adb logcat -s "Google Android Maps SDK"` names the reason.

## Spotify

Optional, and not needed to detect songs. See [Integrations](INTEGRATIONS.md#spotify-app-remote-optional).

## Signing

Google and Spotify recognise the app by its package name together with the SHA-1 of the key that signed it. Print yours with:

```bash
keytool -list -v -keystore ~/.android/debug.keystore -storepass android | grep SHA1
```

**Debug.** Each machine makes its own `~/.android/debug.keystore`. Android refuses to update an installed app with one signed by a different key, so either use the same file on every machine or uninstall first, which **erases your journeys**. Export them first.

**Release.** `./gradlew :app:assembleRelease` makes an unsigned, optimised APK. Before publishing, create an upload key, keep it and its passwords outside this repository, and add a signing configuration that reads them from `keystore.properties`, which Git ignores. Losing that key means losing the ability to update the app, unless Play App Signing holds it.

The application ID `com.routune.app` can never change once the app is published. Change it before then if you want another.

## Before publishing on Google Play

- Declare the `location` foreground service and precise location in Play Console, and explain notification access. Google reviews all three.
- Add a privacy policy. [Privacy](PRIVACY.md) has the facts for it.
- Check the weather service. Open-Meteo is free for non-commercial use only, up to 10,000 requests a day in all. An app with ads, purchases or many users needs its paid plan.
- Replace the lyrics service with a licensed one, or leave lyrics out. LRCLIB's documentation gives no rights to the lyrics it holds, and Unison doesn't allow companies or sold apps.
- Check Spotify's terms again. [Integrations](INTEGRATIONS.md#spotifys-terms) lists the open points.

## Releasing a version

1. Raise `versionCode` by one and set `versionName` in `app/build.gradle.kts`. A phone refuses an update whose code isn't higher or equal.
2. Describe it in `CHANGELOG.md`.
3. Work on a branch named after the version: `git switch -c version/1.2.3 main`. Run the tests, then `./gradlew :app:assembleRelease`, and sign with **the same key as before**. Another key can't update the installed app, and removing the app deletes its journeys.
4. Commit and push the version's branch, bring `main` up to it with `git switch main && git merge --ff-only version/1.2.3`, and push `main`.
5. Tag it: `git tag -a v1.2.3 -m "Routune 1.2.3"` and `git push --follow-tags`.

Every version keeps its branch: `version/1.0.0`, `version/1.1.0` and so on. A fix to an old version goes on that version's branch. `main` is always the newest version.

A release holds code for phones only. To run it on an emulator on a PC, add `-Proutune.emulator=true`.

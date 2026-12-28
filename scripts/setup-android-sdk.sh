#!/usr/bin/env bash
# Installs the Android SDK that Routune builds with, on Linux. Safe to run again.
# Needs: a JDK (17 or later), curl, unzip, and access to dl.google.com.
# Running this accepts Google's Android SDK licences.
set -euo pipefail

SDK="${ANDROID_HOME:-/opt/android-sdk}"
TOOLS_ZIP="commandlinetools-linux-17093898_latest.zip"
TOOLS_SHA1="004febf4fc1c08a429c3a8bb9811ce5b48c69652" # from Google's repository2-3.xml
PACKAGES=("platform-tools" "platforms/android-37.1" "build-tools/36.0.0")

# `android` replaces sdkmanager, which Google has deprecated.
ANDROID_CLI="$SDK/cmdline-tools/latest/bin/android"
if [ ! -x "$ANDROID_CLI" ]; then
  tmp="$(mktemp -d)"
  trap 'rm -rf "$tmp"' EXIT
  curl -fsSL --retry 3 -o "$tmp/tools.zip" "https://dl.google.com/android/repository/$TOOLS_ZIP"
  echo "$TOOLS_SHA1  $tmp/tools.zip" | sha1sum -c -
  unzip -q "$tmp/tools.zip" -d "$tmp"
  mkdir -p "$SDK/cmdline-tools"
  mv "$tmp/cmdline-tools" "$SDK/cmdline-tools/latest"
fi

"$ANDROID_CLI" --no-metrics --sdk="$SDK" sdk install "${PACKAGES[@]}"

echo "Android SDK ready in $SDK"
echo "Set ANDROID_HOME=$SDK if it is not set."

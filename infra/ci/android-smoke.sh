#!/usr/bin/env bash
# Disposable GitHub-hosted emulator. No accounts or microphone required.
set -euo pipefail
apk=$1
image='system-images;android-35;google_apis;x86_64'
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
export ANDROID_USER_HOME="$RUNNER_TEMP/android-user"
export ANDROID_EMULATOR_HOME="$ANDROID_USER_HOME"
export ANDROID_AVD_HOME="$ANDROID_USER_HOME/avd"
mkdir -p "$ANDROID_AVD_HOME"
sudo chown "$USER" /dev/kvm
sdkmanager "$image" emulator >/dev/null
avd="$ANDROID_AVD_HOME/calab-ci.avd"
avdmanager create avd -n calab-ci --package "$image" --force -p "$avd" <<<no
test -s "$avd/config.ini"
# Keep the emulator's index next to the explicit data path across SDK tool versions.
printf 'avd.ini.encoding=UTF-8\npath=%s\ntarget=android-35\n' "$avd" > "$ANDROID_AVD_HOME/calab-ci.ini"
emulator -list-avds | grep -Fx calab-ci
emulator -avd calab-ci -no-window -no-snapshot -no-boot-anim -no-audio -no-metrics -gpu swiftshader -camera-back none >"$RUNNER_TEMP/emulator.log" 2>&1 &
pid=$!
trap 'adb emu kill || true; kill "$pid" 2>/dev/null || true' EXIT
for _ in {1..100}; do
  kill -0 "$pid" || { tail -40 "$RUNNER_TEMP/emulator.log"; exit 1; }
  if [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; then break; fi
  sleep 3
done
[[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" == 1 ]] || { tail -40 "$RUNNER_TEMP/emulator.log"; exit 1; }
adb shell input keyevent 82
adb install "$apk"
adb shell am start -W -n ru.cramerstation.calab/.MainActivity
sleep 15
adb shell pidof ru.cramerstation.calab || { adb logcat -d -b crash | tail -50; exit 1; }
adb shell dumpsys activity activities | grep -iE 'resumed(Activity)?.*ru.cramerstation.calab'
adb install -r "$apk"
adb shell dumpsys package ru.cramerstation.calab | grep -F "versionName=$VERSION"

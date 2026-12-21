#!/usr/bin/env bash
# Disposable GitHub-hosted emulator. No accounts, microphone or third-party services required.
set -euo pipefail
apk=$1
image='system-images;android-35;google_apis;x86_64'
export PATH="$ANDROID_HOME/cmdline-tools/latest/bin:$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$PATH"
sudo chmod 666 /dev/kvm
sdkmanager "$image" emulator >/dev/null
echo no | avdmanager create avd -n calab-ci --package "$image" --force >/dev/null
emulator -avd calab-ci -no-window -no-snapshot -no-boot-anim -no-audio -no-metrics -gpu swiftshader_indirect -camera-back none >"$RUNNER_TEMP/emulator.log" 2>&1 &
pid=$!
trap 'adb emu kill || true; kill "$pid" 2>/dev/null || true' EXIT
for _ in {1..100}; do
  kill -0 "$pid" || { tail -40 "$RUNNER_TEMP/emulator.log"; exit 1; }
  if [[ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" == 1 ]]; then break; fi
  sleep 3
done
adb shell input keyevent 82
adb install "$apk"
adb shell am start -W -n ru.cramerstation.calab/.MainActivity
sleep 15
adb shell pidof ru.cramerstation.calab || { adb logcat -d -b crash | tail -50; exit 1; }
adb shell dumpsys activity activities | grep -E '(mResumedActivity|topResumedActivity).*ru.cramerstation.calab' >/dev/null
adb install -r "$apk"
adb shell dumpsys package ru.cramerstation.calab | grep -F "versionName=$VERSION"

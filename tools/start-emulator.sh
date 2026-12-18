#!/usr/bin/env bash
# Boots the "moto_g77" AVD (if not already running) and waits for boot completion.
# Usage: tools/start-emulator.sh [--window] [--wipe]
#   default: headless (-no-window). --window shows the emulator UI. --wipe does a factory reset.
# Prints the adb serial on success (e.g. emulator-5554).
set -euo pipefail
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/c/Users/diogo/AppData/Local/Android/Sdk}}"
ADB="$SDK/platform-tools/adb"
EMU="$SDK/emulator/emulator"
AVD=moto_g77
PORT=5554
SERIAL="emulator-$PORT"
LOG="$(dirname "$0")/emulator.log"

WINDOW="-no-window"; EXTRA=()
for a in "$@"; do
  case "$a" in
    --window) WINDOW="";;
    --wipe) EXTRA+=(-wipe-data);;
  esac
done

"$ADB" start-server >/dev/null 2>&1 || true
if "$ADB" devices | grep -q "^$SERIAL[[:space:]]*device"; then
  echo "Emulator already running: $SERIAL"
else
  echo "Starting $AVD (log: $LOG) ..."
  nohup "$EMU" -avd "$AVD" -port $PORT $WINDOW -no-snapshot-save -no-boot-anim \
      -gpu swiftshader_indirect -no-audio "${EXTRA[@]}" >"$LOG" 2>&1 &
fi

echo "Waiting for device..."
timeout 600 "$ADB" -s "$SERIAL" wait-for-device
for i in $(seq 1 300); do
  b=$("$ADB" -s "$SERIAL" shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')
  [ "$b" = "1" ] && break
  sleep 2
done
[ "$b" = "1" ] || { echo "Boot timed out; see $LOG"; exit 1; }
# unlock screen / keep awake while plugged in
"$ADB" -s "$SERIAL" shell input keyevent 82 >/dev/null 2>&1 || true
"$ADB" -s "$SERIAL" shell svc power stayon true >/dev/null 2>&1 || true
"$ADB" -s "$SERIAL" shell settings put global window_animation_scale 0.5 >/dev/null 2>&1 || true
echo "Boot completed: $SERIAL (Android $("$ADB" -s "$SERIAL" shell getprop ro.build.version.release | tr -d '\r'))"
"$ADB" -s "$SERIAL" shell sm list-volumes all 2>/dev/null | tr -d '\r' || true

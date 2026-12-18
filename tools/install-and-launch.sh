#!/usr/bin/env bash
# Installs the debug APK, grants media permissions, launches Galeria and takes a screenshot.
# Usage: tools/install-and-launch.sh [serial] [screenshot.png]
#   APK override: APK=path/to/app.apk tools/install-and-launch.sh
set -euo pipefail
export MSYS_NO_PATHCONV=1
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/c/Users/diogo/AppData/Local/Android/Sdk}}"
ADB="$SDK/platform-tools/adb"
SERIAL="${1:-emulator-5554}"
HERE="$(cd "$(dirname "$0")" && (pwd -W 2>/dev/null || pwd))"
SHOT="${2:-$HERE/screenshot.png}"
APK="${APK:-$HERE/../Galeria/app/build/outputs/apk/debug/app-debug.apk}"
PKG=com.galeria.app
A() { "$ADB" -s "$SERIAL" "$@"; }

[ -f "$APK" ] || { echo "APK not found: $APK (build with: cd Galeria && ./gradlew assembleDebug)"; exit 1; }
echo "Installing $APK ..."
A install -r -g "$APK"
A shell pm grant $PKG android.permission.READ_MEDIA_IMAGES 2>/dev/null || true
A shell pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null || true
A shell am force-stop $PKG
A shell am start -W -n $PKG/.MainActivity
sleep 4
A exec-out screencap -p > "$SHOT"
echo "Screenshot: $SHOT"

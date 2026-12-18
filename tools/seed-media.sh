#!/usr/bin/env bash
# Pushes tools/sample-media/* to the emulator (internal storage + SD card volume),
# sets file dates from the file name (IMG_YYYYMMDD_HHMMSS.jpg) and triggers a MediaStore scan.
# Usage: tools/seed-media.sh [serial]   (default emulator-5554)
set -euo pipefail
export MSYS_NO_PATHCONV=1   # stop Git Bash rewriting /sdcard/... paths
SDK="${ANDROID_SDK_ROOT:-${ANDROID_HOME:-/c/Users/diogo/AppData/Local/Android/Sdk}}"
ADB="$SDK/platform-tools/adb"
SERIAL="${1:-emulator-5554}"
HERE="$(cd "$(dirname "$0")" && (pwd -W 2>/dev/null || pwd))"
MEDIA="$HERE/sample-media"
A() { "$ADB" -s "$SERIAL" "$@"; }

[ -d "$MEDIA" ] || python -I "$HERE/gen-sample-media.py"

# Find the public removable (SD card) volume, e.g. /storage/1A2B-3C4D
sd_uuid() { A shell sm list-volumes public 2>/dev/null | tr -d '\r' | awk '$2=="mounted"{print $3}' | grep -v '^null$' | head -1; }
UUID="$(sd_uuid || true)"
if [ -z "$UUID" ]; then
  echo "No mounted SD volume; enabling virtual SD disk (sm set-virtual-disk true)..."
  A shell sm set-virtual-disk true || true
  for i in $(seq 1 30); do UUID="$(sd_uuid || true)"; [ -n "$UUID" ] && break; sleep 2; done
fi
if [ -n "$UUID" ]; then
  # A virtual disk may come up unformatted; partition it as portable storage if needed
  echo "SD volume: /storage/$UUID"
else
  echo "WARNING: no SD volume available; only internal storage will be seeded"
fi

push_group() { # $1 local dir, $2 remote dir
  local src="$1" dst="$2"
  A shell mkdir -p "$dst"
  for f in "$src"/*.jpg; do
    local b; b="$(basename "$f")"
    A push "$f" "$dst/$b" >/dev/null
    # name ..._YYYYMMDD_HHMMSS.jpg -> touch -t YYYYMMDDhhmm.ss
    local dt; dt="$(echo "$b" | sed -E 's/.*_([0-9]{8})_([0-9]{4})([0-9]{2})\.jpg/\1\2.\3/')"
    A shell touch -m -t "$dt" "$dst/$b" || true
    echo "  $dst/$b ($dt)"
  done
}
push_group "$MEDIA/internal_Camera"      /sdcard/DCIM/Camera
push_group "$MEDIA/internal_Screenshots" /sdcard/Pictures/Screenshots
push_group "$MEDIA/internal_Viagens"     /sdcard/Pictures/Viagens
if [ -n "$UUID" ]; then push_group "$MEDIA/sd_Camera" "/storage/$UUID/DCIM/Camera"; fi

echo "Scanning MediaStore..."
A shell content call --method scan_volume --uri content://media --arg external_primary >/dev/null || true
if [ -n "$UUID" ]; then
  VOL="$(echo "$UUID" | tr 'A-Z' 'a-z')"
  A shell content call --method scan_volume --uri content://media --arg "$VOL" >/dev/null || true
fi
sleep 2
A shell content query --uri content://media/external/images/media --projection _display_name:volume_name:relative_path:datetaken:date_modified | tr -d '\r'

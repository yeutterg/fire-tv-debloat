#!/usr/bin/env bash
# Disable the packages in packages-disable.txt on a Fire TV over ADB.
# Usage: ./debloat.sh <tv-ip>
set -u
TV="${1:?usage: ./debloat.sh <tv-ip>}"
DEV="$TV:5555"
HERE="$(cd "$(dirname "$0")" && pwd)"

adb connect "$DEV" >/dev/null
if [ "$(adb -s "$DEV" get-state 2>/dev/null)" != "device" ]; then
  echo "Not authorized. Accept the 'Allow USB debugging' prompt on the TV and re-run." >&2
  exit 1
fi

while read -r pkg _; do
  case "$pkg" in ''|\#*) continue ;; esac
  out=$(adb -s "$DEV" shell pm disable-user --user 0 "$pkg" 2>&1 </dev/null)
  if echo "$out" | grep -q "new state: disabled-user"; then
    echo "DISABLED   $pkg"
  elif echo "$out" | grep -q "protected package"; then
    echo "PROTECTED  $pkg (Fire OS refuses; block it at DNS instead)"
  else
    echo "FAILED     $pkg: $(echo "$out" | grep -v '^\s*at ' | head -1)"
  fi
done < "$HERE/packages-disable.txt"

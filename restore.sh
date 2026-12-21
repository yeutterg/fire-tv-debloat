#!/usr/bin/env bash
# Undo debloat.sh and tweaks.sh: re-enable every package and reset animations.
# Usage: ./restore.sh <tv-ip> [package]   (one package, or everything if omitted)
set -u
TV="${1:?usage: ./restore.sh <tv-ip> [package]}"
DEV="$TV:5555"
HERE="$(cd "$(dirname "$0")" && pwd)"
adb connect "$DEV" >/dev/null

if [ -n "${2:-}" ]; then
  adb -s "$DEV" shell pm enable "$2"
  exit
fi

while read -r pkg _; do
  case "$pkg" in ''|\#*) continue ;; esac
  adb -s "$DEV" shell pm enable "$pkg" </dev/null
done < "$HERE/packages-disable.txt"

for k in window_animation_scale transition_animation_scale animator_duration_scale; do
  adb -s "$DEV" shell settings put global "$k" 1.0
done
echo "Packages re-enabled, animation scales back to 1.0."

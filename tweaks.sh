#!/usr/bin/env bash
# Speed tweaks: halve animation durations and stop streaming apps idling in memory.
# Usage: ./tweaks.sh <tv-ip>
set -u
TV="${1:?usage: ./tweaks.sh <tv-ip>}"
DEV="$TV:5555"
adb connect "$DEV" >/dev/null

for k in window_animation_scale transition_animation_scale animator_duration_scale; do
  adb -s "$DEV" shell settings put global "$k" 0.5
  echo "$k=$(adb -s "$DEV" shell settings get global "$k")"
done

# Force-stop third-party apps that are running but not in the foreground.
fg=$(adb -s "$DEV" shell "dumpsys window | grep mCurrentFocus" | grep -oE 'u0 [^/ ]+' | cut -d' ' -f2)
for pkg in $(adb -s "$DEV" shell pm list packages -3 | tr -d '\r' | cut -d: -f2) com.amazon.firebat; do
  [ "$pkg" = "$fg" ] && continue
  case "$pkg" in com.spocky.projengmenu|*overlay*) continue ;; esac
  if [ -n "$(adb -s "$DEV" shell pidof "$pkg" | tr -d '\r')" ]; then
    adb -s "$DEV" shell am force-stop "$pkg" && echo "stopped $pkg"
  fi
done

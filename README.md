# fire-tv-debloat

Notes and scripts for stripping ads, tracking and bloat from a TCL Fire TV over ADB, without root.

Everything here is reversible. Nothing is deleted from the TV: packages are disabled for the current user and can be re-enabled, or a factory reset undoes it all.

## Tested on

| | |
|---|---|
| TV | TCL 58" Fire TV, model `58S571F` (`AFTDEC012E`, device `ginza`) |
| OS | Fire OS 8.1.8.6 (Android 11, 32-bit ARM, MediaTek) |
| Build | `RS8186/3975`, security patch 2025-12-01 |
| RAM | 1.8 GB |
| Audio | Sonos Beam (Gen 2, model `S31`, software 98.1) on HDMI eARC |
| Remote | Amazon Fire TV Remote over Bluetooth |
| Launcher | Quiet (in [`launcher/`](launcher/)); Projectivy Launcher 4.74 was tried first and later uninstalled |

Other Fire OS 8 TVs should behave similarly, but package names vary by model. Check with `adb shell pm list packages` first.

## What this does

1. Disables 24 Amazon packages: content recognition, ad services, telemetry, unused Amazon apps and promos. See [`packages-disable.txt`](packages-disable.txt).
2. Halves system animation durations.
3. Replaces the home screen, first with [Projectivy Launcher](https://github.com/spocky/miproja1) and then with Quiet, a small launcher in this repo. See "Which home screen" below for the trade-off.
4. Turns off the TV's data collection settings.
5. Blocks ad and tracking domains at the router.

Kept on purpose: Alexa, Prime Video, the Appstore, AirPlay, casting, Silk, third-party streaming apps, and Fire OS updates.

## Setup

On the Mac:

```sh
brew install android-platform-tools
```

On the TV:

1. Settings > Device & Software > About. Highlight the first entry in the list and press Select 7 times.
2. Go back one level, open Developer Options, turn on ADB Debugging.
3. Find the TV's IP address under Settings > Network (or About > Network).
4. Run any script below, then accept the "Allow USB debugging" prompt on the TV. Tick "Always allow from this computer".

## Scripts

```sh
./debloat.sh <tv-ip>            # disable everything in packages-disable.txt
./tweaks.sh <tv-ip>             # animations to 0.5x, stop idle background apps
./restore.sh <tv-ip>            # re-enable everything, animations back to 1.0
./restore.sh <tv-ip> <package>  # re-enable one package
```

## Protected packages

Fire OS 8.1.8.6 refuses to disable or uninstall these ("Cannot disable a protected package"):

- `com.amazon.ftvads.deeplinking`
- `com.amazon.device.metrics`
- `com.amazon.device.logmanager`
- `com.amazon.device.crashmanager`

The workaround is DNS blocking, below.

## Privacy settings

These are synced with Amazon, so change them in the TV's own menu instead of writing the settings database directly.

Settings > Preferences > Privacy Settings:

- Device Usage Data: Off
- Collect App and Over-the-Air Usage Data: Off
- Interest-based Ads: Off

## DNS ad blocking

Enabled the router's built-in ad blocking for the TV (a UniFi gateway here; the menu location varies by version). Verified from the TV with `adb shell ping -c1 <domain>`; blocked domains resolve to `127.0.0.1`.

| Domain | Result |
|---|---|
| `doubleclick.net` | blocked |
| `*.amazon-adsystem.com` | blocked |
| `device-metrics-us.amazon.com` | blocked |
| `unagi-na.amazon.com` | not blocked by the default list |

This does not remove video ads inside streaming apps. Those are stitched into the stream by each service.

## Autoplay previews inside apps

Each app has its own switch, changed in the app with the remote (no ADB shortcut). As found in December 2026:

| App | Where | Result |
|---|---|---|
| Prime Video | Settings > Autoplay > Video | Off |
| Hulu | Settings > Settings > Autoplay Previews | Off |
| YouTube | Settings > Previews | Off |
| Paramount+ | Settings > Video > Preview Audio | Off. There is no switch for the preview video itself |
| Peacock | None in the TV app; it points to peacocktv.com | Unchanged |

## Which home screen

| | Amazon home | Projectivy |
|---|---|---|
| Continue Watching row | Yes, one press resumes the title | No (see "Limits found") |
| Ads | Banner at the top and a Sponsored row remain, even with DNS blocking | None |
| Layout | Fixed. Continue Watching was the sixth row down | Fully customizable |

Current state of the test TV: Quiet (below) is the default. Projectivy was uninstalled once Quiet worked. Amazon home is still installed as the fallback, with autoplay off (Settings > Preferences > Featured Content > Allow Video Autoplay and Allow Audio Autoplay: Off).

While Projectivy's override is on, it also pulls focus back from the Appstore when that is opened over ADB. To install an app, switch to Amazon home, install from its search, then switch back. The override survives a reboot.

Switch to Projectivy:

```sh
adb -s <tv-ip>:5555 shell settings put secure enabled_accessibility_services \
  com.spocky.projengmenu/com.spocky.projengmenu.services.ProjectivyAccessibilityService
adb -s <tv-ip>:5555 shell settings put secure accessibility_enabled 1
```

Switch back to Amazon home:

```sh
adb -s <tv-ip>:5555 shell settings delete secure enabled_accessibility_services
adb -s <tv-ip>:5555 shell settings put secure accessibility_enabled 0
```

## Quiet, a custom launcher

[`launcher/`](launcher/) holds a minimal open-source home screen built for this TV: a photo background from up to five iCloud Shared Albums, the time, a settings gear, a backlight button that also follows the time of day, in-progress titles and recent apps. It is the current home screen on the test TV. See its README.

## Projectivy Launcher

No longer installed on the test TV; these notes are kept for anyone who prefers it.

Fire OS does not allow choosing a default home app, so Projectivy uses an accessibility service to catch the Home button. Amazon's launcher stays installed as the fallback.

```sh
# Download the APK from https://github.com/spocky/miproja1/releases and verify its checksum.
adb -s <tv-ip>:5555 install ProjectivyLauncher-<version>.apk
adb -s <tv-ip>:5555 shell settings put secure enabled_accessibility_services \
  com.spocky.projengmenu/com.spocky.projengmenu.services.ProjectivyAccessibilityService
adb -s <tv-ip>:5555 shell settings put secure accessibility_enabled 1
adb -s <tv-ip>:5555 shell am start -n com.spocky.projengmenu/.ui.home.MainActivity
```

Then in Projectivy:

- Settings > General > Override current launcher: On
- Settings > Appearance > Wallpaper > Launcher wallpaper: None (dark background)
- Edit categories > TV Apps: Grid off (single sliding row), Show title off, Size M, Sort: Last used
- Edit categories > TV Apps > Manage apps: Amazon Luna off
- Edit categories > every other category (Mobile Apps, Settings, Display, Applications, System, About): Visible off
- During onboarding: allowed "read TV listings", declined notification access and usage reporting

The result is a plain black screen with one row of app tiles, most recently opened first. Scroll sideways for the rest.

To switch back, turn off the override or run `adb shell pm uninstall com.spocky.projengmenu`.

Do not `am force-stop com.spocky.projengmenu`. Android switches off a force-stopped app's accessibility service, so the Home button falls back to Amazon's launcher until the two `settings put secure` commands above are run again.

### Limits found

- **Continue watching row:** Projectivy's Watch Next channel is on, but Prime Video does not feed it. Tested by resuming an in-progress episode for about five minutes and returning Home: no Watch Next row appeared. `adb shell content query` cannot answer this, because the shell user only sees its own rows.
  - Why: Fire TV builds of the streaming apps report watch progress through Amazon's Fire TV Integration SDK instead. On this TV, Hulu, Disney+ and Tubi link `com.amazon.tv.developer.sdk.personalization`; Peacock and Paramount+ link `com.amazon.tv.developer.sdk.content`. That data feeds the Continue Watching row on Amazon's own home screen.
  - Amazon's copy of the TV provider (`content://amazon.media.tv`) needs `com.amazon.providers.tv.permission.READ_EPG_DATA`, which is `signature|privileged|amazon`, so a sideloaded launcher cannot hold it.
  - Logs do not help: Prime Video logs playback event names (`START_PLAYBACK`, `RESUME_PLAYBACK`) but no title or content ID.
  - Apps that also write Android's standard Watch Next list would still show up; each has to be tested by playing something. Others have seen the same split on Fire OS, see [couch-tv issue 183](https://github.com/Seagey/couch-tv/issues/183).
- **Amazon home layout:** row order, the top banner and the Sponsored row are server-driven, with no on-device setting. The launcher (version 7331000.1, the 2026 redesign) stores `launcher.isBurtonEnabled=true` in secure settings; setting it to `false` does nothing, because the launcher is a protected package that cannot be force-stopped and it rewrites the flag to `true` on the next boot.
- **Soundbar volume lag:** with a soundbar on HDMI eARC, volume presses are relayed TV to soundbar over HDMI-CEC. Fire OS will not let the remote control an ARC-connected soundbar by infrared instead: Equipment Control > Add Equipment > Soundbar answers "Setup is not required" and only offers manual setup for optical connections.
- **Photo folder wallpaper:** the Folder and Media file wallpaper sources need Projectivy Premium.
- **Updates:** a Fire OS update can re-enable packages or break the launcher override. Re-run the scripts if so.

## Caveats

- No root and no custom firmware. The bootloader is locked.
- Disabling Amazon Music may break "Alexa, play music".
- Ad blocking occasionally breaks playback in ad-supported apps. Add an exception if one stalls.

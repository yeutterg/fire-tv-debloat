# Quiet

A minimal home screen for Fire TV, written for the TV in this repo (TCL 58S571F, Fire OS 8.1.8.6, 1.8 GB RAM).

What is on screen:

- A photo from up to five iCloud Shared Albums as the background (black if no album is set).
- The time, a settings gear and a backlight button, top right. Select the sun, then Up and Down change the TV's backlight in steps of 10; Back or Select closes it. See [Backlight](#backlight).
- A row of in-progress titles. Hidden when there are none.
- A row of the eight most recently opened apps, ending in an All Apps tile.

That is all. No ads, no recommendations, no network calls except to iCloud for the album.

## Why it is light

- Plain Java against the Android framework. No Gradle, no libraries, no Kotlin runtime.
- The APK is about 46 KB.
- App artwork is stored at tile size rather than at each app's full banner size.
- Measured on this TV: about 91 MB while on screen with a photo, about 44 MB while another app is in front.
- App artwork is cached once per process, and the rows are rebuilt only when their contents change.
- One background photo is held in memory, two during a crossfade, none while another app is in front.
- At most 15 photos are stored, each cropped to exactly screen size, about 6 MB.
- No timers run while another app is in front.

## Build

Needs only the Android SDK command-line build tools and a JDK:

```sh
ANDROID_SDK=/path/to/android-sdk ./build.sh
```

This writes `build/quiet.apk`, signed with a key it creates on first run at `~/.config/quiet-launcher/release.keystore`. Keep that file: updates must be signed with the same key.

## Install

```sh
TV=<tv-ip>:5555
P=dev.quiet.launcher
adb -s $TV install -r build/quiet.apk

# Recent apps: let it read when each app was last used (covers apps opened by voice).
adb -s $TV shell appops set $P GET_USAGE_STATS allow

# In-progress titles: Android's Watch Next list, plus what apps report as now playing.
adb -s $TV shell pm grant $P android.permission.READ_TV_LISTINGS
adb -s $TV shell pm grant $P com.android.providers.tv.permission.READ_EPG_DATA
adb -s $TV shell cmd notification allow_listener $P/$P.MediaWatchService

# Make the Home button open it.
adb -s $TV shell settings put secure enabled_accessibility_services $P/$P.HomeKeyService
adb -s $TV shell settings put secure accessibility_enabled 1
```

To go back to the stock home screen:

```sh
adb -s $TV shell settings delete secure enabled_accessibility_services
adb -s $TV shell settings put secure accessibility_enabled 0
```

## Background albums

In Photos, open a Shared Album, turn on Public Website, and copy the link. Then either open the gear > Add a photo album on the TV and enter the part after the `#`, or send it over ADB:

```sh
adb -s $TV shell am start -n dev.quiet.launcher/.SettingsActivity --es album "'<album link>'"
```

Up to five albums can be added, each the same way. Photos are picked at random from all of them together, so a larger album shows up more often. Selecting an album in the gear menu removes it.

The albums are not copied to the TV, and only landscape photos are used (portraits lose too much when cropped to a TV screen). Quiet keeps 15 photos at a time, each cropped and shrunk to exactly screen size (about 6 MB in total), and every 12 hours replaces them with another random 15. The background changes every 12 seconds, and no photo is held in memory while another app is in front. This uses the same unauthenticated endpoints as an album's public web page, which Apple does not document and could change.

## Backlight

The sun button and the time-of-day setting change the TV's real backlight, the same value as Settings > Display & Sounds > Picture Settings > Apps & Video > Backlight.

- **By time of day** (gear > Backlight by time of day, on by default): 100 from 7 am, 50 from 6 pm. It is applied when the home screen comes to the front and once per change of period, so a level picked with the sun button lasts until the next morning or evening. The hours and levels are constants at the top of `Backlight.java`.
- **It covers apps and the home screen in standard dynamic range.** The TV keeps separate picture settings for each HDMI input and for HDR, and those are not touched.
- **Quiet cannot read the current level**, so the slider shows the last level Quiet set.

How it works: Android's own brightness setting does nothing on this TV. The backlight belongs to MediaTek's picture service, which only accepts system apps, and Amazon's picture screens cannot be opened by other apps either. But the TV's settings app (`com.amazon.tv.settings.mediatek`) exposes a service, `MtkConfigSettingsProvider`, that any app may bind, and it passes requests on to the picture service. Quiet sends it the request the Backlight slider sends: setting `pq_backlight_id`, value 0 to 100. This was found on Fire OS 8.1.8.6 on the TCL 58S571F; another model or a later update may not have it, in which case the button does nothing.

## Limits

- **In-progress titles depend on each app.** A title appears only if the app publishes to Android's Watch Next list or reports a real title while playing. Prime Video on Fire OS does neither (it reports only "PrimeVideo"), so its shows cannot appear.
- **Selecting a title opens the app**, and jumps straight to the episode only for Watch Next entries that carry a link.
- **The Home button override is an accessibility service**, as with other Fire TV launchers. It handles only the Home key and the stock home screen appearing, and reads no screen content. A Fire OS update could stop it working.
- Holding Home no longer opens Amazon's quick panel while the override is on.

## Permissions

| Permission | Used for |
|---|---|
| Internet | Fetching the album from iCloud |
| Usage access | Sorting apps by last opened |
| TV listings | Reading the Watch Next list |
| Notification listener | Android's gate for reading what is playing. Notifications themselves are never read |
| Accessibility service | The Home button |

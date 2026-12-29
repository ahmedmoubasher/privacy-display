# Privacy Display

An Android overlay that dims the screen with a pattern so the person sitting next to you cannot
read it. Touch keeps working: the overlay is a `TYPE_APPLICATION_OVERLAY` window with
`FLAG_NOT_FOCUSABLE` and `FLAG_NOT_TOUCHABLE`, so it only draws.

Kotlin, `minSdk 26`, `targetSdk 35`, no third-party libraries, no `INTERNET` permission.

## Features

- **On/off switch** and a shortcut button to the "Display over other apps" permission.
- **Dim level** 0–70 %.
- **Patterns** (none, grid, dots, diagonal lines, hexagons) with a **density** slider.
- **Foreground service** with an ongoing notification and a **Stop** action.
- **Quick Settings tile** to toggle the overlay without opening the app.
- **Auto-start after reboot**, off by default (`BOOT_COMPLETED`).
- **Per-app mode**: pick apps from a list; the overlay shows only while one of them is in the
  foreground (`UsageStatsManager`, `PACKAGE_USAGE_STATS`) and goes away when you leave it.
- Hides itself over the app's own UI and over system permission dialogs, and re-adds itself on
  rotation or screen-size changes.
- Settings live in `SharedPreferences`. No ads, no tracking.

## Permissions

| Permission | Why |
| --- | --- |
| `SYSTEM_ALERT_WINDOW` | Draw the overlay. Granted from Settings. |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | Keep the overlay alive with a notification. |
| `POST_NOTIFICATIONS` | Show the ongoing notification (Android 13+). |
| `PACKAGE_USAGE_STATS` | Per-app mode only; granted from Settings → Special access → Usage access. |
| `RECEIVE_BOOT_COMPLETED` | Optional auto-start. |

## Build

GitHub Actions builds the APK on every push to `main` (`.github/workflows/build.yml`): JDK 17,
Gradle 8.7, `gradle assembleDebug`; the APK is uploaded as a workflow artifact and attached to a
`build-<run number>` release. There is no Gradle wrapper in the repo, the workflow installs Gradle.

Locally: `gradle assembleDebug` with an Android SDK that has platform 35.

## Install

Download `privacy-display-debug.apk` from the latest release and install it (allow install from
unknown sources). Open the app, grant "Display over other apps", then flip the switch.

## Layout

```
app/src/main/java/com/privacydisplay/
  MainActivity.kt        settings UI
  OverlayService.kt      foreground service, overlay window, per-app polling
  OverlayView.kt         canvas drawing of the dim layer and pattern
  OverlayPattern.kt      pattern definitions
  PerAppActivity.kt      app list for per-app mode
  UsageAccessHelper.kt   usage-access check and foreground app lookup
  PrivacyTileService.kt  Quick Settings tile
  BootReceiver.kt        optional auto-start
  Prefs.kt               SharedPreferences wrapper
```

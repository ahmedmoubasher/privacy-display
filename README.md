# Privacy Display

An Android overlay that dims the screen with a pattern so the person sitting next to you
cannot read it. Touch keeps working: the overlay is a `TYPE_APPLICATION_OVERLAY` window with
`FLAG_NOT_FOCUSABLE` and `FLAG_NOT_TOUCHABLE`, so it only draws.

Kotlin, `minSdk 26`, `targetSdk 35`, no third-party libraries, no internet permission.

## Features

- **On/off switch** and a shortcut button to the "Display over other apps" permission.
- **Dim level** 0–70 %, applied to a black layer.
- **Patterns**: none, grid, dots, diagonal lines, hexagons, with a **density** slider.
- **Foreground service** with an ongoing notification and a **Stop** action.
- **Quick Settings tile** to toggle the overlay without opening the app.
- **Auto-start after reboot**, off by default (`BOOT_COMPLETED`).
- **Per-app mode**: pick apps from a list; the overlay appears only while one of them is in the
  foreground (`UsageStatsManager`, `PACKAGE_USAGE_STATS`) and disappears when you leave it.
- Hides itself over this app's own UI and over system permission dialogs, and re-adds itself on
  rotation or screen-size changes.
- Settings live in `SharedPreferences`. No ads, no tracking, no `INTERNET` permission.

## Permissions

| Permission | Why |
| --- | --- |
| `SYSTEM_ALERT_WINDOW` | Draw the overlay. Granted from Settings. |
| `FOREGROUND_SERVICE` / `FOREGROUND_SERVICE_SPECIAL_USE` | Keep the overlay alive with a notification. |
| `POST_NOTIFICATIONS` | Show the ongoing notification (Android 13+). |
| `PACKAGE_USAGE_STATS` | Per-app mode only; granted from Settings → Special access → Usage access. |
| `RECEIVE_BOOT_COMPLETED` | Optional auto-start. |
| `QUERY_ALL_PACKAGES` | List launchable apps in per-app mode. |

## Build

The APK is built by GitHub Actions on every push to `main`
(`.github/workflows/build.yml`): JDK 17, Gradle 8.7, `gradle assembleDebug`, the APK is uploaded
as a workflow artifact and attached to a `build-<run number>` release.

Locally: `gradle assembleDebug` with an Android SDK that has platform 35 installed.

## Install

Download `privacy-display-debug.apk` from the latest release and install it (allow install from
unknown sources). Then open the app, grant "Display over other apps", and flip the switch.

## Layout

```
app/src/main/java/com/ahmedmoubasher/privacydisplay/
  MainActivity.kt        settings UI
  OverlayService.kt      foreground service, overlay window, per-app detection
  OverlayView.kt         canvas drawing of the dim layer and pattern
  AppPickerActivity.kt   app list for per-app mode
  BootReceiver.kt        optional auto-start
  OverlayTileService.kt  Quick Settings tile
  Prefs.kt               SharedPreferences wrapper
```

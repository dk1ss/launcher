# Launcher

A custom home screen for Android TV, built for a Sony Bravia (Android TV 9).
No ads, no recommendations, just your apps in an Apple TV-style layout.

![Home screen](docs/screenshots/home.jpg)

| Background follows the selected app | Side panel (long-press OK) |
|---|---|
| ![Home screen with Prime Video selected](docs/screenshots/home-2.jpg) | ![Side panel](docs/screenshots/panel.jpg) |

*Screenshots taken on the TV with `adb shell screencap`. The panel is in German because the TV is set to German.*

## Features

- **Grid of 5 apps per row:** app banners are loaded in the highest available resolution, so they stay sharp.
- **Dynamic background:** the banner of the selected app is shown heavily blurred and cross-fades smoothly when the selection changes. Subtle noise prevents color banding.
- **Focus effects:** the selected tile lifts with a shadow and a soft glare, and "bumps" briefly at the edge of the grid, like on Apple TV.
- **HDMI inputs as tiles:** devices that report their name over HDMI-CEC show up by name. Since Sony reports every port as "connected", only HDMI 1 is shown by default.
- **Google TV-style side panel:** move, hide and inspect apps entirely with the remote.
- **Apps button remapped:** Sony normally sends the Apps button to Settings. A small accessibility service redirects it to the launcher without reading any screen content.
- **Localized:** English by default, German when the TV is set to German.
- **No external libraries:** plain Android SDK in Java.

## Tech

| | |
|---|---|
| Language | Java 17 |
| Min / target SDK | 26 / 34 |
| Main file | `app/src/main/java/de/david/launcher/MainActivity.java` |

## Build and install

The step-by-step guide (building, preparing the TV, installing over ADB, setting it as the home screen) is in [GUIDE.md](GUIDE.md).

Short version:

```
adb connect <tv-ip-address>
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb shell pm disable-user --user 0 com.google.android.tvlauncher
```

To undo: `adb shell pm enable com.google.android.tvlauncher`

## How it was made

I built this project together with [Claude](https://claude.ai) as a coding partner. I set the requirements, tested every version on the actual TV, tracked down bugs with `adb logcat`, and refined the design over several versions, from a plain app list to the current Apple TV-style layout.

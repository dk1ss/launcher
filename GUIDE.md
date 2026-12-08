# MyLauncher – Guide

A simple home screen for a Sony Bravia (Android TV 9): just your apps, no ads, no recommendations.

**Remote control**
- **OK** → launch app
- **Long-press OK** (or the Menu key) → move, hide or open app info
- **"Settings" tile** (last in the grid) → system settings and hidden apps

---

## 1. Build the app (on a PC, about 20 minutes the first time)

1. Install **Android Studio**: https://developer.android.com/studio
2. Android Studio → **Open** → select the `MyLauncher` folder.
   The first time, it downloads a few things. Wait until nothing is loading at the bottom.
3. In the menu: **Build → Build App Bundle(s) / APK(s) → Build APK(s)**
4. When "APK(s) generated" appears at the bottom right, click **locate**.
   The file is called `app-debug.apk`.

## 2. Prepare the TV

1. Open **Settings → Device Preferences → About**.
2. Press **"Build" 7 times** in a row until "You are now a developer" appears.
3. Go back → **Developer options** → turn on **USB debugging**
   (on some models also **Network debugging / ADB over network**).
4. Note the TV's IP address:
   **Settings → Network** (or About → Status), e.g. `192.168.1.45`.

## 3. Install the app on the TV

ADB comes with Android Studio. Open the **Terminal** at the bottom of Android Studio and run
(replace the IP with yours):

```
adb connect 192.168.1.45
```

The TV asks for permission → **Allow** (tick "Always allow").

```
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

When it says "Success", the launcher is installed.

> If `adb` isn't found: on Windows it's usually at
> `%LOCALAPPDATA%\Android\Sdk\platform-tools\adb`, on a Mac at `~/Library/Android/sdk/platform-tools/adb`.

## 4. Set it as the home screen

Press the **Home** button. If a chooser appears, pick **MyLauncher → Always**.

Sony TVs often show **no** chooser and keep opening the stock home screen.
In that case, **disable** (don't uninstall!) the Google home screen:

```
adb shell pm disable-user --user 0 com.google.android.tvlauncher
```

After that, the Home button opens MyLauncher.

**To undo** (everything back to how it was):

```
adb shell pm enable com.google.android.tvlauncher
```

## 5. Optional: remove bloatware

Preinstalled apps you never use can be disabled the same way. To see the list:

```
adb shell pm list packages
```

Disable / re-enable:

```
adb shell pm disable-user --user 0 PACKAGE_NAME
adb shell pm enable PACKAGE_NAME
```

**Do not** disable anything with `sony.dtv`, `tvsettings`, `tvinput`, `packageinstaller`
or `gms` in its name: the TV needs those to work.
When in doubt, just **hide** the app in MyLauncher instead of disabling it.

## If something goes wrong

- TV is stuck / Home doesn't work: `adb shell pm enable com.google.android.tvlauncher`
- Remove the launcher: `adb uninstall de.david.launcher`
- Last resort: **Settings → Apps → MyLauncher → Uninstall**

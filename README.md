# GadgetLauncher

A free, portrait-only Android launcher based on [Olauncher](https://github.com/tanujnotes/Olauncher). Choose your own favourites, put a photo behind them and slide your thumb along the right edge to reach everything else.

[Download GadgetLauncher v7.0.5 for Android](https://github.com/hermes-gadget/GadgetLauncher/releases/download/v7.0.5/GadgetLauncher-v7.0.5.apk) · [Release notes and checksums](https://github.com/hermes-gadget/GadgetLauncher/releases/tag/v7.0.5)

Install the APK over v7.0.4 to keep your favourites, widgets and settings. [See the editors](docs/personal-launcher.md#screens-from-the-fork) or [preview the swipe between Home and All apps](docs/screenshots/swipe.webp).

| Home | Browsing by letter | Launcher settings |
| --- | --- | --- |
| ![Text-only home](docs/screenshots/home.png) | ![Alphabet gesture](docs/screenshots/wave.png) | ![Launcher settings](docs/screenshots/settings.png) |

## Start here

1. Open **GadgetLauncher** and tap **Set as default launcher**. Select GadgetLauncher in Android’s Home app picker.
2. Tap **Add favourite** and choose up to eight apps, folders or pinned shortcuts. Drag the handles to reorder them, then tap **Done**. To make changes later, tap the gear and choose **Edit favourites**.
3. Flick up on Home to browse **All apps**. Pull down from the top of the list to bring favourites back. A short, slow pull lets you peek and let go to stay where you were. You can also swipe from the left edge or tap the star to go home.
4. Slide along the alphabet on the right. Your letter stays in place when you let go. Tap the magnifying glass to type just above the keyboard.
5. Tap the gear for **Launcher settings**. Under **Appearance**, choose **Accent colour**, **Text and icons**, **Themes** or **Wallpaper**. Swipe in from either edge to go back one menu. Search uses the home wallpaper tint until you enable **Dim wallpaper in app search**.
6. Under **Home widgets**, add a widget above or below your favourites. Every favourite you choose stays on Home, even with a widget. If it feels crowded, uncheck apps in **Edit favourites** or turn off **Clock and date**. **Automatic** hides the separate clock when a built-in panel already shows the time.
7. To remove a widget, press and hold it, release, then tap **Remove widget**. In a stack, this removes only the one showing. Hold and drag vertically to resize.

Holding the search icon or an empty area of Home opens the same **Launcher settings** as the gear. Under **Home screen**, open **Folders** to manage folders or **Home layout → Use Monochrome** to try the two swipeable panels from the walkthrough. **Restore previous layout** brings back your previous styling.

Open **Clock and date** to preview the time, date, battery percentage and clock font. Choose **Wallpaper** to pick a photo or colour, crop the photo and check the tint against your favourites. In either editor, tap **Save** to apply or go back to discard. **Text and icons** previews your own app labels and applies changes as you go.

Under **Gestures**, use **Tap button** and **Swipe up on button** to give the search icon two different shortcuts. Tap **Swipe left** or **Swipe right** and select an app or **None**. Under **Focus**, choose which apps should trigger a reminder or a three-second pause before opening.

Swipe right on an app to get its shortcuts, notifications, widgets and related apps. Hold a favourite to rename, replace or remove it. Choose **＋ Folder** in the favourites editor to group apps together. For optional suggestions, choose eligible apps in **Home layout → Often used**. Find the agenda, weather and notification previews under **At a glance**. There are no ads, upgrades or subscriptions.

See the [product brief, research, video notes and verification](docs/personal-launcher.md) for the remaining controls, privacy details and differences from Niagara. Try the [sample theme catalogue](docs/example-themes.json) from **Themes → Open theme file**.

## Build

Use JDK 17, the Android SDK with platform 36 and the included Gradle wrapper. Point `ANDROID_HOME` at the SDK or set `sdk.dir` in `local.properties`. The minimum Android version is 7.0 (API 24).

For a personal install, run

```sh
./gradlew :app:assemblePersonal
```

Open `app/build/outputs/apk/personal/app-personal.apk` on the phone. This optimised build uses R8 and the local Android development signing key. Its package is `app.olauncher.personal`, so it can live alongside the store version. Use the same package and signing key for future updates. Android keeps settings separate between package IDs.

To run the automated checks and build a debuggable copy, run

```sh
./gradlew :app:assembleDebug :app:testDebugUnitTest :app:lintDebug
```

The first test run downloads Robolectric images for Android 7 and 14. Run Gradle with JDK 21 to include the additional Android 16 gesture tests. The development APK is `app/build/outputs/apk/debug/app-debug.apk`, with the package `app.olauncher.debug`.

```sh
./gradlew :app:assembleRelease
```

The release build uses R8 and produces an unsigned APK with the original `app.olauncher` package ID. Choose a unique ID and your own release signing key before distributing a separate fork.

## Credits

Based on Olauncher v6.11.5 by [Tanuj and contributors](https://github.com/tanujnotes/Olauncher). Distributed under the [GNU GPL v3](LICENSE). This is an independent fork. Niagara Launcher, third-party icon packs and KWGT are separate products. Optional weather is provided by [Open-Meteo](https://open-meteo.com/).

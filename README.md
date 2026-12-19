# Olauncher Personal

A free, portrait-only Android launcher based on [Olauncher](https://github.com/tanujnotes/Olauncher). Choose your own favourites, put a photo behind them and slide your thumb along the right edge to reach everything else.

| Everyday home | Monochrome | One-handed browsing |
| --- | --- | --- |
| ![Everyday home](docs/screenshots/home.png) | ![Monochrome home](docs/screenshots/weekday.png) | ![Alphabet gesture](docs/screenshots/wave.png) |

## Start here

1. Open **Olauncher Personal**. Tap **Add favourite**, select apps, folders or pinned shortcuts and drag the handles into the order you want. Tap **Done**. The examples above use test selections. See [first open](docs/screenshots/start.png) and [the default look with five apps](docs/screenshots/default.png).
2. Tap the lower-right button to search. Swipe up on it to browse all apps. Slide the right edge to jump by letter. The star takes you home.
3. Hold the button to open **Personalise**. Under **Home layout**, try **Use Monochrome** for the two swipeable panels from the walkthrough. **Restore previous layout** brings back your previous styling.
4. Choose **Wallpaper** for a photo or a solid colour. Adjust darkness separately under **Appearance → Wallpaper tint**. There is no wallpaper feed.
5. Hold empty space for **Launcher settings**. Use the default launcher control there to open Android’s Home app picker. You can switch back through Android’s default apps settings.

Swipe right on an app to get its shortcuts, notifications, widgets and related apps. Hold a favourite to rename, replace or remove it. Choose **＋ Folder** in the favourites editor to group apps together. For optional suggestions, choose eligible apps in **Home layout → Often used**. The agenda, weather, notification replies and time reminders have their own controls. There are no ads, upgrades or subscriptions.

See the [product brief, research, video notes and verification](docs/personal-launcher.md) for the remaining controls, privacy details and differences from Niagara. Try the [sample theme catalogue](docs/example-themes.json) from **Personalise → Appearance → Themes → Open theme file**.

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

The first test run downloads Robolectric images for Android 7 and 14. The development APK is `app/build/outputs/apk/debug/app-debug.apk`, with the package `app.olauncher.debug`.

```sh
./gradlew :app:assembleRelease
```

The release build uses R8 and produces an unsigned APK with the original `app.olauncher` package ID. Choose a unique ID and your own release signing key before distributing a separate fork.

## Credits

Based on Olauncher v6.11.5 by [Tanuj and contributors](https://github.com/tanujnotes/Olauncher). Distributed under the [GNU GPL v3](LICENSE). This is an independent fork. Niagara Launcher, third-party icon packs and KWGT are separate products. Optional weather is provided by [Open-Meteo](https://open-meteo.com/).

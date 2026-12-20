# GadgetLauncher

**Product brief and market research · 18–20 December 2026**

Build a free, portrait-only Android launcher on the existing Olauncher codebase. Aim for the ease of reaching apps with one thumb that Ben likes in Niagara. The first screen should feel like his phone as soon as he chooses a wallpaper and a handful of favourites.

## What Ben asked for

| Decision | What it means for the product |
| --- | --- |
| Start with Olauncher | Keep the existing Android project and preserve useful behaviour such as app search, shortcuts, hidden apps and existing favourite assignments. |
| Get close to Niagara, with our own spin | Use Niagara’s screenshots, navigation and feature set as the reference. Develop our own visual identity and implementation. |
| Everything is free | Include equivalents of both Niagara Free and Pro features. No subscriptions, paid unlocks, ads or upgrade pitches. A missing feature belongs on the backlog. |
| Make it personal and opinionated | Choose strong defaults. Add or cut settings as needed. Keep the things Ben uses easy to change. |
| “Just make them selectable” | Ben chooses which apps and routines get priority. Never assume a favourite based on his job, installed apps or usage. |
| Return to Olauncher’s typography | Use light, readable labels with no icons by default. The earlier small-icon preference remains available in **Text and icons**. |
| Keep Home still while using the index | Reserve both edges on Home and the right edge in the app list. Swiping from the left edge of search returns home. Keep the selected section where the finger left it. |
| Let the list follow your thumb | Slide up to reveal All apps. Pull down through the top of the list to bring favourites back in one gesture. Use a short flick to finish in either direction. Keep the wallpaper still and use directional slides between screens. |
| Keep Home still when it’s already showing | Leave the bottom gesture area to Android. Draw the wallpaper behind the navigation bar without an extra grey strip. Repeating Home should leave the current scroll position and widgets alone. |
| Go back one menu at a time | Swipe inward from either screen edge in settings and submenus. Pressing Home closes all menus. |
| Keep All apps clear | Start with the app list. Show the field above the keyboard only when searching. Keep folder management in **Launcher settings → Folders**. |
| Make widget removal obvious | Press and hold the visible widget, then tap **Remove widget** in the first menu. Keep the rest of the stack intact. |
| Keep the controls easy to reach | Put a settings gear beside the outline magnifying glass. Offer Material 3 menus, a selectable accent and a separate search dimming switch. |
| Keep one settings screen | Open the same **Launcher settings** from the gear, a long press on the shortcut button or a long press on blank space. Put each option under the section it belongs to. Back from an editor should keep your place in the list. |
| Let me choose how many favourites to keep | Allow up to 12 with or without a clock or widgets. Scroll Home when the list extends beyond the screen. |
| Keep everyday use minimal | Move favourites directly on Home. Put optional actions behind a hold, a swipe or a deliberate search. Keep profile management and local backups in Settings. |
| “Don’t include a landscape mode” | Keep home, drawer and settings in portrait. No automatic rotation or landscape setting. |
| Remove unsolicited pop-ups | No wallpaper offers or recurring promotional prompts. A folder opened by a deliberate swipe is useful. An unsolicited pitch interrupts the task. |
| “Custom wallpapers as well not their pre-selected ones” | Let Ben choose his own pictures. No automatic wallpaper feed. Preserve the current background through theme changes and app updates. |

Ben’s latest hands-on feedback takes precedence over the original reference. The first run starts with zero selected apps. The everyday layout uses a neutral Chalk accent, a dark wallpaper tint and right-hand controls.

## Market research

The comparison covers official product pages, screenshots, the homepage animation, help articles and the video Ben supplied. It describes advertised behaviour. No user interviews, market-share estimates or measured speed comparisons were involved.

| Product | Main interaction | What to take from it |
| --- | --- | --- |
| [Niagara Launcher](https://niagaralauncher.com/) | Start with favourites, reach the rest through the alphabet, reveal more with a swipe. | Make the common path short. Keep secondary actions attached to the app they concern. |
| [Kvaesitso](https://kvaesitso.mm20.de/) | A search-first open-source Android launcher. | Keep search one deliberate tap away. Opening the alphabet should leave the keyboard closed. |
| [Smart Launcher](https://www.smartlauncher.net/) | Modular pages, widget positioning, automatic categories and wallpaper-aware styling. | Borrow the emphasis on legibility and efficient use of space. Let Ben decide which apps belong together. |
| [Olauncher](https://github.com/tanujnotes/Olauncher) | Text-led home screen, configurable gestures and searchable apps. | Preserve the light visual footprint and existing Android integrations while adding icons and a visible navigation method. |

**Product conclusion.** Keep a single home page. Give each common task a predictable starting point. Favourites handle muscle memory, the alphabet handles browsing, and search handles a known name. Extra controls should appear where the user needs them.

### What the screenshots show

- The [homepage hero and phone reveal](https://niagaralauncher.com/) show a deliberately open area of wallpaper. The time, date and list read as one group. The visual weight comes from the clock and wallpaper, with small icons aligned down the page.
- The alphabet sits apart from the app labels. The website shows a visible alphabet and the walkthrough reveals it on touch. The fork uses a right-side index, an enlarged letter under the thumb and a highlight on the target app.
- The [Pro examples](https://niagaralauncher.com/niagara-pro-features/) show how much changing the clock face, icon treatment and wallpaper can change the same basic layout. The widget and folder examples keep detailed information within a small area or behind a gesture.
- Our default uses Olauncher’s light typeface, a neutral date, an outline search icon and one **Add favourite** row. The row disappears after setup. The gear keeps editing within reach.

### What changed after watching the walkthrough

I reviewed the supplied 3 minute 24 second recording of [Minimal Niagara Launcher Setups](https://www.youtube.com/watch?v=y2tJ094qvHM), including the setup screens and both finished layouts. The creator combines launcher controls, Android’s wallpaper picker, third-party icon artwork and a widget editor. The fork implements the launcher interactions and includes two original live panels so the example works without buying a widget pack or an editor.

| Where to look | What the video shows | How to do it here |
| --- | --- | --- |
| [0:28](https://www.youtube.com/watch?v=y2tJ094qvHM&t=28s) | Select favourites together, reorder, confirm and choose the default launcher. | Tap **Add favourite** or **Launcher settings → Edit favourites**. Tick apps, folders and pinned shortcuts. **＋ Folder** creates a group, saved with the rest of your edits. Clear search to drag the handles. **Done** commits. Back discards changes. Use the Android Home picker when ready. |
| [0:43](https://www.youtube.com/watch?v=y2tJ094qvHM&t=43s) | Theme and widget menus control the clock, date, calendar, weather, battery and media. | **Clock and date**, **At a glance** and **Home widgets** are independent. Turn off just the clock or just the date. |
| [1:00](https://www.youtube.com/watch?v=y2tJ094qvHM&t=60s) | Find KWGT in Android’s widget list, add it, resize it and edit it. | **Home widgets → Above favourites → Add Android widget** opens a searchable provider list with previews. Tap the widget to use it. Hold and drag vertically to resize. Hold and release for **Remove widget**, placement, colour and size. |
| [1:12](https://www.youtube.com/watch?v=y2tJ094qvHM&t=72s) and [1:24](https://www.youtube.com/watch?v=y2tJ094qvHM&t=84s) | The creator edits colours and scale, then stacks a second widget instead of replacing the first. | **Add to stack** keeps the first widget. **Replace with Android widget** waits for successful setup before releasing it. Move widgets above or below favourites. The provider owns its own editor. |
| [1:55](https://www.youtube.com/watch?v=y2tJ094qvHM&t=115s) | A coordinated white icon pack and a list grouped by initial. | **Text and icons → Icon style** supports native outlines and installed packs. The picker lives inside this launcher. Per-app overrides survive pack changes. |
| [2:03](https://www.youtube.com/watch?v=y2tJ094qvHM&t=123s) | The drawer has section letters, a star, an alphabet and a low search button. | Slide the right edge or swipe up. Use the star to return. The index follows one continuous touch from home into the drawer. |
| [2:14](https://www.youtube.com/watch?v=y2tJ094qvHM&t=134s) | A personal coastal photograph leaves space for text. It is applied to the home page. | **Wallpaper → Choose a photo or image** supports pan, zoom, reset, preview and cancellation. Only **Set wallpaper** applies it to the system home wallpaper. |
| [2:36](https://www.youtube.com/watch?v=y2tJ094qvHM&t=156s) | The creator changes colourful elements to white. | **Home widgets → Style built-in widgets** edits the headline, text colour, highlight and markers. Choose transparent, solid or custom stack backgrounds. |
| [2:57](https://www.youtube.com/watch?v=y2tJ094qvHM&t=177s) and [3:09](https://www.youtube.com/watch?v=y2tJ094qvHM&t=189s) | The same five apps stay in place while a horizontal swipe changes the upper panel. | **Home layout → Use Monochrome** sets up **Weekday** and **Outlook**. Swipe either way or tap the dots. Choose your own apps and wallpaper. **Restore previous layout** undoes the preset while keeping your current Android widgets and favourites. |
| [3:13](https://www.youtube.com/watch?v=y2tJ094qvHM&t=193s) and [3:21](https://www.youtube.com/watch?v=y2tJ094qvHM&t=201s) | The wave index appears under the thumb, previews one letter’s apps, then releases to the full list. Search shows recent installs above the keyboard. | Monochrome hides the index at rest. The everyday layout keeps it visible. Tapping the lower-right button opens search with the keyboard. |

**Weekday** draws a condensed headline, the outlined weekday, time, date and charge chips, plus current conditions, high and low temperatures, humidity and cloud cover for a city you choose. **Outlook** puts the place and temperature first, with shortcuts to weather and search and a timeline for the next alarm, date and battery. Outlook uses Android’s charging estimate when available. On battery it can estimate remaining time at the current rate using the [charge counter and average current](https://developer.android.com/reference/android/os/BatteryManager). Unsupported or implausible readings give a simple battery status. Both pages live in the home widget stack. The fork leaves Android’s lock screen alone.

### Screens from the fork

The [v7.0.4 swipe preview](screenshots/swipe.webp) shows the drag and release in both directions. The preview, the four app-list examples and the current Launcher settings screen use the Android views rendered in [DrawerLayoutTest](../app/src/test/java/app/olauncher/ui/DrawerLayoutTest.kt) with a solid wallpaper and sample apps. They omit the system gesture handle and on-screen keyboard. The three editors below and the earlier Home, colour picker and widget screenshots were captured on an isolated Android 14 emulator. The mountain picture is a test image selected through the system picker. The launcher ships without sample apps, pictures or a preset location.

| First open | Android’s Home app picker | Everyday home |
| --- | --- | --- |
| ![Empty home with one Add favourite row](screenshots/start.png) | ![Choose GadgetLauncher in Android settings](screenshots/default.png) | ![Home after choosing apps](screenshots/home.png) |

These v7.0.6 captures show the same 12 favourites before and after scrolling on an Android 14 emulator. The right edge, gear and magnifying glass stay in place. In the last view, a right swipe on Camera opens the video camera.

| Top of Home | Scrolled to Photos | Camera’s favourite menu |
| --- | --- | --- |
| ![Clock and first nine favourites](screenshots/twelve-top.png) | ![Last favourite reachable without opening All apps](screenshots/twelve-bottom.png) | ![Long-press menu with Video camera assigned to the right swipe](screenshots/favourite-menu.png) |

| Holding M | After release | Search |
| --- | --- | --- |
| ![M while dragging](screenshots/wave.png) | ![M at the same height after release](screenshots/released.png) | ![Search with no extra wallpaper dimming](screenshots/search.png) |

| All apps | Hold a widget | After removal |
| --- | --- | --- |
| ![App list and magnifying glass](screenshots/drawer.png) | ![Remove widget in the first menu](screenshots/remove-widget.png) | ![The remaining widget stays in place](screenshots/remaining-widget.png) |

| Launcher settings | Accent colour | Widget with eight favourites |
| --- | --- | --- |
| ![Material 3 settings](screenshots/settings.png) | ![Choose an accent](screenshots/accent.png) | ![Eight favourites and a stack](screenshots/stack.png) |

| Clock and date | Text and icons | Wallpaper |
| --- | --- | --- |
| ![Clock editor with live time and date](screenshots/clock-editor.png) | ![Favourite labels above size, spacing and icon controls](screenshots/text-and-icons.png) | ![A test photo with crop, position and tint controls](screenshots/wallpaper-editor.png) |

| Custom colour | Clock and widget | Reorder favourites |
| --- | --- | --- |
| ![Mix a custom RGB colour](screenshots/custom.png) | ![Eight favourites with the separate clock enabled](screenshots/clock-stack.png) | ![Select and reorder favourites](screenshots/picker.png) |

The [Appearance and search sections](screenshots/settings-search.png) include wallpaper tint, theme mode, independent app list alignment and search commands. [Gestures, Focus and About](screenshots/settings-gestures.png) show both button actions, swipe assignments and the backup option.

The [short-screen example](screenshots/short.png) shows how the widget adapts to a shorter display. **Edit favourites** controls the list directly. Home keeps the chosen spacing and widget height when the layout needs to scroll. Scroll to the last favourite, then swipe up again to open **All apps**. The alphabet and bottom controls stay in reach.

The examples below were captured on Android 16 with optional layouts and local test data. Some controls have changed since those captures.

| Weekday | Outlook | Often used |
| --- | --- | --- |
| ![Monochrome with the weekday panel](screenshots/weekday.png) | ![Monochrome with the weather panel](screenshots/outlook.png) | ![App suggestions on home](screenshots/suggestions.png) |

| App actions | Folder | Playback and a message |
| --- | --- | --- |
| ![Swipe for shortcuts, replies and widgets](screenshots/actions.png) | ![Apps and shortcut in a folder](screenshots/folder.png) | ![Player with a separate message preview](screenshots/media.png) |

On a [shorter phone](screenshots/compact.png), Monochrome reduces the height of the two panels and fits the last favourite beside the search button. The example is 320 × 569 dp with five 48 dp rows. The launcher fits the requested sizes to the measured screen space. If unusually large text or multiple panels cannot fit even at minimum usable sizes, scrolling remains available.

## Niagara feature comparison

The [pricing page](https://niagaralauncher.com/#pricing) showed Free at €0 and Pro at €11.99 per year or €37.99 lifetime during the initial research. **Every feature of this fork is free.** The following comparison uses the [Free overview](https://niagaralauncher.com/), [Pro catalogue](https://niagaralauncher.com/niagara-pro-features/) and [button guide](https://help.niagaralauncher.app/article/116-niagara-button). There is no billing library, sign-in, ad slot or upgrade screen.

| Capability | GadgetLauncher | Scope and choices |
| --- | --- | --- |
| Favourites and alphabet | Select, drag, move, rename, replace and remove. Live wave, enlarged selected letter, haptics, section preview and return star. | Up to 12 chosen apps, folders or pinned shortcuts per Home, including when a widget is on Home. Search handles accents and separators. Automatic launches require a unique prefix of at least two characters and can be disabled. |
| [Often-used apps](https://help.niagaralauncher.app/article/103-suggestion-algorithm) | Turn on **Home layout → Often used** by choosing eligible personal apps. After two launches, up to three suggestions fill spare places below the fixed list. Hold a suggestion to pin it or stop suggesting it. | Off until Ben chooses apps. Favourites, hidden apps, profiles and visible audio shortcuts are excluded. More recent opens count more. |
| Notifications and replies | Enable previews for favourites. Swipe right for expanded messages, notification actions, dismissal and compatible text replies. | Android notification access is optional. Replies wait for an explicit **Send**. Group summaries, secret notifications and other profiles are excluded. |
| Button | Assign tap and swipe up independently to search, all apps, a chosen app, a pinned shortcut, a folder or a stack. Hold for **Launcher settings**. | Right-hand placement. The settings gear stays visible if you hide the button. |
| Pop-up folders | Swipe right on an app in favourites or the drawer for its related apps, pinned or provider shortcuts, notifications and widgets. Pin a [folder](https://help.niagaralauncher.app/article/115-pop-ups) as a favourite or assign it to the button. **Edit folder** lets you show or hide it in the drawer and search. | Folder membership is manual. Deleting a folder releases its widgets and leaves its apps installed. |
| Widget stacks | Two home positions plus stacks in app pop-ups, folders and button actions. Swipe or tap dots. Move, resize, replace, configure or remove a widget. | Four Android widgets per stack, plus the two optional home panels. Android supplies provider previews, binding permission and ID restoration. See [widget hosting](https://developer.android.com/develop/ui/views/appwidgets/host) and [pinning requests](https://developer.android.com/reference/android/content/pm/LauncherApps.PinItemRequest). |
| Calendar and weather | The next three non-declined, active events over 24 hours with calendar filters. Choose among places with similar names, switch °C/°F and open a seven-day forecast. | City lookup is manual. Cached weather is marked when stale. The clock, date and battery controls work without either data source. |
| Themes | Eight local presets, previews, saved looks, JSON import/export and a community catalogue from a file or an HTTPS link. | The catalogue is user-supplied and cached locally. There is no hosted marketplace. Try [two example themes](example-themes.json). Themes leave wallpaper, widgets and favourites intact. |
| Icon families and assistant | Original icons, outlines, tiles, initials, dots or text only. Local keyword suggestions, a symbol picker, per-app replacements and optional gap filling for installed packs. | Original symbols and a Unicode initial fallback. Reads compatible Android [appfilter icon packs](https://github.com/mm2-0/kvaesitso/blob/main/docs/docs/developer-guide/integrations/icon-packs.md) as resources. No proprietary icon catalogue or external model is required. |
| Fonts and clock | Separate app and clock fonts, local TTF/OTF import, 14–28 sp labels, icon and row spacing, large, compact, stacked or seconds clock. | App labels and the clock can each use a different imported font. Older shared imports still work. Exports substitute built-in fonts and omit installed packs, actions, custom app icons and personal content. |
| Usage reminders | A three-second pause before opening selected apps and a separate reminder after extended use of a chosen personal app. | Reminder thresholds range from five to 90 minutes. WorkManager may delay delivery. A direct action inside a notification or hosted widget can bypass the launch pause. |
| Music | Show selected apps while headphones, a speaker or a compatible USB audio device are connected. Display track, artist and available playback controls. | Routes come from Android’s audio service. Controls need a visible personal media session in a notification with notification access enabled. |
| Double tap and status bar | Optional double-tap lock on home or on the alphabet. Show or hide the top status bar. | Android 9+ uses an optional accessibility service with screen-content retrieval disabled. Earlier devices use the device-admin lock action. |
| Wallpaper | Choose an image or six-digit solid colour. Crop and preview with the launcher tint from 0 to 100% before saving. | No bundled wallpaper, feed, recommendation dialog or daily scheduler. Upgrading the same app retires the old job. |

## Using the fork

- **Reorder on Home.** Hold a favourite until it highlights, then drag. Pause at the top or bottom edge to scroll. Release without moving to open the menu. Use **Undo** after a move or removal to restore the previous order, custom names, swipe actions and expiry times.
- **Set an end time.** Hold an app in All apps and choose **Add temporarily**, or hold an existing favourite and choose **Make temporary**. Pick one hour, local midnight or the start of next Monday. A full Home asks you to make space. Expiry removes only the favourite.
- **Give a swipe or phrase a job.** Hold a favourite and choose **Swipe right**, or open **Launcher settings → Search commands**. Both pickers offer apps, pinned shortcuts, published shortcuts on Android 7.1 and later, folders, other Homes, directions and Android actions. A phrase such as `scan` can open a scanner shortcut if the app publishes one. Tap the command result or submit the phrase. Automatic app launch waits while the query could match a command. A leading `!` stays reserved for web search.
- **Switch Home manually.** Use **Home profiles → New profile** to copy the current Home or start empty. Each profile remembers up to 12 favourites, their swipe actions and timers, clock visibility, alignment and both widget stacks. A copy shares the Android widget instances with the original. Each Home can resize, move or remove them independently. Use **Manage profiles** to rename a Home or delete an inactive custom Home. These layouts share apps, folders, colours, wallpaper and permissions.
- **Back up and restore.** Choose **Backup and restore → Save backup**, then pick a location. To restore, select the JSON file, review the counts and confirm. The saved layout replaces the existing profiles and settings. Previously hidden apps stay hidden. Reconnect any missing widgets in the affected profile. Imported fonts, Android wallpaper, permissions, app data and widget provider settings stay on the device.

- **Switch between favourites and All apps.** Start above the system gesture handle. Swipe up over a favourite or empty space. When browsing, scroll back to the top and keep pulling down to reveal favourites. A quick flick finishes the switch. A short, slow tug springs back. You can reverse direction mid-slide.
- **Open Launcher settings** by tapping the gear, holding the magnifying glass or holding blank space on Home. Under **Home screen**, choose favourites, widgets, folders, layout, alignment, clock and date, **At a glance** or **Headphones and speakers**. Search’s automatic keyboard and **Auto-open unique search results** are separate choices.
- **Make two shortcuts for one thumb.** Under **Gestures**, choose **Tap button** or **Swipe up on button**. Each row shows the current action. By default, tapping opens search and swiping up opens All apps. Choose **None** in the picker to disable an action. The **Swipe left** and **Swipe right** rows work the same way. Pick an app again to re-enable that direction.
- **Take a break.** Under **Focus**, set up **Time reminders** for longer sessions or **Pause before opening** for a three-second pause. This section also contains **Screen time** on Android 10 and later.
- **Build a quiet home.** Under **Home layout**, hide the alphabet at rest and the add row after setup. Keep the button or hide it independently. Monochrome applies several of these changes in one step. The everyday defaults are text-only 26 sp labels, 54 dp rows and 55% dark tint. Search adds no extra shade unless you opt in.
- **Set up the clock.** In **Clock and date**, choose what to show, then preview the layout and font. **Automatic** hides the separate clock when a built-in panel already shows the time. Battery percentage appears with the date. **Save** applies changes and Back discards them.
- **Adjust app labels.** Under **Text and icons**, change the font, label size, favourite spacing and optional icons. These changes apply immediately. **Interface scale** also affects the clock and Settings. Choose **Home alignment** and **App list alignment** separately. To lower the clock and favourites, turn on **Home alignment → Align to bottom** and tap **Save**.
- **Use your own background.** In **Wallpaper**, choose **Photo**, **Colour** or **Current**. Pinch and drag a photo, or use **Zoom** and **Position**. Adjust the tint and tap the eye icon to check contrast with the clock and favourite labels. This preview leaves out interactive widgets and the alphabet. Tap again to return to the controls. **Reset** restores the crop and 55% tint. **Save** applies the background and tint. Back discards edits. The tint stays in the launcher, and the original image stays untouched.
- **Share a look.** Save a local copy or export from **Themes → Save or export current look**. A single imported theme opens a preview. Multiple themes open a browseable catalogue. Import does not apply a theme until you choose **Apply theme**.
- **Return to your usual launcher.** Choose another Home app in Android’s default-app settings. This fork does not prevent switching or uninstalling.

## Data and permissions

The basic app list, favourites, search, local themes, clock and alphabet work offline. Default launcher status allows Android to share pinned shortcuts and supported profile information. On [Android 15 and later](https://developer.android.com/about/versions/15/behavior-changes-all#private-space), Private Space stays separate from the ordinary index. Tap its heading to lock or unlock it. Hold the heading for Android’s settings. **Private Space in app list** in launcher settings toggles visibility without changing Android’s lock. Locked apps are excluded from search. Unlocked private results have their own search heading and stay out of favourite pickers and suggestions. Saved work app references use [Android’s profile serial](https://developer.android.com/reference/android/os/UserManager#getSerialNumberForUser(android.os.UserHandle)) so reusing a deleted profile’s numeric ID does not revive its shortcuts. Hidden favourites keep their slot with a generic unavailable label.

| Optional feature | What it uses |
| --- | --- |
| Photos | The system picker grants access to the chosen file. No general media-library permission. Home wallpaper changes use Android’s system wallpaper target. |
| Agenda | Android calendar read access. Calendar filters and the on/off choice are saved locally. Event summaries are read for display. |
| Notification previews and playback | Android notification listener access. The listener keeps an in-memory snapshot. Open, reply and dismiss call the originating notification. The media player uses tokens from matching visible apps. |
| Headphones | Connected audio outputs reported by Android. The launcher does not request Bluetooth scanning or microphone access. |
| Weather | [Open-Meteo geocoding](https://open-meteo.com/en/docs/geocoding-api) receives a place query. [Open-Meteo forecasts](https://open-meteo.com/en/docs) receive the selected coordinates. The cache lasts 30 minutes. No GPS permission. Turn weather off to clear its location and forecast. |
| Themes | A local file stays on the phone. Connecting or refreshing a catalogue fetches one HTTPS URL supplied by the user. The address and themes are saved until forgotten. The format is limited to 100 records and 128 KiB and accepts only appearance fields. |
| Often used | Only successful app launches from GadgetLauncher count. The selected activities, score and most recent day stay on this device. Scores halve each week and stop counting after 14 days of inactivity. Turning the feature off clears the selections and scores. There is no app usage permission or background monitoring for this feature. |
| Focus | Usage Access reads foreground transitions on the device. A reminder needs notification permission on supported Android versions. The launcher saves the chosen packages, time threshold and last reminder timestamp. |
| Search and widgets | Submitting a web search hands the query to an external search app or browser. External Android widgets and their network access belong to their providers. Android’s backup settings may apply to local preferences. |
| Commands and manual backups | Commands are matched locally. Running directions gives the chosen destination to the map app. The unencrypted JSON backup can include destinations, hidden app identifiers and shortcut labels. Store it somewhere private. The launcher only accesses the file you select. |

The manifest requests portrait on home and the pin confirmation activity. The drawer and settings share the home activity. There are no landscape layouts or rotation preferences. Android can override orientation requests in certain windowing modes. See [Android 16 large-screen changes](https://developer.android.com/about/versions/16/behavior-changes-16).

## Technical notes

- [HomeFragment](../app/src/main/java/app/olauncher/ui/HomeFragment.kt) owns the home view and the embedded app drawer. [AlphabetRail](../app/src/main/java/app/olauncher/ui/AlphabetRail.kt) stays mounted during the full gesture.
- [FavouriteDrag](../app/src/main/java/app/olauncher/ui/FavouriteDrag.kt) previews the order while dragging and scrolls at the edges. Only a completed drop changes the saved order. [FavouriteChanges](../app/src/main/java/app/olauncher/ui/FavouriteChanges.kt) keeps one undo snapshot and checks the active profile and the current favourites before applying it.
- [HomeProfiles](../app/src/main/java/app/olauncher/ui/HomeProfiles.kt) keeps the active layout in the original preference keys so upgrades can use the existing Home immediately. Inactive layouts retain their own slots and stack positions. The widget host releases an ID only when no layout or pop-up still uses it.
- [QuickActions](../app/src/main/java/app/olauncher/ui/QuickActions.kt) shares one action picker between search and per-favourite swipes. App and shortcut actions resolve against the current app catalogue. [LauncherBackup](../app/src/main/java/app/olauncher/ui/LauncherBackup.kt) validates a versioned JSON file of up to 2 MiB before presenting the restore preview. [WidgetTransfer](../app/src/main/java/app/olauncher/ui/WidgetTransfer.kt) saves provider names and stack order so Android can rebind missing widgets without importing another device’s widget IDs.
- [SettingsFragment](../app/src/main/java/app/olauncher/ui/SettingsFragment.kt) shares app and folder pickers with Home through [LauncherFragment](../app/src/main/java/app/olauncher/ui/LauncherFragment.kt). Editors that use the live Home view wait for the slide to finish. Dismissing the editor with Back restores the previous Settings scroll position.
- [ClockFragment](../app/src/main/java/app/olauncher/ui/ClockFragment.kt) shares its clock formatting with Home in [ClockDisplay](../app/src/main/java/app/olauncher/ui/ClockDisplay.kt). [AppearanceFragment](../app/src/main/java/app/olauncher/ui/AppearanceFragment.kt) previews label changes using visible favourites. [Fonts](../app/src/main/java/app/olauncher/ui/Fonts.kt) preserves earlier shared imports when saving separate fonts for the clock and labels.
- [DrawerMotion](../app/src/main/java/app/olauncher/ui/DrawerMotion.kt) keeps the app list under the finger and accounts for unused space below the last favourite or widget. [HomeSurface](../app/src/main/java/app/olauncher/ui/HomeSurface.kt) passes the remaining pull through when the app list reaches the top and keeps the [Android Home gesture](https://developer.android.com/develop/ui/views/touch-and-input/gestures/gesturenav) separate. Android draws the gesture handle and controls its own system animations.
- [HomeLayout](../app/src/main/java/app/olauncher/ui/HomeLayout.kt) saves a small layout snapshot before applying Monochrome. [DayPanels](../app/src/main/java/app/olauncher/ui/DayPanels.kt) draws the original live faces. [WidgetStack](../app/src/main/java/app/olauncher/ui/WidgetStack.kt) hosts Android RemoteViews with a framework inflater to preserve compatibility with provider updates.
- [WallpaperFragment](../app/src/main/java/app/olauncher/ui/WallpaperFragment.kt) holds an unsaved crop and tint while editing. [PersonalWallpaper](../app/src/main/java/app/olauncher/ui/PersonalWallpaper.kt) decodes a bounded image, handles orientation and converts the same normalised crop into preview and output coordinates. On Android 11 and later, [WallpaperPhotoView](../app/src/main/java/app/olauncher/ui/WallpaperPhotoView.kt) also accounts for the wallpaper zoom when the phone exposes it. Android applies this extra zoom after saving the image, so only the preview needs the adjustment. [Theme](../app/src/main/java/app/olauncher/ui/Theme.kt) limits imports to a small declarative format.
- [Tests](../app/src/test/java/app/olauncher) cover migration, profile identity, gestures, layout restoration, search, notifications, themes, icon choices, session timing, weather data and image transforms. [Build instructions](../README.md#build) include paths to the personal and development APKs.

## Verification

### v7.0.6

The optimised APK has version code 123. The package ID, certificate and requested permissions match the published v7.0.5 APK. Android lint reported zero errors and the same 37 warnings as v7.0.5.

On an isolated Android 14 emulator, the update kept the original install time, default Home role and eight favourites in a deliberately non-alphabetical order. The APK read back from Android matched the release file byte for byte.

All 147 automated tests passed with JDK 21, including gesture checks on Android 7, 14 and 16. [DrawerMotionTest](../app/src/test/java/app/olauncher/ui/DrawerMotionTest.kt) covers scrolling to the twelfth slot, dragging across the screen edge, cancelled drags, a stationary hold, Undo and switching to a profile with widgets via app search. It also checks that a matching command blocks automatic app opening, that an unfinished command stays out of web search and that direction queries preserve special characters.

[ProfileAndBackupTest](../app/src/test/java/app/olauncher/ui/ProfileAndBackupTest.kt) covers expiry across daylight saving changes, shared widgets, inactive profiles, folder edits, Android widget ID remapping, invalid files and reconnecting widgets out of order. [PersonalisationMenuTest](../app/src/test/java/app/olauncher/ui/PersonalisationMenuTest.kt) uses the actual settings and favourite menus to edit commands, set a swipe, keep a temporary favourite, undo a removal and open Android’s document picker.

### v7.0.5

All 113 automated tests passed with JDK 21. Android lint reported zero errors and 37 existing warnings. The APK uses version code 122 and the same package, signing certificate and permissions as v7.0.4.

[EditorInteractionTest](../app/src/test/java/app/olauncher/ui/EditorInteractionTest.kt) covers saving and discarding edits, switching between an app and a pinned shortcut, disabling gestures, the small-screen clock preview, consent before opening Android accessibility settings and keeping Home alignment independent from the app list. It also checks the photo preview and the switch back to **Current** on Android 7 and 14.

[MenuInteractionTest](../app/src/test/java/app/olauncher/ui/MenuInteractionTest.kt) checks both ways into Settings, the two button assignments, scroll restoration and Back during the transition to a preview. [HomeInteractionTest](../app/src/test/java/app/olauncher/ui/HomeInteractionTest.kt) saves favourites, connected audio apps and pause choices without leaving Settings. [DrawerLayoutTest](../app/src/test/java/app/olauncher/ui/DrawerLayoutTest.kt) checks that each new option appears once and each visible switch fills its row. It compares Home and wallpaper preview positions with the clock on, then checks bottom alignment with the clock hidden.

On an isolated Android 14 emulator, installing the signed APK over v7.0.4 preserved the original install time, five favourites in order, the Sky accent and a disabled left swipe. The left swipe displayed **None**. The two font pickers loaded different TTF files for the clock and labels. The wallpaper check used a local photo, 130% zoom, manual positioning and 32% tint. Back from preview reopened the editor. Saving applied the crop, and cancelling a different colour left it alone. Compare the [wallpaper preview](screenshots/wallpaper-preview.png) with [Home after saving](screenshots/wallpaper-home.png). The sun measured 305 pixels across in both captures and the top edge differed by one pixel.

On a 320 × 568 dp screen with 130% text, a simulated camera cutout and the status bar hidden, tapping **Center** and **Clock and date** selected the visible rows. The clock stayed in view while scrolling the controls, and saving **Stacked** updated Home.

### v7.0.4

All 94 automated tests passed with JDK 21. The Android 16 tests cover the transparent navigation background, separation of Home and drawer gestures, short pulls and quick flicks, predictive Back and repeated Home. Android lint reported zero errors and 40 warnings.

[DrawerMotionTest](../app/src/test/java/app/olauncher/ui/DrawerMotionTest.kt) exercises a 48 dp pull slowly and as a quick flick, a reversal while the pages are moving, cancellation, predictive Back and the handoff from a list scrolled 185 dp down. It also checks the system Home area, a repeated Home intent with scrolled favourites, widget resizing, a custom search shortcut and profile locking during a drag.

[DrawerLayoutTest](../app/src/test/java/app/olauncher/ui/DrawerLayoutTest.kt) renders 72 frames at 720 × 1600 with eight favourites and 18 sample apps. It checks the app list against the touch position, keeps the rail and search icon fixed, and verifies that the last favourite reappears within the first 100 pixels of a downward drag. The search test checks the field while the keyboard opens, changes height and closes.

[MenuInteractionTest](../app/src/test/java/app/olauncher/ui/MenuInteractionTest.kt) checks the four Settings and picker transitions halfway through the slide. Each pair of pages stays fully opaque and one screen width apart. Right-to-left layouts mirror the movement while keeping the controls on the right.

The signed APK uses the same package ID, signing certificate and permissions as the public v7.0.3 download. Both compiled themes have transparent navigation and divider colours with contrast enforcement off. The interaction checks run in Robolectric. A physical phone is still needed to judge Android’s own Home animation, the gesture handle and frame pacing under load.

### v7.0.3

All 71 automated tests passed. Android lint reported zero errors and 44 warnings. Tests cover the first widget menu, removal from both home stacks, navigation from either edge, cancelled swipes, and the difference between browsing and searching. A saved row count from an older version can no longer hide a favourite.

The signed APK installed over the public v7.0.2 download on an Android 14 emulator. The installed APK matched the release file byte for byte. Android kept GadgetLauncher as Home. The package name, signing certificate and requested permissions were unchanged.

- With eight apps saved, the old five-row setting showed Calendar through Gmail. The upgrade restored Maps, Messages and Camera in order. All eight fit beside the stack at 720 × 1600 with the separate clock on, and at 720 × 1120 with the automatic clock setting.
- Holding Outlook showed **Remove widget** first. Removing it left Weekday and all eight apps in place. Removing Weekday brought the automatic clock back.
- A right-edge swipe returned from **Above favourites** to **Home widgets**. A left-edge swipe returned to **Launcher settings**. A swipe from Settings returned home.

The emulator exited during Android widget selection. The hosted-widget check used a simulated widget provider and a recording host in [MenuInteractionTest](../app/src/test/java/app/olauncher/ui/MenuInteractionTest.kt). It verified that removal released only the selected ID, even with an unavailable widget earlier in the stack. The native Android drawer test checked two keyboard heights. In the 720 × 1600 renders, M, Maps and Messages started at 419, 488 and 578 pixels before and after release.

### v7.0.2

All 60 automated tests passed. Android lint reported zero errors and 47 warnings. Android’s APK verifier confirmed that v7.0.2 uses the same certificate as v7.0.1. Installing the new APK over the GitHub v7.0.1 download on an isolated Android 14 emulator kept all eight favourites in order.

- Android’s Home app picker opened from the setup button. After selection Android reported GadgetLauncher as the current Home app and the button disappeared.
- With GadgetLauncher set as Home, Android protected both edges on the home screen and the right edge in the drawer. A left-edge swipe closed search and the keyboard together.
- On the 720 × 1600 display, the tops of M, Maps and Messages were at 486, 555 and 645 pixels respectively, both during the drag and after release. The automated test also checks the last letter, where the bottom of the list limits scrolling.
- Applied a custom RGB colour, checked search dimming both ways, and opened the [two extra favourites](screenshots/more.png) from a six-row layout. The widget and all six rows also fit at 720 × 1120.

### Earlier checks

The initial December 2026 build passed 51 automated tests, including Android 7 and Android 14 Robolectric checks. The layout tests measure the five compact rows and exercise the accessibility actions for reordering, the secondary button action and both panel controls. The debug, personal and unsigned release APKs built successfully. Android lint reported zero errors and 47 warnings, including dependency updates, touch accessibility checks and the deliberately right-sided controls. Android’s APK verifier accepted the locally signed personal build.

The following checks used an isolated Android 16 emulator with test apps and data. The optimised personal build installed alongside the debug build with a fresh set of preferences.

| Area | What was checked |
| --- | --- |
| Home | Selected and reordered apps, created and edited a folder, assigned a button action, jumped by letter and searched. An eligible app appeared under Often used after its second launch. Stop suggesting removed it. Home, drawer and settings stayed upright with system rotation set to landscape. |
| Walkthrough | Swiped between Weekday and Outlook, adjusted the stack and restored the previous layout. Added, resized, replaced and removed Android clock widgets. Cancelled setup without losing the old widget. |
| Personalisation | Cropped and applied a large photo with rotation metadata. Checked tint preview and cancellation, an imported font, a local test icon pack and the example theme catalogue. |
| Live information | Filtered test calendar events, chose a city from matching results and retrieved a seven-day forecast. Received a five-minute reminder. Confirmed that the optional three-second pause blocked an early launch and allowed Continue afterwards. Tested media controls, replies and dismissal against a local test app. Secret notifications stayed hidden. |
| Android integration | Accepted and cancelled pin requests, locked the emulator with a double tap, launched a work-profile copy of an app and removed that test profile. Locked and unlocked Private Space, including searches for an app installed in both profiles. |
| Upgrade | Installed the debug fork over a matching test build of upstream Olauncher. The scheduled wallpaper job was cancelled. The home wallpaper and favourites survived. |

The tests used stock and sample widget providers. KWGT’s editor and proprietary icon packs are separate apps. Physical headphone routing, a real TalkBack session and manufacturer-specific launcher behaviour still need a device check.

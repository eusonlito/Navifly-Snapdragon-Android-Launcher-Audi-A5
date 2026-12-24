# A5 Launcher

A5 Launcher is an Android home-screen replacement built for one specific
NaviFly head unit installed in an Audi A5. The installed application is named
**A5 Cockpit** and brings the instrument cluster, vehicle telemetry, map, trip
data, applications and an optional AI Assistant into one interface.

> This is an independent hobby project. It is not affiliated with or endorsed
> by Audi, Volkswagen Group, Waze, Google, OpenAI, ChoiceWay, NaviFly or any
> other vehicle or software manufacturer.

[Leer en castellano](README.es.md)

## Compatibility: Read This Before Installing

This application is **not a universal Android launcher**. It is designed,
calibrated and validated exclusively for this combination:

- [NaviFly Snapdragon 685 Newest Android System 8+256G 2K for Audi A4/A5](https://www.alibaba.com/product-detail/NaviFly-Snapdragon-685-Newest-Android-System_11000030157012.html).
- Android 14 on the ARM64 architecture.
- An ultra-wide display with an exact 2400×896 visible area at 320 dpi.
- The proprietary ChoiceWay/NaviFly applications, particularly `EventCenter`,
  `Settings` and `FatSet`.
- CAN communication and original-MMI switching through that firmware's private
  interfaces.
- Development configuration: 2015 Audi A5 2.0 TDI 150 PS manual, MMI 3G Basic
  and the device's `3G` CAN protocol.

The seller's page advertises physical compatibility with the 2008–2014 Audi A4
and 2008–2016 Audi A5, but this **does not guarantee that A5 Cockpit works with
every one of those combinations**. A different firmware, CAN box, protocol,
resolution or aspect ratio may prevent telemetry, misalign the interface or
disable MMI actions.

Do not install this build expecting compatibility with:

- another Android head unit, even if it also uses a Snapdragon 685;
- Android Auto or CarPlay as a conventional application;
- another resolution, density or aspect ratio;
- another vehicle, engine, transmission, CAN box or firmware;
- a unit without the proprietary ChoiceWay applications.

## Main Features

- Speed, engine RPM, estimated gear and vehicle warning indicators.
- Time, trip, estimated consumption, distance since refuelling, range, fuel and
  odometer values, with optional **Bluetooth LE OBD2** support (**Vgate iCar Pro BLE 4.0**)
  in Settings → OBD2 for live ECU fuel flow, coolant temperature, boost/load and
  automatic seamless fallback to the calibrated CAN physics model when no adapter is connected.
- Persistent, optional Trip and Partial history with statistics and date/type
  filters.
- Lifetime statistics opened by tapping the odometer, alongside trip and
  refuelling-to-refuelling statistics. Swipe sideways through the available
  periods; reopening the panel returns to the newest one.
- The current trip or partial shows its start time and a live end time.
- MapLibre vector map with light/dark modes, local cache, following and touch
  controls. Rotate with two fingers; recentering restores the vehicle heading
  and the usual map tilt.
- The GPS marker stays visible in the correct map position while panning and
  zooming. It scales down only to a minimum size, and recentering restores its
  normal size.
- Importable GeoJSON points of interest with configurable categories, icons and
  pulses, and an alert distance per category.
- Speed-camera POI markers supplied through the user's local files.
- Eleven home themes (Classic, Horizon, Facets, Telemetry, Map, Sport RS, Pearl,
  Submarine, Moon, Galaxy and Adventure), chosen from previews in
  Settings → Themes. Pearl and the illustrated homes switch to night colours
  with the map. While driving, the characters play out short stories: the rover collects a sample,
  the UFO delivers a star to the robot, the fish bring a pearl to a chest and
  the butterfly releases a golden star. One action starts per minute while driving.
  Tap an illustrated element to animate it, including while parked. Several elements can animate at once, including while
  the map shows a nearby POI alert.
- Reorderable top actions and trip blocks using a long press; each theme keeps
  its own block order.
- Application launcher, app switcher, settings and original Audi MMI access.
- Integrated Audi Virtual Cockpit **Climate** and **Parking Radar (PDC)** overlays replacing the map area when adjusting A/C or engaging reverse, plus floating overlays when navigating in external apps.
- Expandable/compactable right-side **Navigation HUD Overlay** (`SYSTEM_ALERT_WINDOW`) showing gear, RPM bar, outside temperature, all 6 trip/vehicle metrics, fuel gauge and witnesses over full-screen Waze without duplicating speed or the system Home bar.
- Optional OpenAI or Gemini AI Assistant, with Google Places for nearby searches
  and Waze navigation.
- In-app updates from the latest GitHub Release, with checksum verification, local APK selection and live device hardware diagnostics (CPU, RAM, storage and display).
- Map and AI Assistant diagnostic log export.
- A progressive startup reveal that brings in the gauges before the rest of the
  dashboard, without briefly flashing the complete interface first.

Consumption, range and gear are estimates built from the data exposed by the
firmware. They do not replace the vehicle's original instruments.

## Screenshots

Emulator screenshots with sample data.

### Dashboard

![A5 Cockpit dashboard with map](docs/screenshots/dashboard.png)

### Home Themes

Horizon:

![Horizon theme](docs/screenshots/theme-horizon.png)

Facets:

![Facets theme](docs/screenshots/theme-facets.png)

Telemetry:

![Telemetry theme](docs/screenshots/theme-telemetry.png)

Map:

![Map theme](docs/screenshots/theme-map.png)

Sport RS:

![Sport RS theme](docs/screenshots/theme-sport-rs.png)

Pearl:

![Pearl theme](docs/screenshots/theme-pearl.png)

Submarine:

![Submarine theme](docs/screenshots/theme-submarine.png)

Moon:

![Moon theme](docs/screenshots/theme-moon.png)

Galaxy:

![Galaxy theme](docs/screenshots/theme-galaxy.png)

Adventure:

![Adventure theme](docs/screenshots/theme-adventure.png)

### Vehicle Overlays & Floating Navigation HUD

**Climate Control**

![Climate control overlay](docs/screenshots/climate-panel.png)

**Parking Radar (PDC)**

![Parking radar overlay](docs/screenshots/parking-radar-panel.png)

**Floating HUD over Waze (Expanded & Compact)**

![Floating HUD expanded over Waze](docs/screenshots/waze-floating-hud-expanded.png)

![Floating HUD compact over Waze](docs/screenshots/waze-floating-hud-compact.png)

### Trip Statistics

**Trip**

![Trip statistics panel](docs/screenshots/statistics-trip-panel.png)

**Partial**

![Partial statistics panel](docs/screenshots/statistics-partial-panel.png)

**Lifetime total**

![Lifetime total statistics panel](docs/screenshots/statistics-total-panel.png)

### Applications

![Applications screen](docs/screenshots/applications.png)

### Launcher Settings

**Trips**

![Trips settings](docs/screenshots/settings-trips.png)

**Statistics**

Open Statistics from Trips to compare saved partials: estimated and CAN consumption,
average speed, and distance, time and maximum-speed details. Filter by date and tap a
partial in the chart, with six partials per page. All three series use bars with values
above them; the detail groups consumption, time and speed. Data is calculated when
opening the panel or changing its filter, without changing storage or adding background
processing.

![Saved partial statistics](docs/screenshots/settings-statistics.png)

**Map**

![Map settings](docs/screenshots/settings-map.png)

**Assistant**

![Assistant settings](docs/screenshots/settings-ai.png)

**Logs**

![Logs settings](docs/screenshots/settings-logs.png)

**Themes**

![Theme settings](docs/screenshots/settings-themes.png)

**System**

![System settings](docs/screenshots/settings-system.png)

## Installation for Users

### 1. Get the APK

Download [`A5Cockpit.apk` from the latest GitHub Release](https://github.com/eusonlito/Navifly-Snapdragon-Android-Launcher-Audi-A5/releases/latest/download/A5Cockpit.apk).
If no release is available yet, build the APK by following the [Build](#build)
section.

Only install an APK obtained from this repository or a person you trust. Android
can update an existing installation only when the APK has the same application
identifier and signing identity.

### 2. Transfer the APK to the NaviFly

Any of these methods can be used:

- download the APK directly in the device's browser;
- copy it to `Downloads` from a USB drive;
- place it in a shared Dropbox folder and download it with the official Dropbox
  application;
- transfer it from a computer using ADB.

Dropbox is only a practical suggestion for sharing updates; A5 Cockpit does not
depend on it. If Dropbox is not listed in the document picker, download the file
to `Downloads` first.

### 3. Allow the Initial Installation

1. Open the APK from Dropbox, the browser or the file manager.
2. If Android blocks the installation, select **Settings** in the warning.
3. Enable **Allow From This Source** for the application that opened the APK.
4. Go back, confirm **Install**, then open A5 Cockpit.

There is no need to enable unknown sources globally or disable an Android
security feature.

### 4. Select A5 Cockpit as the Launcher

1. Press the NaviFly's physical or touch **Home** button.
2. Select **A5 Cockpit** from the available home applications.
3. Choose **Always**, not **Just Once**.

If Android does not show that prompt, open the device settings and look for a
path similar to **Apps > Default Apps > Home App**. The exact wording may differ
between firmware versions.

Press Home several times and reboot the NaviFly to confirm that it always
returns to A5 Cockpit. Do not uninstall or disable Quickstep, the original
launcher or system applications: they are part of the recovery path.

## Required Permissions and Settings

Android asks for each permission when the associated feature is used for the
first time. General storage access is not required: APK, POI and log operations
use Android's secure document picker.

| Permission or Setting | When It Is Needed | How to Enable It |
|---|---|---|
| **Precise Location** | Map following and rotation, GPS status and nearby searches | Accept the prompt when opening the dashboard and allow precise location while using the application. |
| **Microphone** | AI Assistant only | Select a provider and press the AI Assistant icon; Android will show the permission prompt. |
| **“A5 Cockpit Recent Apps” Accessibility Service** | Native Android recent-apps view only | Press the app-switch button once to open Accessibility Settings, then enable only this service. |
| **Display Over Other Apps (`SYSTEM_ALERT_WINDOW`)** | Floating Audi telemetry HUD and Climate/PDC overlays over Waze or other external apps | Open **Settings > Map > Navigation HUD Overlay > Grant Overlay Permission** and allow A5 Cockpit. |
| **Install Unknown Apps for A5 Cockpit** | Updating from Launcher Settings only | It is requested automatically during the first in-app update. |
| **Default Home Application** | Home and device startup should use A5 Cockpit | Select A5 Cockpit as the home application and confirm **Always**. |

Internet access and the telemetry foreground service are declared by the
application and do not show a runtime permission dialog. Telemetry depends on
`com.szchoiceway.eventcenter`; no manual permission can replace that application
or make another firmware compatible.

If the firmware includes a battery manager and stops telemetry while Waze is in
the foreground, set A5 Cockpit's battery use to **Unrestricted**. Do this only if
the problem is observed; it is not required on the reference configuration.

## First-Time Configuration

1. Open **Launcher Settings > Map** and select the map colour, style and maximum
   cache size.
2. Check that Map, Network and GPS report a valid state. The dashboard remains
   usable when the map has no connectivity.
3. Open **Points of Interest** to import:
   - one or more `.geojson` catalogues;
   - `categories.json`, which defines each category's icon, pulse and colour;
   - 64×64-pixel PNG icons, the recommended visual size.
4. Under **Assistant**, select Disabled, OpenAI or Google Gemini. OpenAI,
   Gemini and Google Places keys are stored and validated separately. The AI
   Assistant icon is hidden from the dashboard while the feature is disabled.
5. Long-press a top action or bottom trip block to reorder it.

API keys are optional and are not bundled with the repository.

## Updating Through the Launcher

1. In the car, open **Launcher Settings > System > Update**.
2. The launcher checks GitHub and shows the published version. Press the
   refresh icon to check again or retry if the connection failed.
3. When a newer version is available, the main button reads **Install New
   Version X.Y.Z**; press it. The APK is downloaded from that Release and
   verified against its SHA-256 checksum.
4. On the first update, Android asks whether A5 Cockpit may install
   applications. Enable **Allow From This Source**, go back and continue.
5. Confirm the installation in Android's installer.

For a manually downloaded APK, press **Local APK** and select it from `Downloads`,
Dropbox or another Android document provider. Cancel the selection from the picker.
The GitHub update button stays disabled for equal or older published versions.
The application checks that the APK belongs to A5 Cockpit, and Android also
verifies its signature. A regular update preserves settings, keys, cache and
local data.

If Android reports **App Not Installed** or a package conflict, the most common
cause is a different signing key. Do not uninstall the working version without
keeping a recovery path: uninstalling also deletes the application's local data.

## Boot Logo and Boot Animation

The device imports two independent packages:

- `bootanimation.zip`: the animation shown while Android starts;
- `bootlogo.zip`: the static image shown before the animation.

The ready-to-import example lives in [`boot/default`](boot/default). Both
packages target 2400×896. The static logo is scaled to two thirds of the
first frame to compensate for the 1.5× magnification observed on the A5.

### Recommended Import Order

1. Keep a copy of the original packages and confirm that the recovery/FatSet
   tool remains accessible.
2. Copy both ZIP files to storage visible to the firmware importer. Dropbox can
   transfer them, but some importers expose only local storage or USB drives.
3. Open the NaviFly's **FatSet** administration application.
4. Import `bootanimation.zip` first, then reboot and verify it.
5. Only after Android starts successfully, import `bootlogo.zip`, select the new
   logo and reboot again.
6. Never power off the unit or cut vehicle power during an import.

An invalid animation normally leaves that phase black, but an invalid logo acts
earlier and carries more risk. This repository **does not contain or modify the
real bootloader, MCU or boot partitions**. Never flash a file from this project
as a bootloader. The correct name of the second package is `bootlogo.zip`.

To create custom packages from a video, read the complete
[Boot Logo and Animation](docs/feature-boot/BOOT_ANIMATION.md) guide. The
generator preserves the source proportions, creates both ZIP files and produces
GIF and PNG previews.

## Troubleshooting

### Telemetry Is Missing

- Confirm that the exact device and firmware described under Compatibility are
  in use.
- Check that `EventCenter` remains installed and that the factory settings use
  the correct CAN protocol for the vehicle.
- Reboot the device. Additional Android permissions cannot replace ChoiceWay's
  proprietary communication.

### The Map Does Not Follow the Position

- Grant precise location and enable the device's GPS/location service.
- Press the recenter button after panning, zooming or rotating the map.
- Without Internet, previously cached areas remain available; an area that has
  never been loaded requires connectivity.

### The Recent Apps Button Does Not Work

Enable **A5 Cockpit Recent Apps** in Accessibility Settings. No other
accessibility service is required.

### The AI Assistant Icon Is Missing

Open **Launcher Settings > Assistant**, select a provider, save a valid key
and grant microphone access. Google Places is only needed for requests such as
“the nearest fuel station”.

### The Device Starts Another Launcher

Press Home, choose A5 Cockpit again and confirm **Always**. Also check the home
application in Android settings. Do not disable Quickstep or firmware
applications to force startup.

## Build

Developer requirements:

- JDK 21 or newer (CI uses Temurin 21; local builds are also verified with JDK 25);
- Android SDK Platform 37.2;
- Android SDK Build Tools compatible with Android Gradle Plugin 9.5.3;
- a 64-bit build system.

The Gradle wrapper is included:

```bash
./gradlew testDebugUnitTest lintRelease assembleDebug
./scripts/compile.sh
```

`scripts/compile.sh` runs tests, Lint and the optimized release build. It writes
the APK, its SHA-256 checksum and the R8 mapping, when present, to `out/`.

### Publish a release from the workstation

From a clean `master` checkout, run `./scripts/release-local.sh prepare`. It runs
the checks, builds and signs the APK, and verifies its package, version and
certificate. The APK and checksum are saved under `out/releases/<commit>/`.

After the owner authorizes this version, run `./scripts/release-local.sh publish`.
It pushes the source and tag together and publishes the prepared files on GitHub
Releases. It compares both uploaded files with the local copies before making the
draft public. Retry the same command after an interrupted upload. GitHub Actions
is available for manual CI runs.

Use a full Git checkout and Python 3. `python3 scripts/release-version.py version`
prints the version and Android versionCode for the current commit. Each first-parent
commit increments both as before. Put Android Build Tools (`aapt`, `apksigner`)
on PATH and authenticate the GitHub CLI with write access to the origin repository.

Keep the distribution keystore outside the repository. The prepare command reads
a private shell environment file at `~/.android/a5-cockpit-release/credentials.txt`
or uses the exported variables `A5_RELEASE_KEYSTORE_PATH`, `A5_RELEASE_STORE_PASSWORD`,
`A5_RELEASE_KEY_ALIAS` and `A5_RELEASE_KEY_PASSWORD`. Keep a secure backup so
installed copies can continue to receive updates.

### Emulator and Replay

The project uses the `A5_Navifly_API_34` AVD with Android 14 (API 34), Google APIs x86_64, a 2400×896 landscape display at 320 dpi, 8 GB of RAM and the Madrid time zone. Run these commands once to create it.

```bash
"$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager" 'system-images;android-34;google_apis;x86_64'
./scripts/setup-navifly-avd.sh
```

CAN/GPS replay sets A5 Cockpit as the default home app and grants it location access on this AVD. Other virtual devices stay unchanged.

```bash
python3 -m pip install -r requirements-emulator.txt
./scripts/emulator.sh --replay /path/to/can_bus_log.jsonl
```

To synchronise files available to Android's document picker:

```bash
./scripts/emulator.sh \
  --replay /path/to/can_bus_log.jsonl \
  --files /path/to/files
```

They are stored under `Downloads/A5-Cockpit`, and later file changes are
synchronised through ADB while the script keeps running.

## Security, Documentation and Contributing

No API key is bundled with the project. Never publish `.env`, signing keys,
device dumps, private APKs or diagnostic files. Read [SECURITY.md](SECURITY.md)
before distributing an APK.

The technical documentation index is in [docs/INDEX.md](docs/INDEX.md). Read
[CONTRIBUTING.md](CONTRIBUTING.md) before contributing, especially the rules for
translations, assets and test data.

## Licence

Original project code is released under the [MIT Licence](LICENSE).
Dependencies, map data, trademarks and third-party visual assets remain under
their respective terms; see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

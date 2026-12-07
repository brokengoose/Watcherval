# Watcherval

A minimal, glanceable dual-ring interval training timer built natively for **Wear OS** using Kotlin and Jetpack Compose for Wear OS Material 3.

**[Visit the Watcherval Promo Page & Interactive Demo →](https://brokengoose.github.io/Watcherval/)**

<p align="center">
  <img src="docs/screenshots/setup.png" alt="Setup screen" width="175" />
  <img src="docs/screenshots/sets_picker.png" alt="Sets picker with total duration" width="175" />
  <img src="docs/screenshots/timer_set1.png" alt="Active timer during Set 1" width="175" />
  <img src="docs/screenshots/timer_set2.png" alt="Active timer during Set 2" width="175" />
  <img src="docs/screenshots/timer_ambient.png" alt="Always-On Display ambient mode" width="175" />
</p>

## Features

- **Simple 3-input setup:** Configure **Set 1** (`mm:ss`, min `0:10`), **Set 2** (`mm:ss`, `0:00` or `0:10+`), and **Number of sets** (`1–99`), with 10-second steps on duration pickers and circular wrap-around (`1 ↔ 99`) plus live total workout duration in the sets picker.
- **Dual countdown rings (start full, empty clockwise):**
  - **Outer ring:** Tracks total workout time remaining across `(Set 1 + Set 2) × sets`.
  - **Inner ring:** Proportionally split into two distinct colors for Set 1 and Set 2, starting full and draining once per cycle (or displaying Set 1 only when Set 2 is `0:00`).
- **Minimal workout dial:** Large tabular digital countdown (`mm:ss`) with **Pause / Resume** (or **Restart** on completion) and **Stop** (with confirmation dialog).
- **Wear OS system dynamic colors:** Uses `dynamicColorScheme` on Wear OS 6+ to match your watch face palette, with a high-contrast OLED fallback palette.
- **Haptic & audio cues:** Single vibration + single chime on every set change, and a double vibration + double chime when all sets finish, respecting silent mode and system volume.
- **Background & Always-On Display support:** Runs in a foreground service (`specialUse`) with a partial wake lock while active, exposes a Wear OS `OngoingActivity` watch-face indicator, and updates the Always-On Display every 10 seconds as well as immediately on every set transition.
- **Last-settings persistence:** Automatically remembers your last Set 1, Set 2, and Sets values with Jetpack DataStore.

## Build & Test

Requires **JDK 25** (or compatible Gradle JDK) and Android SDK platform `android-37.0` (`minSdk = 30`, `targetSdk = 36`, `compileSdk = 37`).

```bash
# Run unit tests and build the debug APK
./gradlew testDebugUnitTest assembleDebug
```

The debug APK is generated at `app/build/outputs/apk/debug/app-debug.apk`.

## Installing on a Wear OS Watch (Wireless ADB)

1. Enable **Developer options** on the watch (**Settings → System → About → Versions**, tap **Build number** 7 times).
2. Enable **ADB debugging** and **Wireless debugging** under **Settings → Developer options**.
3. Pair and connect over Wi-Fi:
   ```bash
   adb pair <watch-ip>:<pairing-port> <pairing-code>
   adb connect <watch-ip>:<connection-port>
   adb install -r app/build/outputs/apk/debug/app-debug.apk
   ```

## License

Licensed under the [MIT License](LICENSE).

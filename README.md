# WristScope

A standalone Wear OS app with three instruments: a sound level meter, a GPS speedometer and a
vibration meter. Each has an analog and a digital face driven by the same measurements. It needs no
phone and no internet connection.

| Sound | Speed | Vibration | Vibration, digital |
|---|---|---|---|
| ![Analog sound meter reading 61 dB(A), marked uncalibrated](docs/images/sound-analog.png) | ![Analog speedometer reading 0.0 km/h with a GPS fix](docs/images/speed-analog.png) | ![Analog vibration meter reading 0.94 m/s² RMS](docs/images/vibration-analog.png) | ![Digital vibration face, ready to start](docs/images/vibration-digital.png) |

Screenshots are from a Galaxy Watch7.

## Features

- **Sound:** live level, average (Leq), minimum, maximum, peak and an estimated noise dose
- **Speed:** current, average and maximum speed, distance and GPS accuracy
- **Vibration:** RMS, peak, dominant frequency, waveform and spectrum
- Sessions that continue with the screen off, with an ambient screen and an ongoing notification
- Session history with charts, and CSV or JSON export
- Calibration, alerts, battery modes and a Tile

## Status

Version 1.0.0. On a Galaxy Watch7 (Android 17), all three instruments have been checked for live sensor
readings, running at the same time, and saving to history. Accuracy against reference instruments, speed
while moving, battery use and long background sessions have **not** been tested yet. See
[docs/DEVICE_TESTS.md](docs/DEVICE_TESTS.md).

Sound levels are estimates until you calibrate the watch, and can be off by 10 dB or more. They are
marked `UNCAL EST`. WristScope is not a certified instrument: do not use it for hearing safety or
compliance decisions.

## Privacy

- The microphone and GPS start only when you start a measurement or calibration.
- Raw audio is never stored; only calculated levels are.
- The app makes no network requests of its own. Sessions stay on the watch unless you export them.

## Requirements

- Wear OS 3 or later (API 30+). Target API is 37.
- JDK 17 or later and the Android SDK. Gradle downloads itself and the SDK platform it needs.
- `local.properties` with `sdk.dir`, which Android Studio creates when you open the project.

## Build

```
./gradlew :app:assembleDebug        # app/build/outputs/apk/debug/app-debug.apk
./gradlew :app:testDebugUnitTest    # unit, session and UI tests; no device needed
./gradlew :app:assembleRelease      # app/build/outputs/apk/release/app-release.apk
```

UI tests also save screen images to `app/build/screens`.

### Release signing

The release build reads `keystore.properties` in the project root. Without it the APK is unsigned.

```
storeFile=keystore/wristscope-release.jks
storePassword=...
keyAlias=wristscope
keyPassword=...
```

Both the keystore and this file are ignored by git. Back them up: an app update must be signed with
the same key.

## Install on a watch

1. On the watch, open Settings, About, and tap the build number seven times.
2. In Developer options, turn on ADB debugging and Wireless debugging.
3. Choose Pair new device, then run `adb pair <ip>:<pairing port>` and `adb connect <ip>:<port>`.
4. Run `adb -s <ip>:<port> install app/build/outputs/apk/release/app-release.apk`.

## Exports

A session saved as CSV or JSON goes to `Download/WristScope` on the watch. Copy it with
`adb pull /sdcard/Download/WristScope`. Values are in SI units or dB whatever the display units.

## Documentation

- [docs/MEASUREMENTS.md](docs/MEASUREMENTS.md): how each number is calculated and what limits it
- [docs/ARCHITECTURE.md](docs/ARCHITECTURE.md): code layout, session lifecycle, background rules
- [docs/DEVICE_TESTS.md](docs/DEVICE_TESTS.md): checks to run on a real watch before release

## License

Licensed under the [Apache License 2.0](LICENSE).

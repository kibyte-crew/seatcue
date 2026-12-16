# SeatCue (Android)

Android app that watches BookMyShow seat availability and alerts you. Package `app.seatcue`, minSdk 30.

## Requirements

- JDK 17 (macOS: `brew install openjdk@17`, then
  `export JAVA_HOME=$(brew --prefix openjdk@17)/libexec/openjdk.jdk/Contents/Home`)
- Android SDK with `platform-tools`, `platforms;android-37.2` and `build-tools;37.0.0`
  (`sdkmanager --sdk_root=$HOME/Library/Android/sdk ...`), and `android/local.properties` containing
  `sdk.dir=/Users/<you>/Library/Android/sdk` (git-ignored).

## Build and test

```sh
cd android
./gradlew assembleDebug testDebugUnitTest
```

## Install on a phone

```sh
./gradlew installDebug
```

### Wi-Fi debugging (Android 11+)

1. Phone: Settings > Developer options > Wireless debugging > on.
2. Pair once: tap "Pair device with pairing code", then `adb pair <ip>:<pairing-port>` and enter the code.
3. Connect: `adb connect <ip>:<port>` (port shown on the Wireless debugging screen).
4. `adb devices` should list the phone; then run `./gradlew installDebug`.
5. Logs: `adb logcat -s SeatCue`.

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

## Background verification

The watch is a foreground service (`specialUse`) that must keep running through screen-off, Doze, reboots and app updates.
None of this can be checked on a JVM; do it once on the phone and fill in the results. Needs: notifications allowed, battery
set to Unrestricted (Settings > Apps > SeatCue > Battery), and one alert that stays active for the whole session (a fixed show
later today to exercise seat watching; dates only, no seat watching, for the Stage 1 checks). Keep `adb logcat -s SeatCue`
open in a second terminal. A tick shows up as a log line per alert event; silence is fine while nothing happens, so also
watch the notification's "Last check HH:mm", which moves on every poll.

How the watch stays awake (so you know what to expect):

- Seat watching (any alert has watched shows): one partial wake lock `SeatCue:watch` is held the whole time (renewed each pass).
  A watchdog alarm is armed a minute after the planned next wake and re-armed by every pass, so it only fires if the service's
  loop or process died; it then restarts the service.
- Stage 1 only: the wake lock is released between passes and an exact `RTC_WAKEUP` alarm (`AlarmReceiver`) brings the service
  back; the service's own timer is the normal path when the phone is not dozing. In Doze the alarm is rate-limited by Android
  (roughly one per 9 minutes), so a 5-minute Stage 1 poll can be late there. That is expected.
- After a reboot the watch resumes only after the first unlock: the database lives in credential-encrypted storage, so
  `BOOT_COMPLETED` (which Android delivers after unlock) is the earliest it can read the alerts. Until then nothing is watched.
- The notification names alerts that need a look: "Watching 3 alerts · 1 failing · 1 stopped" (failing: a part failed 5 polls
  in a row, even behind a match; stopped: every part gave up, see the alert card).

| # | Check | How | Expect | Result |
|---|-------|-----|--------|--------|
| 1 | Foreground, ongoing notification | Create an alert, open the app | Ongoing "Watching 1 alert" notification, "Last check HH:mm" updates. On Android 14+ the user can swipe it away; the next pass posts it again (check this) | |
| 2 | Stage 1, screen off | Stage 1-only alert, screen off 30 min | "Last check" kept moving about every 5 min; `adb shell dumpsys alarm \| grep -B2 -A6 app.seatcue` shows an `RTC_WAKEUP` alarm; `adb shell dumpsys power \| grep SeatCue` shows no held lock between passes | |
| 3 | Seat watching, screen off | Alert with a fixed future show, screen off 30 min | Polls about every 60 s the whole time; `dumpsys power \| grep SeatCue:watch` shows the lock held | |
| 4 | Doze | `adb shell dumpsys battery unplug`, `adb shell dumpsys deviceidle force-idle`, wait 20 min, then `dumpsys deviceidle unforce` and `dumpsys battery reset` | Polls continue (may be delayed, Stage 1 by up to ~10 min); nothing missed once out of Doze | |
| 5 | Reboot | `adb reboot`, unlock (watching starts only after the first unlock), do not open the app | Within ~1 min of unlocking the ongoing notification is back and `adb shell dumpsys activity services app.seatcue` lists `WatchService` | |
| 6 | App update | With the service running: `./gradlew installDebug` (don't open the app) | Service is back after the install (`MY_PACKAGE_REPLACED`); if Android refuses to start it from that broadcast, `ForegroundServiceStartNotAllowedException` is in logcat: note the Android version | |
| 7 | Process killed | `adb shell pidof app.seatcue`, then `adb shell kill <pid>` | Service comes back by itself (sticky restart, or the alarm: at the due time in Stage 1 mode, within about 2 minutes via the watchdog while seat watching) | |
| 8 | Force-stop | `adb shell am force-stop app.seatcue` | Watching stops and stays stopped (Android's rule); opening the app starts it again | |
| 9 | No active alerts | Pause or delete the last alert | Notification disappears and `dumpsys activity services app.seatcue` shows no `WatchService` (paused and ended alerts count as inactive); resuming one brings it back | |
| 10 | Failing label | Airplane mode for ~10 min with an alert active | Title becomes "Watching N alerts · 1 failing" after 5 failed polls, recovers when the network is back | |
| 11 | Exact alarm fallback | Android 12/12L: Settings > Special app access > Alarms & reminders > SeatCue off | Stage 1 alarm is still set (inexact), polls continue; exact alarms are permanent on 13+ (`USE_EXACT_ALARM`) so this only applies to 31-32 | |
| 12 | OEM battery killers | Repeat 2 and 3 overnight with the phone's own battery manager at its strictest setting | Note per brand what it takes to keep the service alive | |

Record phone model, Android version and date next to the results.

## Seat alarm, notifications and ntfy

- First seat match of a show: `seat_alarm` channel (high, alarm sound, bypasses DND), full-screen `AlarmActivity` over the lock
  screen, and `AlarmService` (foreground, `specialUse`) looping the default alarm ringtone on the alarm stream with vibration
  until Stop / Dismiss / slide-to-open, or for 5 minutes; then the notification stays, silent. Why its own service: the watch
  service stops itself when no alert is active, and an alarm can be an alert's last act.
- Later matches in the same show: normal `matches` notification ("4 more seats opened . middle rows H, J"). Listed shows: `matches`.
  Failing / stopped: `health`. Every one has a Book action (BookMyShow seat page).
- ntfy (Settings, off by default): the same texts are POSTed to `<server>/<topic>` (`Priority: urgent` for alarms, `Click` = booking URL).
- The alarm rings on the alarm volume: if that is at zero, silent mode will not help.
- Samsung / Android 14+: Settings > Apps > SeatCue > Notifications must allow "Full screen notifications" (Special app access >
  Full screen intents), and the `seat_alarm` channel's "Override Do Not Disturb" must stay on.

### Debug-only tools (debug builds, not in release)

Debug builds install as `app.seatcue.debug` (launcher label "SeatCue dev"), next to the release `app.seatcue`. `DebugReceiver` lives in `src/debug`; `e2e/adb.sh broadcast DEBUG_SEED|DEBUG_ALARM|DEBUG_CLEAR|DEBUG_APPEARANCE` addresses it. Sample spec (fixed show; set `startsAt`, `date`, `sessionId` to a future real show; `eventCode` in the spec is the movie):

```sh
SPEC='{"city":"hyderabad","regionCode":"HYD","movieQuery":"idupu kayitham","movieTitle":"Idupu Kayitham","eventGroup":null,"format":null,"languages":[],"venueCodes":["ALUC"],"dates":["20261217"],"windows":[],"fixedShow":{"venueCode":"ALUC","venueName":"ALLU Cinemas: Kokapet","date":"20261217","sessionId":"8083","eventCode":"ET00526528","title":"Idupu Kayitham","edition":"2D","language":"Telugu","attributes":"DOLBY CINEMA","screen":"SCREEN 1","startsAt":"2026-12-17T20:00"},"seats":{"count":2,"together":true,"rows":null,"centre":false,"category":null,"pickedSeatIds":null,"watchSeats":true},"eventCode":"ET00526528"}'
adb shell am broadcast -n app.seatcue.debug/app.seatcue.debug.DebugReceiver -a app.seatcue.DEBUG_SEED --es spec "'$SPEC'"
adb shell am broadcast -n app.seatcue.debug/app.seatcue.debug.DebugReceiver -a app.seatcue.DEBUG_ALARM    # rings through the real alarm path for a paused debug alert ("DEBUG matched alert", G10 + G11, offline seat map); slide to open shows its Match
adb shell am broadcast -n app.seatcue.debug/app.seatcue.debug.DebugReceiver -a app.seatcue.DEBUG_CLEAR    # deletes every alert
adb shell am broadcast -n app.seatcue.debug/app.seatcue.debug.DebugReceiver -a app.seatcue.DEBUG_APPEARANCE --es theme FROST --es mode LIGHT   # theme BOREALIS|FROST|MATERIAL_YOU, mode SYSTEM|DARK|LIGHT
adb shell am broadcast -n app.seatcue.debug/app.seatcue.debug.DebugReceiver -a app.seatcue.DEBUG_APPEARANCE --ez restore true                      # puts back the look the first change found
```

Release check (no debug receiver in the shipped manifest):
`./gradlew assembleRelease && grep -c DebugReceiver app/build/intermediates/merged_manifests/release/processReleaseManifest/AndroidManifest.xml` prints `0`.

### Alarm on-device checklist

| # | Check | How | Expect | Result |
|---|-------|-----|--------|--------|
| A1 | Locked + silent + DND | Lock the phone, ringer silent, DND on, then `DEBUG_ALARM` | Screen wakes with the alarm screen over the lock screen, alarm rings and vibrates | |
| A2 | Slide to open | Slide the knob right | Ringing stops, unlock prompt, app opens | |
| A3 | Auto-stop | Leave it ringing 5 min | Ringing stops by itself, notification stays, no sound | |
| A4 | Dismiss / Stop | Tap "Dismiss" on the screen, or "Stop" in the notification | Ringing stops, notification gone | |
| A5 | Second alarm while ringing | `DEBUG_ALARM` twice | One ring, text updates | |

### Results — 2026-12-16, Samsung SM-S948B, Android 17 (One UI, build CP2A.260605.016), debug build `f9753d6`

Battery set to Unrestricted, notifications allowed. Three real alerts at ALLU Cinemas: Kokapet.

| Check | Result |
|---|---|
| A1 Locked + silent + DND | Pass: screen woke, alarm screen over lock screen, rang (alarm stream) and vibrated. Logcat shows "AudioHardening … would be muted" for USAGE_ALARM, log-only on this build |
| A2 Slide to open | Pass after fix `f9753d6` (missing VIBRATE crashed the stop path) |
| A3 Auto-stop | Pass: stopped at 5 min, silent notification stayed, alarm volume restored |
| A4 Dismiss | Pass |
| A5 Second alarm while ringing | Pass: one ring |
| Real alarm | Pass: fixed show with free seats rang within 20 s of creating the alert; sold-out show (647/647 sold) correctly never rang |
| 2 Stage 1, screen off | Pass: polls exactly every 5 min for 30 min |
| 3 Seat watching, screen off | Pass: polls exactly every 60 s for 30 min, wake lock held |
| 4 Doze (forced, unplugged) | Pass: 60 s / 5 min cadence unchanged for 20 min |
| 5 Reboot | Pass: service back ~1 min after first unlock without opening the app |
| 6 App update | Pass: service back ~11 s after `install -r` |
| 7 Process killed | Pass: restarted within 3 s |
| 9 No active alerts | Pass: service, notification, wake lock and alarms all gone |
| 8, 10, 11, 12 | Not run (8 is Android's rule; 10 needs the network off, which drops Wi-Fi adb; 11 is Android 12 only; 12 is an overnight test) |

Notes: after two crashes in a row Android ignored background broadcasts to the app until it was opened once. Follow-up notifications fired 6 times in 20 min for a show with ~400 free seats (released payment holds); kept as designed.

## Measuring smoothness (bench build)

The debug build runs unoptimised Compose and overstates jank, so measure on the `bench` build: R8 + resource shrinking like
release, not debuggable, signed with the debug key (not the release key), package `app.seatcue.bench`, label "SeatCue bench".
It installs next to `app.seatcue` and `app.seatcue.debug` and has no debug receiver.

```
./gradlew :app:installBench
adb shell dumpsys gfxinfo app.seatcue.bench reset
adb shell input tap <x> <y>        # e.g. the Home gear, wait ~2.5 s, then: adb shell input keyevent 4
adb shell dumpsys gfxinfo app.seatcue.bench   # Janky frames %, 50th/90th/99th percentile
```

Target: janky frames <= 5%. Report the 90th/99th percentile. Use direct `adb shell input tap`, not tools that stall the UI thread.

Results, 2026-12-17, Samsung SM-S948B, 3 runs each (janky %, 90th / 99th percentile ms):

| Transition | debug | bench |
|---|---|---|
| Home -> Settings -> back | 6.8, 6.8, 5.4 %; p90 11-12; p99 53-65 | 3.8, 2.5, 3.9 %; p90 9; p99 20-22 |
| City sheet open -> back | 4.0, 3.9, 2.6 %; p90 11-14; p99 17-150 | 4.0, 1.3, 2.6 %; p90 6-12; p99 12-113 |

The occasional 100+ ms p99 is a single first-frame outlier (sheet first composition), present on both builds.

### Baseline profile

`:baselineprofile` (Macrobenchmark journeys) generates `app/src/main/generated/baselineProfiles/baseline-prof.txt` (+ `startup-prof.txt`), which release and bench ship via `androidx.profileinstaller`.
Regenerate on the phone (unlocked): `./gradlew :app:generateReleaseBaselineProfile`. It installs only `app.seatcue.baseline` (a `.baseline` applicationId suffix is forced on every
profile variant, and the build fails otherwise), so the release app `app.seatcue` is never touched. Journeys: cold start, city sheet, Create through Review and back (never saves), Settings > Appearance.

Bench with vs without the app profile (without = library profiles only), Samsung SM-S948B, 2026-12-17, after
`cmd package compile -f -m speed-profile`, at least 3 valid runs per cell (runs where a stray tap left the screen were discarded and redone).
Janky frames %, then 90th / 99th percentile frame time in ms.

| Measure | without profile | with profile |
|---|---|---|
| Cold start `am start -W` TotalTime | 101, 106, 97 ms; second set 89, 90, 102 ms | 117, 110, 85 ms |
| City sheet open | 2.2, 2.2, 2.2 % (5-6 / 8-14) | 0.0, 0.0, 0.0 % (5 / 6-7) |
| Create step 1 -> 2 slide | 2.0, 2.0, 2.0 % (7-8 / 20-23) | 2.0, 2.0, 2.0 % (6-9 / 15-22) |
| Movie search field focus, step 1 (keyboard opens) | 8.1, 10.5, 10.3, 8.9 % (7-9 / 15-17), about 57 frames | 8.2, 11.1, 9.4 % (5-10 / 13-17), 53-61 frames |
| In-app Back with the theatre dropdown and keyboard open, step 2 | 6.8, 4.5, 2.3 % (7-8 / 14-32) | 2.2, 1.1, 1.1 % (7-10 / 10-15) |

What this shows: cold start does not change measurably (the two sets overlap). The profile helps the city sheet (2.2 to 0 %) and Back with the
dropdown open (2.3-6.8 to 1.1-2.2 %); the step slide was already at 2 %. Search field focus stays at 8-11 % either way: about 5 janky frames
while the system keyboard animates in, which the profile does not change (accepted as the keyboard's own animation, not a SeatCue transition).

## Release pass — 2026-12-17

Build `3f3932d`, signed release (`app.seatcue`, versionCode 1, versionName 0.1.0), Samsung SM-S948B, Android 17.

- `./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleRelease`: 1035 tests pass; lint 0 errors, 25 warnings (ModifierParameter 7, UseKtx 6, VectorPath 5, ConfigurationScreenWidthHeight 2, AutoboxingStateCreation 2, UnusedAttribute, BatteryLife, LocalContextResourcesRead).
- Installed in place over the owner's 2026-12-16 build (same release key, data kept; the phone had no alerts yet). After the update: Home, Settings, Appearance and Create steps 1-2 (AMB Gachibowli formats) walked by hand, nothing saved.
- The e2e flows (`android/e2e`) drive the debug build: they tap by test tag and use the debug receiver (seeding, appearance), which release builds do not have. They were run on the debug build at each task; release was checked by hand as above.
- Still different from the mocks, on purpose: Home poster cards (owner's option B, `docs/design/mockups/poster-options.html`), the round step button on Create (option C), the alert details screen (owner mock `alert-details.html`). Known gaps: search-field focus is 8-11 % janky while the keyboard animates (system animation); empty, error and "nothing yet" states are plain text (planned polish).

## Sharing with friends

### Build the APK

```sh
./gradlew assembleRelease
```

Output: `app/build/outputs/apk/release/app-release.apk` (signed and minified). Signing reads `android/keystore.properties`
(git-ignored); without it the build still works but the APK is unsigned and cannot be installed.

### Install

1. Send the APK to the phone (chat app, Drive, cable).
2. Open it from the file manager or browser. Android asks to allow "Install unknown apps" for that app (Settings > Apps >
   Special access > Install unknown apps); allow it, go back and tap Install.
3. Requires Android 11 or newer.

### First-run setup checklist

The app's setup screen shows each item as done or not. Do all of them:

- **Battery: Unrestricted** (Settings > Apps > SeatCue > Battery). This is the critical one. It lets watching survive deep sleep
  (Doze) and restart within seconds after the system kills the app. With the default "Optimized" setting, checks get delayed or stop.
- **Notifications**: allow them, otherwise no alert is ever shown.
- **Full-screen alarm** (Settings > Apps > SeatCue > Notifications > allow full-screen notifications, where the phone lists it): lets
  the alarm take over a locked screen.
- **Exact alarms**: allow "Alarms & reminders" if the setup screen asks.
- **Samsung**: Settings > Battery > Background usage limits: remove SeatCue from "Sleeping apps" and "Deep sleeping apps", and add it to
  "Never sleeping apps".
- **OnePlus / Oppo / Xiaomi**: enable Auto-start for SeatCue, and in the app's Battery page choose "Allow background activity" and lock the
  app in the recents screen (long-press its card > Lock).

### Updating

Install a newer APK over the old one; alerts and settings are kept. Android only accepts the update if it is signed with the
**same key** as the installed version.

**Back up `android/seatcue-release.jks` and `android/keystore.properties` somewhere safe (password manager, encrypted drive).
If they are lost, friends must uninstall the app (losing their alerts) before they can install a build signed with a new key.**
Never commit them; both are git-ignored.

### Known limits

- Uses unofficial BookMyShow APIs; BookMyShow can change or block them at any time and watching will stop working until the app is updated.
- The phone has to stay switched on, charged and online; a dead or powered-off phone cannot alert.
- Android 11+ only. Not distributed through Play Store, so no automatic updates.

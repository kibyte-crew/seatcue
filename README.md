<div align="center">

<img src="docs/logo.png" alt="SeatCue" width="120" height="120">

# SeatCue

**Stop refreshing. Your seat is about to open.**<br>
An Android app that watches BookMyShow in the background and rings a full-screen alarm the moment the seats you want open up, including seats shown as booked or blocked that get released later.

[![Latest release](https://img.shields.io/github/v/release/kibyte-crew/seatcue?label=release&color=5fe0c4)](https://github.com/kibyte-crew/seatcue/releases/latest)
[![License: MIT](https://img.shields.io/github/license/kibyte-crew/seatcue?color=33332f)](LICENSE)
![Android 11+](https://img.shields.io/badge/Android-11%2B-3ddc84)
![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7f52ff)

[Website](https://kibyte-crew.github.io/seatcue/) ·
[Download](https://github.com/kibyte-crew/seatcue/releases/latest) ·
[Privacy policy](https://kibyte-crew.github.io/seatcue/privacy) ·
[Report a bug](https://github.com/kibyte-crew/seatcue/issues/new)

</div>

---

> **Early software.** SeatCue uses BookMyShow's unofficial web APIs, which can change or be blocked at any time.
> Your phone has to stay on, charged and online, with battery set to *Unrestricted* for SeatCue, or checks get delayed.

## Screenshots

<p align="center">
  <img src="docs/screenshots/home.png" alt="My Alerts" width="160">
  <img src="docs/screenshots/movie.png" alt="Pick a movie" width="160">
  <img src="docs/screenshots/theatres.png" alt="Theatres, formats and dates" width="160">
  <img src="docs/screenshots/show.png" alt="Which show" width="160">
  <img src="docs/screenshots/seats.png" alt="Seat map" width="160">
</p>
<p align="center">
  <img src="docs/screenshots/review.png" alt="Review" width="160">
  <img src="docs/screenshots/alert-details.png" alt="Alert details" width="160">
  <img src="docs/screenshots/match.png" alt="Seats found" width="160">
  <img src="docs/screenshots/alarm.png" alt="The alarm" width="160">
  <img src="docs/screenshots/appearance.png" alt="Appearance" width="160">
</p>

## Why SeatCue

Good shows sell out in minutes, and then seats come back at random: payment holds time out, blocked seats are released.
BookMyShow doesn't tell you. SeatCue checks for you and rings like an alarm clock, so you can book before anyone else notices.

- **No SeatCue account and no SeatCue server.** Everything runs on your phone; your alerts never leave it.
- **No ads, analytics, crash reporters or trackers.** SeatCue talks to BookMyShow, and to an [ntfy](https://ntfy.sh) server only if you turn forwarding on. Nobody else.
- **Open source.** Read every line, build it yourself, and verify the APK you install.

## Features

| | |
|---|---|
| **Watch** | Two stages in a foreground service: show listings every 5 minutes; once shows exist, the seat maps of the earliest 5 every 60 seconds. Nothing runs when no alert is active. |
| **Ring** | Full-screen alarm over the lock screen, on the alarm volume, until you slide to open BookMyShow (stops by itself after 5 minutes). It rings only for seats that **newly** open, so a show that was already half empty doesn't wake you. |
| **Seats** | Mark any seat on the real seat map, including booked ones, so you hear when it's released; or use presets by Area (Centre, Any seat), Rows or Category. Seats needed, Together, wheelchair seats. Clear with Undo. |
| **Formats** | Format chips with logos (IMAX, Dolby Cinema, Dolby Atmos, 4DX, ScreenX, DTS:X, Barco…), built from what your theatres actually list, with "Lists X ✓ / Never listed X" per theatre. |
| **Theatres** | Every BookMyShow seat-map format, from multiplexes to single screens that restart row letters per class. Chain logos, with a monogram when a theatre has none. |
| **When** | Pick dates (Opening day, Premiere and Weekend marked) and a time of day, or one listed show. Fully sold-out shows are watched too: their released seats ring. |
| **Alerts** | A poster grid on Home; each alert has a details screen with its status (Watching, Waiting for shows, Failing, Paused, Ended), what it checks and when, Pause, Delete with Undo and *Watch again*. |
| **Look** | Frost and Material You themes, dark or light, true black, palettes, and a choice of app icons. |
| **Setup** | A first-run checklist for the phone settings that keep watching alive: battery, notifications, full-screen alarm, alarms. |
| **ntfy** | Optional: send the same alerts to a topic on the ntfy server you choose. |

## Install

SeatCue is distributed as an APK on GitHub, signed with the project's release key.

1. Download `SeatCue-X.Y.Z.apk` and `SeatCue-X.Y.Z.apk.sha256` from the [latest release](https://github.com/kibyte-crew/seatcue/releases/latest), on your phone.
2. Check the file is the one we published:
   ```sh
   sha256sum -c SeatCue-*.apk.sha256        # macOS: shasum -a 256 -c SeatCue-*.apk.sha256
   ```
3. Allow your browser or file manager to install unknown apps for this one install, open the APK, then run the setup checklist.
   Battery set to *Unrestricted* is the one that matters most.

Update by installing the newer APK over the old one. Your alerts and settings are kept. Requires Android 11 or newer.

## What SeatCue does not do

- It does not book, hold or pay for anything: it tells you, you book in BookMyShow.
- It cannot see a seat map BookMyShow does not send: a fully sold-out show has no map until seats open, so you watch it with Any seat or a preset.
- It cannot beat the phone: if Android stops background work (battery saver, a vendor's app killer), checks wait until the phone allows them again. The setup checklist shows what to fix.

## Build from source

You need JDK 17 and the Android SDK.

```sh
git clone https://github.com/kibyte-crew/seatcue.git
cd seatcue/android
./gradlew :app:assembleDebug
```

The APK is written to `android/app/build/outputs/apk/debug/`. A debug build is a separate app (`app.seatcue.debug`) that installs beside
the real SeatCue with its own alerts and settings. Release builds read their signing key from a git-ignored `android/keystore.properties`;
never commit it or the keystore. More in [android/README.md](android/README.md) (bench build, smoothness measurement, on-device checks)
and the full specification in [docs/SPEC.md](docs/SPEC.md).

### Checks

```sh
cd android
./gradlew :app:testDebugUnitTest :app:lintRelease
```

## Command-line tools

The repo also holds the original Node.js watchers (Node 18+) that poll BookMyShow and push alerts through ntfy.

| Script | What it does |
|---|---|
| `lookup.js` | Finds theatre codes, movie editions and session ids |
| `bms.js` | Watches one show for wanted seats opening up |
| `formats.js` | Watches for a movie being listed in a screen format at chosen theatres |

```sh
npm install
node lookup.js --help
node bms.js --help
```

Full documentation: [docs/cli.md](docs/cli.md).

## Project layout

| Path | Contents |
|---|---|
| `android/` | The app: Jetpack Compose UI, watch engine, BookMyShow client, alarm and notifications, Room storage |
| `android/e2e/` | adb-driven checks for a connected phone (debug build) |
| `*.js` | The command-line watchers |
| `tools/` | `capture-fixtures.js` (saves raw BookMyShow responses as Android test fixtures) and `landing/` (landing-page checks with Playwright) |
| `docs/` | The project website (GitHub Pages), the spec, screenshots and brand assets |

Built with Kotlin, Jetpack Compose, Material 3, Room, Coil and Kotlin coroutines; tested with JUnit and Robolectric.

## Contributing

Contributions are welcome. Read [CONTRIBUTING.md](CONTRIBUTING.md) first, and follow the [code of conduct](CODE_OF_CONDUCT.md).
Found a security problem? Please report it privately, as described in [SECURITY.md](SECURITY.md), not in a public issue.

## Credits and licence

Made by **KiByte Crew: Charged By Community**. Released under the [MIT License](LICENSE).

Icons: Lucide and Lucide Extended (ISC, see [docs/brand](docs/brand)). Format and cinema logos are trademarks of their owners and are
credited in the app's *Settings → About & licences*.

Website type: Bricolage Grotesque, Instrument Serif, Geist, Geist Mono and Manrope, all under the SIL Open Font License ([docs/assets/fonts](docs/assets/fonts/LICENSE-OFL.txt)).

SeatCue is an independent project. BookMyShow is a trademark of its owner, and SeatCue is not affiliated with or
endorsed by BookMyShow. Poster art and theatre logos shown in the app come from BookMyShow and belong to their owners. Use it for
personal alerts, and respect BookMyShow's terms.

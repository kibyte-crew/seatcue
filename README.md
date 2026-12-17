# SeatCue

**Stop refreshing. Your seat is about to open.** SeatCue is an Android app that watches BookMyShow in the background and rings a full-screen alarm the moment the seats you want open up, including seats BookMyShow shows as booked or blocked that get released later.

It runs entirely on your phone. No account, no cloud, no servers.

**Install:** download the APK from the [Releases page](https://github.com/kibyte-crew/seatcue/releases/tag/v0.1.0), open it on your phone (Android 11+), then follow the setup checklist. Details [below](#install).

## What it does

1. **Pick the movie** and the language you want to watch it in.
2. **Choose where, how and when:** tick your theatres, pick a format (IMAX, Dolby Cinema, 4DX...), a date and a time of day.
3. **Say which seats count:** mark seats on the real seat map, or set rules (how many, together, centre, a row range, a category).
4. **Read it back:** SeatCue turns your choices into one plain sentence so you know exactly what it is waiting for.
5. **It rings.** When a matching seat opens, a full-screen alarm takes over the lock screen until you slide to open BookMyShow and book.

## Screenshots

<table>
  <tr>
    <td align="center"><img src="docs/screenshots/home.png" width="220" alt="Home screen"><br><sub>1. Home: your alerts</sub></td>
    <td align="center"><img src="docs/screenshots/movie.png" width="220" alt="Pick a movie"><br><sub>2. Pick a movie</sub></td>
    <td align="center"><img src="docs/screenshots/theatres.png" width="220" alt="Theatres and formats"><br><sub>3. Theatres and formats</sub></td>
    <td align="center"><img src="docs/screenshots/seats.png" width="220" alt="Seat map"><br><sub>4. Seats</sub></td>
  </tr>
  <tr>
    <td align="center"><img src="docs/screenshots/review.png" width="220" alt="Review"><br><sub>5. Review</sub></td>
    <td align="center"><img src="docs/screenshots/alert-details.png" width="220" alt="Alert details"><br><sub>6. Alert details</sub></td>
    <td align="center"><img src="docs/screenshots/appearance.png" width="220" alt="Appearance settings"><br><sub>7. Appearance</sub></td>
    <td></td>
  </tr>
</table>

## Features

- **Background watching in two stages.** Stage 1 checks show listings every 5 minutes; once shows exist, Stage 2 reads the seat maps of the earliest 5 shows every 60 seconds. Nothing runs when no alert is active.
- **Rings only for newly opened seats.** Follow-up matches in the same show arrive as normal notifications.
- **Full-screen alarm** over the lock screen, on the alarm volume, for up to 5 minutes or until you slide to open.
- **Mark any seat, including booked ones**, so you are alerted if it is released. Presets by Area, Rows or Category.
- **Format fit per theatre**, with format and theatre logos: see which of your ticked theatres list the format you want, and which never do.
- **Works with all three BookMyShow seat-map formats.**
- **ntfy forwarding** (off by default): send the same alerts to a topic on the ntfy server you choose.
- **Themes and icons:** Borealis, Frost and Material You themes, dark or light, plus a choice of app icons.
- **First-run setup checklist** for battery (Unrestricted), notifications and alarms, so watching survives deep sleep.

## Install

1. Download the APK from the [v0.1.0 release](https://github.com/kibyte-crew/seatcue/releases/tag/v0.1.0) on your phone.
2. Open it from your browser or files app. Android asks to allow "Install unknown apps" for that app; allow it, go back and tap Install.
3. Open SeatCue and run the setup checklist (battery set to Unrestricted, notifications, full-screen alarm, alarms and reminders). Battery is the important one: with the default "Optimized" setting, checks get delayed or stop.

Requires Android 11 or newer (minSdk 30). SeatCue is not on the Play Store, so there are no automatic updates: to update, download the newer APK and install it over the old one. Alerts and settings are kept.

The phone has to stay switched on, charged and online. SeatCue uses unofficial BookMyShow APIs, which BookMyShow can change or block at any time.

### Build from source

Needs JDK 17 and the Android SDK. In short:

```sh
cd android
./gradlew :app:assembleRelease
```

Signing reads an untracked `android/keystore.properties`, which is never committed. Without it the build works but the APK is unsigned. See [android/README.md](android/README.md) for the full setup, testing and on-device verification notes.

## Command-line tools

The repo also holds the original Node.js scripts that poll BookMyShow and push alerts through ntfy. They need Node.js 18 or newer.

| Script | What it does |
|---|---|
| `lookup.js` | finds theatre codes, movie editions and session ids |
| `bms.js` | watches for wanted seats opening up in one show |
| `formats.js` | watches for a movie being listed in a given screen format at chosen theatres |

```sh
npm install
node lookup.js --help
node bms.js --help
```

Full documentation: [docs/cli.md](docs/cli.md).

## Privacy

Everything stays on your phone. There is no SeatCue server, account, analytics or crash reporting. SeatCue sends requests only to BookMyShow, and, if you set up ntfy forwarding, alert messages to the ntfy server you choose.

## Disclaimer

SeatCue is not affiliated with or endorsed by BookMyShow. It is for personal use; respect BookMyShow's terms of service. Movie poster art and theatre logos belong to their owners.

Built by SeatCue contributors.

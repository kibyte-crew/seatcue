# Changelog

All notable changes to SeatCue are documented here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [0.1.0] - 2026-12-17

First release of the SeatCue Android app (`app.seatcue`, Android 11+).

### Added

- Background watching in two stages: show listings every 5 minutes, then seat maps of the earliest 5 shows every 60 seconds. A foreground service keeps it running through screen-off, Doze, reboots and app updates, and nothing runs when no alert is active.
- Full-screen seat alarm over the lock screen, on the alarm stream with vibration, for up to 5 minutes or until you slide to open. The alarm rings only for newly opened seats; later matches in the same show are normal notifications.
- Create-alert flow: movie and language, theatres and dates (first week plus "More dates"), time-of-day windows, seats, and a plain-sentence review.
- Seat map with tap, drag and row marking. Any seat can be marked, including seats BookMyShow shows as booked or blocked, to be alerted when they are released. Presets by Area, Rows or Category, a wheelchair rule, and Clear with undo.
- Support for all three BookMyShow seat-map formats, including the PVR/INOX layout with accessible seats and the zone layout used by AMB, Cinepolis Lulu and others, plus halls with drawn columns or repeated row letters.
- Format fit per theatre: format chips built from what the ticked theatres actually list, with format logos and theatre logos (chain logo or monogram fallback).
- Match screen with a live seat re-check, show ticket with a starts-in tag, and an alert details screen.
- Poster cards and banner art on Home, with a notice when BookMyShow marks a show sold out.
- Themes (Borealis, Frost, Material You) in dark or light, the SeatCue brand icon set with selectable app icons, and TalkBack names and roles throughout.
- First-run setup checklist for battery, notifications, full-screen alarm and exact alarms, with one-tap fixes.
- Optional ntfy forwarding of alert texts to a server and topic you choose (off by default).
- Release build with R8, resource shrinking and a baseline profile.

### Command-line tools

- The Node.js watchers `lookup.js` (theatre codes, editions, session ids), `bms.js` (seat watcher) and `formats.js` (format watcher) are documented in [docs/cli.md](docs/cli.md).
- `bms.js` now reads the third ("zone") seat-map format used by AMB, Cinepolis Lulu and others, and the PVR/INOX seat layout.

### Upgrading from the 2026-12-16 build

- Alerts at AMB, Cinepolis Lulu and other theatres with the zone seat-map format that show Stopped were stopped by a layout the earlier build could not read. Delete them and create them again.
- Alerts with marked seats at single screens that repeat row letters per class (the same letters again in each class) were saved with seat ids that did not tell the classes apart. Delete them and create them again.

[0.1.0]: https://github.com/kibyte-crew/seatcue/releases/tag/v0.1.0

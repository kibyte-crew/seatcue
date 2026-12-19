# Changelog

All notable changes to SeatCue are documented here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

### Added

- Create: a "Selected" card for a movie picked from search, monogram tiles for movies without a poster, a mini-ticket show picker, and a notify-only card.
- Create: wide halls open zoomed in on the seat map, with row letters pinned on the left, zoom (Fit, +, -) and pan controls, and a pan bar that screen readers can move.
- Create review: a warning callout with an icon when a format is not listed, icons, jump-back chips to edit each part, and a gently breathing Next button glow.
- Alert details: a Status card for waiting and running alerts, a paused banner, clearer wording for ended alerts, and icons on the buttons.
- Match: buttons with icons.
- My Alerts: a first-run welcome.
- Settings: list icons, city landmark glyphs, a Setup dialog with numbered steps, Appearance with stacking, a preview and captions, an ntfy explainer with a test notification, and About links and header (showing the icon you chose).
- An opening animation.

### Changed

- Motion is on app-wide.
- Frost's glass cards are darker.
- The Borealis theme is removed; Frost is now the default theme, with its first palette. Anyone who had Borealis selected opens as Frost, and every other setting is kept.

## [0.2.0] - 2026-12-19

A polish and fix release: a new Frost look, a clearer alarm, and many layout fixes found on a real phone.

### Changed

- Alarm screen: slide to book opens BookMyShow straight away (after unlock on a locked phone); "See seats first" opens the match and "Dismiss" stops the ring. The glow ring no longer overlaps the title, and the slider is a padded pill.
- Frost theme: a soft aurora mesh backdrop with film grain replaces the flat circles, Glass intensity now visibly frosts every card, and selected chips, main buttons and finished steps are solid ink with a tick instead of faint grey glass.
- Alert details ticket: real cut-out notches, month and year under the dates, "Any time", labelled Format and Seats lines, the date line kept on one line, and the card sized to its content.
- Format chips and badges: logos sit on the same line as their words; the Barco tile keeps its size.
- Home: says when nothing is being watched instead of featuring an ended alert; seat chips wrap inside the card; a themed "Alert deleted · Undo" bar.
- Seat map: Undo sits next to Clear in the map's legend row.
- Create: leaving a half-made alert asks before discarding it.
- Scrolling content fades under pinned headers and floating buttons instead of being cut off.
- Material You with a grey wallpaper keeps obvious selected states, and its first palette swatch shows the wallpaper's colours.
- The app icon no longer follows the theme by default (choose it in Appearance; an earlier choice is kept).
- Borealis draws its film grain when Film grain is on.

### Fixed

- The alarm screen stops keeping the screen on once slide-to-book has stopped the ring and the unlock is cancelled.
- Large text: alarm links wrap, the discard dialog wraps, and the legend row no longer jumps when Clear changes.

### Upgrading

Install the new APK over 0.1.0; alerts and settings are kept.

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

[0.2.0]: https://github.com/kibyte-crew/seatcue/releases/tag/v0.2.0
[0.1.0]: https://github.com/kibyte-crew/seatcue/releases/tag/v0.1.0

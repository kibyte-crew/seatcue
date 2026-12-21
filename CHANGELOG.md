# Changelog

All notable changes to SeatCue are documented here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/).

## [Unreleased]

## [0.3.0] - 2026-12-21

A design release: every screen was redrawn to the new look, tickets and seat marks were rebuilt, and movie lists and posters load much faster.

### Added

- Create: a "Selected" card for a movie picked from search, a not-found state that lets you set an alert with the title as typed, monogram tiles for movies without a poster, a mini-ticket show picker, and a notify-only card.
- Create: wide halls open zoomed in on the seat map, with row letters pinned on the left, zoom (Fit, +, -) and pan controls, and a pan bar that screen readers can move.
- Create review: a warning callout with an icon when a format is not listed, jump-back chips to edit each part, and a gently breathing Next button glow.
- Alert details: a Status card for waiting and running alerts, a paused banner, clearer wording for ended alerts, and icons on the buttons; every picked seat is listed.
- Home: seat marks are compact pills with a seat icon and a "+N" pill after two rows; a long-press menu in a glass card with icons that opens below your finger; the header says how many alerts are watching, paused and ended; a location pin on the city button.
- Match: buttons with icons.
- My Alerts: a first-run welcome with posters.
- Settings: list icons, city landmark glyphs, a Setup dialog with numbered steps, Appearance with a live preview and captions, an ntfy explainer with a test notification, and About links and header. The Samsung "never sleeping apps" tip now opens Device Care's Battery page.
- An opening animation.
- The alarm screen follows your theme: the palette's aurora behind it, and pulse rings around the ring while motion is on.

### Changed

- Tickets everywhere share one shape: the left stub is exactly 30 % of the ticket, with the time and date sized to fit, a shallow notch and a round-dot perforation.
- Motion is on app-wide.
- Frost's glass cards are darker and have the same edge on all four sides; every text style has a 1.3 x line height, and pills, chips and buttons have equal visible space above and below their text.
- True black starts on, and turns on when you choose Dark, or System while your phone is in dark mode.
- The Borealis theme is removed; Frost is now the default theme, with its first palette. Anyone who had Borealis selected opens as Frost, and every other setting is kept.
- Movie lists are cached per city and served at once (refreshed in the background), and poster images are cached, so launches and the Create flow open faster.
- Clickable text and rows are at least 48 dp tall.

### Fixed

- Home showed a random subset of the alerts' posters: lookups running at the same time overwrote each other.
- The alarm screen listed at most six seats; it now lists them all.
- A gap between the Match ticket and its "re-checked" card, a "shows" word left alone on a Review row, and an alert-menu flip point that was too early.
- The landing page's alarm phone kept pulsing under reduced motion.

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

[Unreleased]: https://github.com/kibyte-crew/seatcue/compare/v0.3.0...HEAD
[0.3.0]: https://github.com/kibyte-crew/seatcue/releases/tag/v0.3.0
[0.2.0]: https://github.com/kibyte-crew/seatcue/releases/tag/v0.2.0
[0.1.0]: https://github.com/kibyte-crew/seatcue/releases/tag/v0.1.0

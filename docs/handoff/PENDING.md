# Pending work, with what is already known

Order the owner agreed: **bug 14, then the four features** (activity log, record failures quietly, alarm sound picker, edit an alert). Do not start any of these without the owner's go. Each item says what is decided and what is still open. `docs/SPEC.md` section 9 has the short list; this file has the findings behind it.

CHANGELOG `[Unreleased]` is empty. Add entries as work lands. Next release would be 0.4.0 (or 0.3.1 for the bug fix alone).

---

## 1. Bug 14: Rows slider at repeated-letter halls

**Symptom.** In Create step 4 the Rows slider only offers rows whose letter is unique in the hall. Halls that restart row letters per class (about 9 of 45 theatres probed: BRKH, MAHM, GOKU, CPHY, SRCA, SRCM, SMMR, SSRM, CVMU) show fewer stops than the hall has rows.

**Root cause.** Ruling R30 (seat-id fix, commit `d892ad6`): a row whose letter repeats is renamed `"<Area> · <letter>"` in the parser so seat ids stay unique (marking A1 used to mark two seats); the label keeps the plain letter for drawing. The slider is built from rows whose label equals their name, so renamed rows are skipped. A mixed-category row inside one row (CPHY) gets the same treatment.

**What still works** at those halls: a letter range such as "C-E" matches rows C-E of every class (by label), and marking seats, row-letter taps, Centre and Category all work. Marked-seat ids at unique-letter halls are unchanged, so existing alerts keep matching.

**Fix direction (SPEC 9).** A slider by row position that shows the class name (for example "Gold · C"), producing a preset keyed by position or area plus label rather than by letter alone. Code: `ui/create/SeatSelection.kt` (`presetRows` at line 53, and the preset that is read back from the marked set at line 83) and `core/match/SeatMatcher.kt` (`allowedRows`, line 180: letter ranges fall back to the label). Keep the stored `SeatPreference` JSON decodable (new fields need defaults).

**Acceptance.** At a repeated-letter hall the slider reaches every row; picking a range marks exactly those seats; an alert saved before the fix still matches. Add a layout fixture from one of the halls above to the unit tests. Verify on a phone at two repeated-letter halls and one unique-letter hall.

---

## 2. Activity and issues log (feature, layout LOCKED)

Mock: [`mocks/activity-log-combined.html`](mocks/activity-log-combined.html) (PNG beside it). It is the only mock kept. Option "1, Inbox + status line", chosen by the owner on 2026-12-18.

**Settings > Activity & issues opens the problem inbox.**
- One row per problem (same code + alert + part), not per event. Each row: severity-tinted category icon, plain title ("Couldn't reach BookMyShow"), the alert or "Phone", a 14-day sparkline (one bar per day), "last HH:mm" or day, and a large count with its window ("x32 . 14 days").
- Sections: **Needs you** (things SeatCue will not fix itself, such as Stopped; carries an action like "Open alert") and **Fixed itself** (recovered problems, newest first). Quiet state: "Nothing needs you".
- **Status line on top**: whether SeatCue itself ran all day ("34 min not watched overnight" in amber, or "Every alert watched, no gaps" in green), a 24-hour mini strip, "Last 24 h . N checks", and "Hour by hour".
- **Hour by hour** is a nested screen: a 24 h | 14 days switch; one strip per alert plus "SeatCue on this phone" (fine / retried / stopped / not running / not set up); tap an hour to see what happened; below it the full event list, newest first.
- Share (plain text) and Clear all sit in the top-right icons (share, overflow).

**Calls Claude made in the mock that the owner did not object to** (confirm when building): no category or per-alert filter chips; the Settings badge counts only "Needs you" items; "recovered" is labelled "Fixed itself".

**Data needed.**
- A Room table for events. Coalescing on write: same code + alert + part within 10 minutes becomes one record with a count and first/last time. Keep 14 days, at most 5,000 records.
- A small extra store: checks per alert per hour (ok / failed) plus SeatCue's own running coverage, kept 14 days, so gaps where Android stopped SeatCue can be shown.
- This is the **first Room migration (v1 to v2)**. Turn on `exportSchema`, write the migration and a migration test. Existing alerts must survive an update.

**Still open (ask the owner):** whether network errors are recorded once per phone (no alert attached); the info versus warning split; motion on this screen (motion is now on app-wide, so probably the normal screen slide only).

Category list from the original design: Network, BookMyShow, Delivery, Lookups, Watching stopped, Setup, Alarm, System. Detail view per record: what failed, the error text, what the app did.

---

## 3. Record failures quietly (feature, depends on item 2)

Policy decided by the owner:
- Network and BookMyShow errors, delivery problems, lookup failures, setup changes, alarm fallbacks and system events are written to the log silently. No sound, no pop-up.
- Only **"watching stopped"** (a fatal data-format error) is both logged and notified, and forwarded to ntfy.
- **Remove the "checks failing" notification** that fires after 5 consecutive failures (still posted in 0.3.0). A Failing alert shows only quietly: status FAILING on the Home card ("last good check 32m ago"), on the details screen, and in the ongoing notification ("Watching 3 alerts . 1 failing"). Nothing is forwarded to ntfy for it.
- A failing, stopped or unreachable state must stay visible. Silently missing an alert is the app's worst failure (SPEC 1.3).

---

## 4. Alarm sound picker (feature, designed, no mock)

Settings > Alarm sound.
- Choices: "Default alarm"; any system alarm, ringtone or notification sound (`RingtoneManager.ACTION_RINGTONE_PICKER` with alarm + ringtone + notification types, show default, pass the existing URI); or an audio file (`ACTION_OPEN_DOCUMENT` with `audio/*` plus `takePersistableUriPermission(READ)`).
- Preview for about 5 seconds on the alarm audio stream (`USAGE_ALARM`), stopped when the user leaves the screen.
- Stored in DataStore as a sealed type: Default, System(uri, title), File(uri, name). Default is Default.
- **Fallback, never silent:** if the chosen sound cannot be played (file deleted, permission revoked), the alarm plays the default alarm sound and records an event "sound fallback" in the log (so item 2 helps here).
- Touch points: `data/Prefs.kt`, `alert/AlarmPlayer.kt`, a new settings screen under `ui/settings`, settings navigation.
- Tests to write: default sound by default; custom sound played; unplayable sound falls back and logs; persistable permission taken.
- Needs a small mock before building (house rule: mock first). Match the other Settings sub-screens (glass cards, icons on rows).

---

## 5. Edit an alert (feature, owner request G4, not designed)

Alert details has no Edit today. Open questions for the owner before any mock:
- Which fields are editable (seats and time windows only, or also theatres, dates, format)?
- Changing the movie or city probably means "create a new alert" (the spec's city, region and event code are stored per alert).
- What happens to watch state when the spec changes (seat history and dedupe memory are keyed to the old spec)? The safe default is to reset the watch state, which re-baselines seats, so say so in the UI.
- Entry points: Alert details toolbar and the long-press menu on Home.
A reasonable build reuses the Create steps pre-filled, ending at Review, saving over the existing alert id.

---

## 6. Smaller or parked items

- **Seat-drag smoothness** while painting a block across the map (not yet as smooth as the rest).
- **Keyboard-open hitch**: about 5 janky frames when the keyboard opens on Create step 1 (the IME animation is exempt from the 5 % bar, SeatCue's own relayout is the suspect).
- **Baseline profile**: regenerate Haze and Home/details entries after the UI changes, then re-bench.
- **Checks not yet done on a phone:** Watching and Failing states of Alert details (Waiting, Paused, Ended were checked); large-font, light-mode and Frost on Create/Home/Alarm review; a TalkBack pass (needs owner consent on their phone).
- **9 sp tile badge legibility**: ask the owner if it is acceptable.
- **Unused `PosterTile` / `TitleCard`**: owner decides whether to delete.
- **Tech debt (old bug 15):** duplicate per-show seat history in the watch-state JSON; stale `presetRows` KDoc; the Node `bms.js --seats` note about letters (it matches every class when row letters repeat; documented in `docs/cli.md`).
- **Known minor:** `TicketRow` is not right-to-left mirrored.
- **Match screen "Book" button** was never seen live on a device because it needs a real alarm ring; verify when a safe moment arises (debug build only, stop the ring at once).
- **Housekeeping on the old machine's clone:** old branches `seatcue-android`, `backup/pre-filter-seatcue-android`, `backup/pre-msgfix-seatcue-android`, `seatcue-t15` can go if they still exist anywhere; they are not on GitHub.
- **Maybe later:** a fresh landing alarm screenshot with a current demo date.

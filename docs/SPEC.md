# SeatCue for Android: product and technical spec (v0.2.0)

This document describes the app as built at v0.2.0. It is the single design reference for contributors: what the app does, how each screen behaves, how watching and ringing work, and the rules that are easy to get wrong. Where this document and the code disagree, the code wins and this document has a bug. Section 9 lists what is planned but not built.

Contents

1. Overview
2. Architecture
3. BookMyShow integration
4. Watch engine
5. Screens
6. Visual system
7. Format and theatre display rules
8. Testing and verification
9. Planned, not in v0.1

---

## 1. Overview

SeatCue is an Android companion to BookMyShow for one use: it waits for a movie to be listed in a screen format at chosen theatres, then watches the seats of those shows and rings an alarm when seats you want open up. BookMyShow holds seats as "booked" during payment and releases them at unpredictable times, so the useful event is a seat *becoming* free, not a seat being free.

It is a personal-use app, sideloaded as an APK, for the author and a few friends. Each phone is independent.

### 1.1 Goals

- Do on the phone, in the background, all the time, what the repo's Node scripts do from a server: find movies, theatres and shows; wait for a movie to appear in a screen format; watch seats of a show.
- Chain the two watches in one alert: wait for shows, then watch their seats.
- Reliable background running on Android 11+ phones, surviving screen-off, Doze, process kills, reboots and app updates.
- A seat match rings like an alarm, over the lock screen and through silent mode and Do Not Disturb, until dismissed.
- A polished, themeable UI.

### 1.2 Non-goals

- No accounts, backend, cloud, sync between phones or sharing of alerts. Optional ntfy forwarding is the only outbound channel (section 4.10).
- No booking or payment in the app. It opens BookMyShow's seat page instead.
- No iOS, no Play Store, no in-app auto-update, English only.
- No cinema chains as a concept in matching (theatres only; chains appear only as logos, section 7.4).
- No free-text seat requests ("2 centre seats" typed as a sentence).
- BookMyShow's APIs are unofficial and undocumented, behind Cloudflare, and may change or block the app at any time. The app is not affiliated with BookMyShow. Logos shown for screen formats are trademarks of their owners and are shown only to identify formats.

### 1.3 Anti-goals (a failure even if it technically works)

- Silently missing an alert. A watcher that has failed or stopped must be visible on Home and in the ongoing notification.
- Looking like default Material.
- Unreadable colour combinations from custom colours.
- Draining the battery with nothing to watch: no service runs when no alert is active.
- A screen that works but looks unlike the design; text clipped by a shape; two-line chips of uneven height; any button on top of a poster's title or artwork.

### 1.4 Platform constraints that shape the design

- `minSdk` 30 (Android 11), `targetSdk`/`compileSdk` 37.
- Android 12+: a foreground service cannot be started from the background. It is started while the app is visible, from boot, or from an exact alarm.
- Android 13+: `POST_NOTIFICATIONS` is a runtime permission.
- Android 14+: a foreground-service type is required. The watcher and the alarm use `specialUse`. `dataSync` is avoided (Android 15 caps it).
- Android 14+: full-screen intents may be off for sideloaded apps. The setup checklist sends the user to the setting.
- OEM battery managers (Samsung, OnePlus, Xiaomi, Vivo, Oppo) need "Unrestricted" battery and brand-specific steps (section 5.10).
- Frost's blur needs Android 12+ (`RenderEffect`). On Android 11 its cards are translucent without blur.

---

## 2. Architecture

Kotlin, Jetpack Compose, Material 3 on top of an app-specific token theme (`SeatCueTokens`), Room, DataStore, OkHttp, kotlinx.serialization, Coil (images), Haze (blur) and MaterialKolor (palette maths). Package `app.seatcue`.

### 2.1 Packages

| Package | Responsibility |
|---|---|
| `core/model` | Pure data: `AlertSpec`, `SeatPreference`, `Show`, `SeatLayout`, `AlertStatus`, the exception types |
| `core/bms` | BookMyShow access: HTTP and headers (`BmsHttp`), request queue and back-off (`RequestQueue`), seat-layout request and codec (`SeatLayoutApi`), per-theatre show listing (`VenueShowsApi`), lookups for UI (`LookupApi`: cities, theatres, movies, editions, posters, logos, formats) |
| `core/match` | Matching with no Android dependency: `ShowMatcher`, `SeatMatcher`, `SeatDedupe`, `FormatChips`, zones |
| `core/watch` | `WatchEngine` (one alert, one tick), `AlertWatchState` (everything a tick needs, persisted), `WatchEvent` |
| `data` | Room database (alerts, watch state), DataStore preferences, appearance model, repository |
| `service` | Foreground watch service, the loop that drives all alerts, wake and alarm strategy, boot and update receivers, the ongoing notification |
| `alert` | Seat alarm (activity, player, service), notification channels and texts, ntfy forwarder |
| `ui/*` | Compose screens: `home`, `create`, `match`, `alert` (details), `setup`, `settings`, `city`, plus `components`, `kit` (screen chrome), `theme`, `motion`, `nav` |

`core/` and `alert/` text builders are plain Kotlin and are unit-tested on the JVM. `AppGraph` is the hand-wired dependency container (no DI framework).

### 2.2 Data

- **Alerts** live in Room (`seatcue.db`): an `alerts` row holds the alert's `AlertSpec` as JSON plus `paused`, `createdAt`, `endedAt`. A `watch_state` row holds the whole `AlertWatchState` as one JSON column, deleted with its alert.
- **Persisted JSON classes** (`AlertSpec`, `SeatPreference`, `Show`, `AlertWatchState`) must give every new field a default, so older rows still decode. Existing alerts must keep working across app updates.
- **Preferences** (DataStore): appearance (all choices, section 6), check intervals, ntfy config, default city.
- **Caches** (app cache directory, not user data): movie page details (poster, banner, release date) 24 h per movie; per-theatre format lists 24 h; venue and chain logo URLs (kept until replaced).
- **Alert spec** holds: city slug and region code, movie title and query, event code, format (raw BookMyShow text or null), languages, theatre codes, dates (`YYYYMMDD`), time windows, an optional fixed show, and the seat preference (count 1-6, together, rows range, centre, category, marked seat ids, watch seats on/off, include wheelchair seats).
- **Watch state** holds per sub-watch bookkeeping, known and watched shows, the seat-history and dedupe memory that implements ring-only-on-newly-opened (section 4.5), and the next due time.
- The city is stored per alert, because venue codes, region and the booking URL depend on it. The default city only seeds new alerts.

### 2.3 Foreground watch service

- `WatchService` is a foreground service of type `specialUse`. One `WatchDriver` loop runs on the app scope: do a pass over all active alerts, report, wait until the next due time or until poked (new alert, alarm), repeat. The wait is clamped to 1 s .. 10 min so the database is re-read now and then.
- An alert is active unless it is paused or ended. When no alert is active the pass stops the service and everything it holds (notification, wake lock, alarms). Resuming or creating an alert starts it again.
- **Staying awake.** While any alert is seat-watching, one partial wake lock (`SeatCue:watch`, timed and renewed every pass) is held, because Doze would stretch a 60 s timer to many minutes. A watchdog exact alarm is armed one minute after the planned next wake and re-armed by every pass, so it fires only if the loop or process died, and then restarts the service. While only Stage 1 runs, the lock is released between passes and an exact `RTC_WAKEUP` alarm brings the service back (cheaper on battery). In Doze such alarms are rate-limited by Android (about one per 9 minutes), so a 5-minute Stage 1 poll can be late there. Without exact-alarm permission (Android 12/12L only; permanent on 13+ via `USE_EXACT_ALARM`) the alarm is inexact.
- **Restarts.** The service is sticky. `BOOT_COMPLETED` and `MY_PACKAGE_REPLACED` restart it. After a reboot the watch resumes only after the first unlock, because the database lives in credential-encrypted storage. If Android refuses a background start (`ForegroundServiceStartNotAllowedException`) the service stops cleanly and the next foreground visit, boot or alarm starts it again. Force-stopping the app stops watching until it is opened (Android's rule).
- **Ongoing notification** (channel `watching`, low importance, silent, ongoing; on Android 14+ the user can swipe it away and the next pass posts it again): title "Watching 3 alerts", with " · 1 failing" and " · 1 stopped" appended when needed; text "Last check HH:mm" (or "Starting…"). Tapping opens the app.
- A failure of the pass itself (for example the database) is logged and retried in 60 s; it is never read as "no alerts".

### 2.4 Request queue and back-off

All BookMyShow requests go through one `RequestQueue`:

- At least 1 s between request starts, across every alert.
- Four request families: seat layout, byvenue showtimes, lookups, pages. A run of HTTP 403s in a family backs that family off: 30 s, doubling per consecutive 403, up to 15 min. A 2xx resets it. A family in back-off only delays its own callers; others keep flowing.
- The watch loop never sleeps behind a backed-off endpoint (it fails that poll at once as transient); UI lookups wait.
- A 403 or a challenge page where JSON was expected is retried once immediately with the fuller browser-like header set (the retry skips the back-off wait but keeps the 1 s spacing). Only the final outcome feeds the back-off.
- Per-request timeout 15 s. HTTP status other than 200, network errors and non-JSON bodies are transient failures.
- **Seat interval stretch.** If more than 10 shows are seat-watched across all alerts, the seat interval becomes `watchedShows x 6 s`, keeping the total at about 10 seat requests per minute.

### 2.5 Builds and application ids

| Build | Application id | Notes |
|---|---|---|
| release | `app.seatcue` | R8 and resource shrinking, signed with the release key from a git-ignored `keystore.properties`. Version 0.2.0 (code 2). No debug code. |
| debug | `app.seatcue.debug` ("SeatCue dev") | Installs beside release. Has `DebugReceiver` (seed an alert, ring a debug alarm, clear alerts, switch appearance) and Compose test tags exposed as resource ids for the e2e flows. |
| bench | `app.seatcue.bench` | Release-like (R8, not debuggable), signed with the debug key. For smoothness measurement (section 6.6). |
| baseline | `app.seatcue.baseline` | Used only by the `:baselineprofile` module to generate the baseline profile shipped in release and bench. A `.baseline` suffix is forced on every profile variant, and the build fails otherwise, so profile runs can never touch the real app. |

Different application ids and signing keys must never be mixed: a signature mismatch would force an uninstall and lose the user's alerts. Updates install over the old app and keep alerts and settings only if signed with the same key. Release signing material is git-ignored and must be backed up by the maintainer.

---

## 3. BookMyShow integration

All endpoints are unofficial. Browser-like headers are sent (the app, page and seat-layout header sets are ports of the Node scripts').

### 3.1 Endpoints

| Purpose | Request |
|---|---|
| Cities | `GET /api/explore/v1/discover/regions` (top cities in BookMyShow's order, then others by name) |
| Theatres of a city | `GET /<city>/cinemas` (page; venue list parsed from embedded JSON). If unreadable, venue cards from search that are located in the city. |
| Search (movies, theatres) | `GET /api/v1/search/dynamic?q=...` |
| Now showing / coming soon | `GET /explore/movies-<city>` and `/explore/upcoming-movies-<city>` (JSON-LD item lists, in page order) |
| Movie page (poster, banner, release date, planned formats) | `GET /movies/<city>/x/<ETcode>` |
| Editions (languages, formats) and venue/chain logos | `GET /api/movies-data/v5/showtimes-by-event/primary-dynamic?etCodes=...&dateCode=...&regionCode=...` (reused for a short while so editions and logos cost one request) |
| Shows of a theatre on a date (Stage 1, format lists) | `GET /api/v3/mobile/showtimes/byvenue?dateCode=YYYYMMDD&venueCode=...` |
| Seat layout (Stage 2) | `POST https://services-in.bookmyshow.com/doTrans.aspx`, form body `strCommand=GETSEATLAYOUT` with `strVenueCode` and `strParam1` = session id |
| Booking link (opened, not fetched) | `https://in.bookmyshow.com/movies/<city>/seat-layout/<eventCode>/<venueCode>/<sessionId>/<YYYYMMDD>` |

`byvenue` returns the nearest open date when the requested date is not open, so a response whose date differs from the requested one means "no shows". Its `ShowDatesArray` lists the dates open for booking. Malformed show entries are skipped and counted, not fatal.

### 3.2 Failure classification

- **Transient** (retry later): network errors, HTTP errors, non-JSON, missing keys, `blnSuccess: false` (for example "high demand").
- **Fatal** (retrying will not help, the data format changed): decryption failure, an unexpected layout structure, a malformed seat token, `byvenue` without the expected `ShowDetails` structure.
- **Sold out** (a transient subtype): `blnSuccess: false` with `intExceptionEx` 159 or an exception text containing "sold out". See 3.4.

### 3.3 Seat-layout decryption and the three token formats

The seat layout arrives as a base64 string (`strData`), encrypted with AES-CBC (PKCS5 padding, fixed key and zero IV, constants in `SeatLayoutCodec`). The plaintext is `legend||rows`:

- **Legend**: `|`-separated `Name:Letter` entries mapping a category letter to its display name ("PLATINUM:A").
- **Rows**: `|`-separated `code:name:seat:seat:...`. Each row has a name (its letter), a category taken from its first seat, and seats.
- **Seat token** = category letter + status digit + one of three tails:

| Format | Example | Meaning | Gap |
|---|---|---|---|
| Classic (`+`) | `A201+22` | slot digits, then `+`, then seat number | `A000+00` (number 0) |
| PVR / INOX | `B101` | seat number only | `B000` / `B00` (number 0) |
| Zone | `A1013+1`, `A10110+7` | 2-digit zone and area-local column, `+`, seat number | `A0+0` |

- **Drawn column** is always the token's position in the row plus one. The slot digits inside tokens are ignored, because halls encode them inconsistently (some count gap tokens, some do not, and zone columns restart per area). Drag-selection and adjacency use position, never the token's slot.
- **Status digit**: `1`, `4`, `7`, `8` are available; `7` and `8` are wheelchair-accessible (BookMyShow draws a wheelchair icon); anything else is booked. A seat with number 0 is a gap or aisle, never a seat.
- **Spacer rows** (empty row name, only gaps; PVR/INOX) are dropped and mark a section break (`spacerBefore`) on the map. They are not real rows: they count for no row range, centre or front/middle/back zone and draw no label.
- **Repeated row letters.** Some single-screen halls restart row letters per class (many rows named "A"). A row whose letter repeats is renamed `<Area> · <letter>` (then ` 2`, ` 3` for a repeat inside one area), where Area is the category's display name in title case. The row keeps its letter as its drawn label. Halls with unique letters are untouched, so seat ids of existing alerts stay valid. A single physical row that mixes two classes with overlapping seat numbers gives the later class's seats a qualified row (`<Area> · <letter>`). A seat's id is `<row name><seat number>`, so ids are unique per layout (for example "G10", "Gold · A3").
- Rows are drawn in data order with the screen beyond the last row.

### 3.4 Sold-out shows (#159)

A fully sold-out show answers the seat-layout request with `blnSuccess: false`, "seats are sold out" and error 159, and no layout. This is deterministic, not an outage, and seats of a sold-out show can reopen later (payment holds time out), so the show is **kept watched**:

- The answer is a **successful check at which every seat is booked**. It is never a failure: it does not count toward Failing and shows no "Can't reach BookMyShow" text.
- The first sold-out answer for a show arms it: the first real layout that comes back afterwards treats every free qualifying seat as newly opened, so it rings. Seats released while a show was sold out are exactly the event the app exists to catch.
- On Create step 4 the show has no layout to draw. The notice reads exactly: "BookMyShow marked this show as sold out, so the seat layout is unavailable right now." The controls below it still work (as for "Any matching show").

### 3.5 Throttling and etiquette

The 1 s spacing, the family back-off, the stretch of the seat interval, the minimum intervals (seat 30 s, Stage 1 5 min, because BookMyShow caches showtimes for 5 minutes) and the cap of 5 watched shows per alert exist to keep traffic low. Probing for development must stop on the first HTTP 429.

---

## 4. Watch engine

### 4.1 One alert, two stages

An alert is movie + format + languages + theatres + dates (+ time windows) + seat preference, or a movie at one fixed, already-listed show.

- **Stage 1, waiting for shows.** Each theatre x date (a "sub-watch" `S1:<venue>:<date>`) is polled with `byvenue`, **every 5 minutes** by default. Shows are matched by `ShowMatcher` (4.2). Stage 1 keeps running until all dates have passed, so earlier shows listed later replace later ones.
- **Stage 2, watching seats.** The watched set is the **earliest 5** (`MAX_WATCHED = 5`) matching shows that have not started, ordered by start time then venue then session. Each watched show (`S2:<venue>:<session>`) has its seat layout polled **every 60 seconds** by default. Extra shows beyond 5 are ignored silently. A show that starts, disappears, or is pushed out of the earliest 5 stops being watched; a newly listed earlier show takes its place. Sold-out shows stay watched.
- **Fixed show.** Picking an already-listed show on Create step 3 skips Stage 1 and watches that show only.
- **Shows-only alerts.** "Don't watch seats, just tell me when shows are listed" runs Stage 1 only; the alert ends at the first listing.
- **Batching.** When a stage is due, one tick polls every live sub-watch of that stage once, one after another (the queue paces HTTP), and notes when the batch began. Stage 1 is due again one Stage 1 interval after its batch began; Stage 2 one seat interval after its. The sub-watches of a stage therefore come due together and the service wakes once per cycle. A replacement for a show that stops for good is polled in the same tick.
- **Intervals** (Settings): seat check 60 s default, minimum 30 s, up to 5 min; show check 5 min default, minimum 5 min, up to 30 min.

### 4.2 Show matching

A listed show matches the alert when all of these hold:

- **Title**: the show's title, lower-cased with every non-letter, non-digit run collapsed to one space, contains the alert's movie query normalised the same way.
- **Format** (when the alert has one): the format text, case-insensitive with whitespace runs read as one space, is contained in the show's screen `Attributes` **or** its edition (`EventDimension`). Matching always uses the raw BookMyShow text, never the display text. The format is also tried with the show's own screen name removed (see 7.5), so alerts saved before screen names were stripped still match.
- **Language** (when the alert has languages): the show's language equals one of them, ignoring case. No languages = any.
- **Time windows** (when the alert has any): the show's start time falls in at least one. Windows are inclusive of the start and exclusive of the end. Named windows: Morning before 12:00, Afternoon 12:00-16:00, Evening 16:00-20:00, Night from 20:00; Custom is any from/to pair. No windows = any time.

Show times are compared as Asia/Kolkata local times.

### 4.3 Seat matching

`SeatMatcher` defines which seats a preference is about and which group to pick. All constraints that are set must hold (AND).

- **Candidates** are free seats (available, status 1/4/7/8) that satisfy the constraints:
  - **Rows X-Y**: an inclusive range resolved by the two rows' positions in the layout (either order), never by alphabet. A bound that is not a row of this layout allows no rows.
  - **Centre**: the seat lies in the middle half of its row's span, from its first to its last non-gap column (aisles inside the span count; leading and trailing gaps do not). With offset `p` in a span of width `w`, a seat is centre when `w <= 4p + 2 <= 3w`.
  - **Category**: the legend name of the seat's category contains the text, case-insensitive.
  - **Marked seats** (`pickedSeatIds`): when non-empty they replace Rows, Centre and Category; candidates are the free seats among the marked ones, in any row. Empty marked set = "Any seat".
  - **Wheelchair seats** (status 7/8) never count unless "Include wheelchair-accessible seats" is on (default off) **or** the seat was marked by the user. A marked seat always counts however it got marked; the toggle only decides what the area presets (Centre, Rows, Category) mark and whether "Any seat" matches accessible seats. They still draw as free, with the accessibility icon.
- **Match**: at least N candidates (N = "Seats needed", 1-6). With **Together** on, the N seats must be in consecutive columns of one row with no gap, aisle or taken seat between them. Off, any N candidates.
- **Choice** among options is ranked by: closeness of the option's midpoint to the middle of its row's span; closeness of its row to the middle of the allowed rows; earlier row in layout order; lower start column. The result is returned in layout order.
- **Booked seats are eligible**: every real seat can be marked whether it is free or booked. Only gaps and aisles never are. The engine remembers which eligible seats it has seen booked (4.5).
- **Zones** for alarm text: the layout's real rows are split into thirds by position, the screen being beyond the last row. The first third in layout order is **back**, the last third **front**, the rest **middle**. A row not found in the layout counts as middle, so building the text can never block an alarm.

### 4.4 Seat dedupe

`SeatDedupe` remembers, per show, which candidate seats were already reported. A seat is forgotten as soon as it is not free at a successful poll, so it can alert again once it is taken and reopens. Rules:

- Fed with **all qualifying free seats**, not the N seats chosen, so a chosen group that shifts (because another seat was booked) never re-reports seats that stayed free.
- Called on every **successful** poll and only those: a failed fetch must not make it forget everything and re-report on the next good poll.
- The memory is persisted with the watch state, so it survives restarts.

### 4.5 Ring only on newly opened seats

A seat that is already open needs no alarm: you would just book it. The engine therefore rings only when something *opens*.

- **Baseline.** At a show's first seat check, the seats that are free are the baseline and never ring by themselves.
- **Newly opened.** A seat is newly opened when it was seen booked at an earlier check of that show (`everBooked`) and is free now. A match rings only if it contains at least one newly opened seat that the dedupe has not reported yet. A seat that opens, is reported, is taken and opens again rings again.
- **Together with always-free neighbours.** Free seats stay markable. A free G11 next to a held G10 completes a Together pair when G10 is released: the pair rings because G10 is newly opened.
- **Shows known at creation.** A show counts as known at creation if a Stage 1 sub-watch's first successful poll listed it, or it is the fixed show. Each sub-watch takes its own baseline at its first success; if the first pass fails, the next success is the baseline. A show first seen **after** that is the exception: all its free seats count as newly opened at its first check, because that is the moment its seats opened.
- **Review.** Create's Review step reports when marked seats are open right now ("... open right now — book them on BookMyShow") and, for "Any matching show", that seats already open in listed shows will not ring.
- **Upgrade safety.** An alert whose saved state predates this rule treats everything it already knew as baseline at its next check, so an app update never rings for seats that were already open.
- **Absence and history.** A show leaves its sub-watch's known set after it has been missing from 3 successful Stage 1 polls in a row (a flapping listing must not drop a show), or when it starts. A show that leaves the watched set because earlier shows pushed it out keeps its seat history and dedupe until it starts, and takes them back when it returns. A show dropped for absence that has not started also keeps its seat history (`droppedStarts`) until it starts or comes back into the listings, so a seat released while the show was missing from the listings still rings when it reappears.
- **Sold out.** See 3.4: a sold-out answer counts as a check where every seat is booked, so released seats ring.
- **First match per show rings.** Per alert and show, only the **first** newly opened match rings the alarm. Later new matches in the same show post a normal notification (4.8).

### 4.6 Alert statuses

An alert's status is recomputed at the end of every tick:

| Status | Meaning |
|---|---|
| **Match found** | Some watched show currently has newly opened matched seats |
| **Failing** | Some live sub-watch has failed 5 polls in a row (failures are counted per sub-watch). Quiet: the card says it, nothing rings. One health notification is posted when it first happens, until the sub-watch recovers. |
| **Stopped** | Every sub-watch has stopped on a fatal error (data format changed). Posted once as a health notification. A stopped sub-watch is never polled again; if other sub-watches live, the alert shows Failing or Watching and the card says which part is affected. |
| **Watching** | At least one show is being seat-watched |
| **Waiting for shows** | Stage 1 is running, no show matches yet |
| **Paused** | The user paused the alert; it is not checked. |
| **Ended** | All its dates have passed, or the fixed show has started, or a shows-only alert has listed its shows. Terminal, announced once, kept until deleted. |

A failing show keeps its last good check time ("last good check 12m ago"). A Stage 1 sub-watch for a past date is forgotten.

### 4.7 Sub-watch failure handling

- Cancellation is never swallowed. Any exception that is not fatal counts as one transient failure.
- Fatal: that one sub-watch stops, with a `Stopped` event carrying the reason. Stage 2 gives its watched slot to the next show.
- Transient: the failure counter rises; at 5 one `Failing` event is raised (once until a success resets it).
- A transient failure changes nothing the poll would have updated: the dedupe and seat history only move on successful polls.

### 4.8 Notifications and the alarm

Channels (created at app start):

| Channel | Importance | Used for |
|---|---|---|
| `watching` | low, silent | The ongoing foreground notification |
| `seat_alarm` | high, bypasses Do Not Disturb, public on the lock screen, no channel sound or vibration | The seat alarm (sound and vibration come only from the alarm player, so nothing plays twice) |
| `matches` | default | Follow-up seats, newly listed shows |
| `health` | default | Failing and Stopped |

Messages (every one has a **Book** action to the booking URL):

- **Seat alarm** (first match of a show): title "Seats are open", body `2 seats · middle rows · Sat 13 Dec · 7:30 PM · ALLU Cinemas: Kokapet · G10, G11` (seat ids in reading order, numbers ascending within a row).
- **Follow-up** (later matches in the same show): "4 more seats opened · middle rows H, J", body movie, date, time, theatre.
- **Shows listed**: "<movie> is listed", body "N shows · <theatre day time>, ..." (first 5, then ", ...and N more").
- **Failing**: "<movie>: checks failing" with the error. **Stopped**: "<movie>: stopped watching" with the reason.

The alarm:

- A full-screen `AlarmActivity` over the lock screen plus `AlarmService` (its own foreground service, because the watch service stops itself when no alert is active and an alarm can be an alert's last act). It loops the default alarm ringtone on the **alarm stream** with vibration.
- It rings until the user slides to book, taps "See seats first" or "Dismiss", or taps Stop in the notification, or for at most **5 minutes**, after which the notification stays and goes silent.
- A second alarm while one rings updates the text; there is never a double ring.
- After it is dismissed the alert keeps watching.
- The alarm rings on the alarm volume; if that is zero silent mode will not help. Samsung and Android 14+ need "Full screen notifications" allowed, and the `seat_alarm` channel's "Override Do Not Disturb" left on.

### 4.9 Seat marks and "Seats needed"

These Create rules (section 5.4) feed the preference above:

- One model: the **marked set** (no size cap) + **Seats needed** N (1-6, independent of set size) + **Together**. The alert fires when N seats of the marked set are free (adjacent with Together). An empty set means any seat in the layout (subject to the chips).
- N follows the marked count (capped at 6) until the user touches the stepper; after that N stays where they put it. When fewer seats are marked than N, the alert watches for min(N, marked) and the stepper stops at the marked count (otherwise it could never ring); the raw N is kept and returns if more seats are marked. With nothing marked and the stepper untouched, N is 2.

### 4.10 ntfy forwarding

Off by default. Settings holds a server (default `https://ntfy.sh`) and a topic. When on, each message of 4.8 (alarm, follow-up, listed, failing, stopped) is also `POST`ed to `<server>/<topic>` as plain text with `Title` (RFC 2047 encoded when not ASCII), `Priority: urgent` for alarms, `Tags`, and `Click` set to the booking URL. A forward never throws: a failure is only logged. It uses plain OkHttp, not the BookMyShow queue. Anyone who knows the topic can read it, so the topic should be hard to guess. The Review step shows "Also sent to ntfy topic <topic>" when on.

---

## 5. Screens

Screens follow the approved design in dp: the reference phone is 360 dp wide; chips are 39 dp high; the primary pill is 55 dp high. Copy below that is quoted is fixed text.

Navigation: a plain horizontal slide (forward: new screen in from the right; back: reverse) for every screen change, including Create's steps. System back uses the same slide (predictive back is off, so the system does not substitute its own scale and fade; leaving the app is Android's default close). There is no shared-element morph: tapping an alert opens its screen with the same slide. Platform sheets and dropdown motion remain.

### 5.1 Home ("My Alerts")

- **Header**: "My Alerts" (left, wraps at large text), a settings gear and the city chip ("Hyderabad ▾", plain muted text, opens the city picker). Subtitle: "3 alerts · all healthy", or the problems joined by " · " ("1 failing", "1 stopped", "2 issues", the issue part in amber). When every alert is paused or ended: "5 alerts · none watching".
- **Setup risk pill**: when setup items that matter are failing, a black capsule centred under the header with an amber dot, a short reason ("Battery restricted", "Notifications off", or "2 setup issues") and an amber "Fix →". The whole pill opens Setup.
- **Featured alert** (spotlight): a card with the whole portrait poster (2:3) on the left, about a third of the card's width, and details on the right bottom-aligned: status badge, title, a "Sat 13 Dec · 7:30 PM · ALLU Kokapet · Dolby" line (date and time on one line, venue and format on the next; a status detail has no separator and stays one line), then seat crumbs (the seats that opened, else the seats waited for; a marked area is one crumb, "any 2 of 14 marked"; with more than 6 seats, the first 5 and a "+N" crumb). A matched alert's badge reads "MATCH FOUND · 2m ago".
  - Spotlight choice: the newest match; else a failing or stopped alert; else the alert whose next show is soonest; else the newest active alert. Paused and ended alerts are never featured.
  - **Nothing watched**: when alerts exist but all are paused or ended there is no spotlight. A calm card (eye-off icon, "Nothing is being watched", a line saying the alerts have ended or are paused or ended, and its own "+ Create alert" button) takes its place, the bottom "+ Create alert" pill is hidden, and a small label ("Ended" if all ended, else "Your alerts") sits above the grid, which then lists every alert newest first.
- **Other alerts**: a 3-column grid of 2:3 poster tiles (14 dp corners), status badge on the poster's top-left, title below (up to 2 lines), newest first. Nothing sits on a tile's artwork except its badge.
- **Poster fallbacks**: a movie without a portrait uses its banner cropped to 2:3; no art at all uses a generated gradient card (three-stop 165-degree gradients chosen by event code) so tiles never stay blank.
- **Status badges**: WATCHING, WAITING (WAITING FOR SHOWS in the featured card), MATCH FOUND, PAUSED, FAILING, STOPPED, ENDED.
- **"+ Create alert"** is the gradient pill at the bottom centre, not a corner FAB. List content has bottom padding so the last tiles scroll clear.
- **Tap**: an alert with a current match opens Match (5.6); every other alert opens Alert details (5.7). Delete (from details) returns to Home with an "Alert deleted" bar and an Undo action above the Create pill: a card-colour bar (opaque over the background) with a hairline, 24 dp corners, the message in the text colour and an accent "Undo" with an undo icon (48 dp target); the delete becomes final after 5 s unless Undo is tapped.
- **Empty state**: title "Create your first alert", the line "Pick a movie and your seats. We watch BookMyShow and ring when they open.", and the same "+ Create alert" pill. (No illustration yet; see section 9.)

### 5.2 City picker

The city chip (Home header, Create step 1, Setup "Your city", Settings "City") opens a full-height in-window sheet (not a dialog window) listing **all BookMyShow cities** from the regions API, with a search box at the top and the current city ticked. It never navigates to Settings. Failure text: "Couldn't load cities. Check your connection and try again." (with Retry). **Hyderabad is the default** until the user picks another; a fresh install never asks for a city, and Setup counts the city as done.

### 5.3 Create: structure

Five screens, one flow, a close (✕) at the top-left of step 1 and "‹ Back" on later steps. Each of steps 1-4 shows "Step N of 4" as its subtitle and a **4-segment progress bar** (segments filled = step number, each filled segment a gradient). Review has no progress bar and the subtitle "Read it back once".

**Step button.** The step action is a round arrow at the bottom right (56 dp), gradient fill, static glow; the mock's full-width bar was deliberately replaced.
- A ring around it fills with progress: N/4 at step N, full at Review. It animates in step with the slide (instant under Reduced motion).
- Disabled: the button turns dark with no glow, and a small hint pill at the bottom left says what is missing: "Pick a movie", "Pick a theatre and a date", "Pick a theatre" or "Pick a date".
- Accessible names: "Next"; at Review a check icon named "Start watching"; while saving a spinner named "Saving…".
- Step content scrolls clear of the button. Other screens (Setup, Match, Alarm) keep full-width mock buttons.

**Leaving.** ✕ (and "‹ Back" and the system back) on step 1 asks "Discard this alert?" / "Your movie, theatres and dates will be lost." with "Keep editing" and "Discard" (failure colour) when anything has been chosen, including a "Watch again" pre-fill; with nothing chosen it leaves at once. Back between steps never asks.

**Summary crumbs.** A read-only crumb strip shows only choices already made and scrolls horizontally; nothing is cut mid-word. Step 2 shows the movie (+ languages); format, theatres and dates appear from step 3.

**Chips** (all screens): one style, fixed height, one line, ellipsis if needed. Selected = filled accent tint (the primary gradient on dark Borealis) with strong accent text; unselected = hairline outline with muted text. Labels like "Weekend" share a line with the date or are dropped; chips are never two lines.

### 5.4 Create steps

**Step 1: Pick a movie.**
- A search field. Focusing it opens a dropdown of the **top 10 now-showing movies** (page order) with poster thumbnails; typing replaces it with search results (thumbnail + title); "Use '...' as typed" is the last, smaller row. Choosing closes the dropdown and marks the poster tile selected (selected tile: accent ring and glow). There is no "Chosen: X" line. Empty or invalid query: "Type a movie name"; search failure: "Search is unavailable right now".
- Section "NOW SHOWING": a horizontal row of poster tiles (title overlay on a bottom scrim, one line with ellipsis). Section "COMING SOON": a row of shorter tiles.
- Section "LANGUAGE" (where the mock had format chips): "Any" plus the languages BookMyShow lists for the movie's editions in the city; multi-select. A failure shows "Couldn't load languages" with Retry.
- **Format is not chosen here.** A movie's formats are often unlisted until a theatre opens bookings, so formats come from theatres (step 2).

**Step 2: Theatres & dates** (one screen: theatres, format, dates, time window).
- A theatre search field. Focusing it opens a dropdown of **all theatres in the city** (from the cinemas page, falling back to search, filtered as you type); each row is the chain logo (32 dp) + theatre name (one line, ellipsis) + area (one line). Choosing adds a checked row under the field; tapping a row's checkbox removes it. Rows are 66 dp tall with a checkbox, name, and sub-line. If the cinemas page could not be read: "BookMyShow's cinema list couldn't be read, so these come from search. Type a theatre's name to find it."
- **Theatre sub-line.** While the format is Any, the theatre's own formats in display case, " · " separated, on one line. "Looking up formats…" while loading, "Couldn't check formats" (tap to retry) on failure. Once a format is chosen the line becomes "Lists <Format> ✓" (muted) or "Never listed <Format>" (warning colour). The chip set is the union of the ticked theatres' formats, so a chosen format may not be offered by every theatre; the Review step names those theatres.
- **FORMAT** chips: "Any" + the formats of the ticked theatres (what a theatre offers is defined in 7.3). Each chip is the format's logo plus its text (7.1, 7.2), single choice. No per-chip counts. Chips recompute when the theatre selection changes; a chosen format no longer offered falls back to Any.
- **DATES**: one-line chips of equal height ("Thu 17", "Sat 19 · Weekend", "Fri 18 · Opening day", "Thu 17 · Premiere"), multi-select. The label comes from the movie's release date: before it "Premiere", on it "Opening day", any other Saturday or Sunday "Weekend"; no label if the release date is unknown. The first **7** dates show, then a "More dates" chip reveals the rest in place, with no animation; it reads "More dates · Premiere" or "More dates · Opening day" when a hidden date has that label. The list opens already expanded if a selected date is beyond the first 7.
- **TIME WINDOW**: multi-select chips Morning, Afternoon, Evening, Night, Custom (a from/to pair). None selected = any time.

**Step 3: Which show?**
- A radio group across cards. "Any matching show" (selected by default) with the help line "Wait for shows, then watch seats in the earliest 5. Works even before booking opens." Then the section "OR A SHOW ALREADY LISTED", whose cards show the time prominently on one line ("Sat 13 · 7:30 PM") and "Theatre · Screen · Format" below; one radio indicator per card. Choosing one makes a fixed-show alert and skips Stage 1.
- Messages: "No matching shows are listed yet. \"Any matching show\" will catch them when they appear.", "Couldn't check listed shows", "Some theatres couldn't be checked".

**Step 4: Seats** (subtitle "Step 4 of 4 · tap seats or drag a block").
- **The map**, drawn as designed: a screen arc and "SCREEN" label at the top, rows nearest the screen first, the row's own letter on **both** sides (never a number), square-ish seats (rounded top corners). States: free (outline), booked (dimmed with a horizontal bar, so the cue is not colour-only), wanted (accent tint and outline), and matched (filled with glow, on Match). Spacer rows draw as a gap and never produce a label or chip. A legend row sits under the map. The map pinch-zooms and pans when the layout is wider than the screen.
- **Marking.** Every real seat, free or booked, can be marked; a marked booked seat shows the booked bar *plus* the wanted tint and outline, so the user can see it is watched. Only gaps and aisles are not markable.
  - **Tap** a seat to toggle it.
  - **Drag** to paint a rectangular block: starting on an unmarked seat marks the block; starting on a marked seat unmarks it (erase). The rectangle is selected by drawn column and row position.
  - **Tap a row letter** to mark the whole row (or unmark it if the whole row is already marked).
  - **Clear**: while anything is marked the legend row ends with "<N> marked · Clear" (accent text button, 48 dp touch target). Clear empties the set (as "Any seat" does) and returns Seats needed to its default unless the user changed it. After Clear, the same place in the legend row shows "Undo · cleared <N>" (undo icon, accent text, 48 dp touch target) for 5 s, or the longer time the accessibility settings ask for; Undo restores the marks, the lit preset and Seats needed exactly. TalkBack names: "Clear <N> marked seats", "Undo clearing <N> seats".
- **Controls** under the map: "Seats needed" with a round − and + stepper (1-6); a "Together" switch (one TalkBack control; the row carries the click); "Include wheelchair-accessible seats" switch (default off); and the preset chips.
- **Presets** are a segmented "Area | Rows | Category" switch over one panel. Area: Centre, Any seat. Rows: an inline two-handle row-range picker (A to Z letters of the layout's real rows) with the suggested middle rows. Category: the hall's categories in hall order, each with its seat count, in display case (7.5). The switch opens on the group of the currently lit preset, or Area. Without a seat layout, Category is hidden. With a map, a preset **replaces** the marked set (Centre = the layout's centre block, Rows = those rows, Category = that category's seats, Any seat = clear), and a chip shows lit while the marked set equals its area.
- **Without a map** (no known show, "Any matching show", or no layout): the same controls without the map; the preset chips set the preference flags (Centre, Rows, Category text, Any seat) instead of marking seats.
- "Don't watch seats, just tell me when shows are listed" is a switch that makes the alert Stage 1 only.
- **Layout states**: sold out (3.4 text), "Couldn't load the seat map. The controls below still work."
- Marking explained: seats are marked on the map; the chips are shortcuts that set the marked area. Wanted seats that cannot sit together with Together on make Review warn (below).

**Step 5: Review.**
- A sentence card with the picked words highlighted in the accent colour (same weight, not italic), for example: "Alert me when **2 seats together** in the **centre** open for **Monsoon Static** in **Dolby Cinema** at **ALLU Kokapet** or **PVR Nexus**, **Sat 13-Sun 14 Dec in the evening**." Shows-only alerts read "Tell me when <movie> is listed ...". Exact marked seats read "seats G10, G11"; a marked area reads "any 2 of 14 marked seats, together". A fixed show reads "<date> at <time>".
- Key/value rows with values end-aligned, even when wrapped: "Right now" (the Stage 1 "already open" check run at Review, for example "3 shows live right now" or "No shows yet, we'll keep checking", or "Couldn't check, we'll keep trying"; it also says which marked seats are open now, which will not ring), "Waiting for shows | every 5 min", "Then watching seats | every 60 s · up to 5 shows", "Seat alert | Alarm, rings until dismissed", "Format alert | Notification", "Also sent to | ntfy topic ...". Format-fit warnings name each ticked theatre that has not listed the chosen format: "<Theatre> hasn't listed 4DX, so it rings there only if 4DX shows appear." A marked set that cannot sit together warns "These marked seats can't sit together — pick seats in one row or turn off Together".
- A footer line: "If BookMyShow is down, the alert is saved and keeps checking". Saving never depends on the network; on a local failure "Couldn't save the alert. Try again."
- Saving shows a short light sweep, then Home; the service's first tick starts immediately.

**Watch again.** An Ended alert's details offers "Watch again", which opens Create pre-filled with the same movie, theatres, format, languages, time windows and seat choices, and dates cleared (they have passed).

### 5.5 Seat map component (shared)

Used by Create step 4 (interactive), Match (read-only, matched seats glowing) and the alarm's offline preview. Row labels on both sides; seat numbers on seats are the real layout numbers (they skip aisles), not grid positions. Seat colours Theme or High contrast, and an optional colour-blind safe mode that adds shapes and patterns to every state (Appearance, 6.4). Zoom and pan keep touch targets usable on a phone.

### 5.6 Match

Reached from Home (a matched alert), the alarm's "See seats first", and a notification. Back link "‹ My Alerts".

- **Hero**: the movie's banner cropped to the hero, with the title bottom-left over a scrim. With no banner (old re-releases): the portrait fitted whole and centred over a darkened, blurred copy of itself (blur on Android 12+, darkened only on Android 11). No art: the gradient.
- **Show ticket** (accent-tint card, hairline border), in place of a grey details line:
  - Left stub: the show time large (Manrope extra bold, accent, never wraps); the date below ("Sat 13 Dec"); an amber tag "in 45 min" (under 1 h), "in 2 h" (under 24 h, whole hours rounded down), hidden at 24 h or more and after the show started. The tag updates at minute boundaries.
  - A dashed perforated divider with a semicircle notch at top and bottom.
  - Right: a location pin + the short venue label ("ALLU Kokapet" from "ALLU Cinemas: Kokapet"), the screen ("Screen 1"), and the format as a badge (logo + format name, or a text badge).
  - TalkBack reads it as one description ("7:30 PM, Saturday 13 December, in 2 hours, ALLU Kokapet, Screen 1, Dolby Cinema"). At large text the right side wraps; the time does not.
- **Freshness banner** (amber card): re-checks the show on open: "Re-checked just now: G10, G11 still free · H12 was taken 30s ago". Failure: "Couldn't re-check just now. Last seen free: ...". While checking: "Re-checking…".
- **Seat map**, read-only, matched seats glowing, no legend.
- **Actions** (pinned below content): primary "Book on BookMyShow" (opens the show's seat-layout URL in the BookMyShow app if installed, else the browser) and secondary outline "Keep watching other shows".

### 5.7 Alert details

Every alert without a current match opens here: Watching, Waiting for shows, Failing, Stopped, Paused, Ended. Back link "‹ My Alerts"; the same hero as Match; a status pill: "WATCHING · N SHOWS" (accent), "WAITING FOR SHOWS" (lilac), "FAILING" (coral), "STOPPED", "PAUSED" (muted), "ENDED · ALL DATES PASSED" (muted).

**Summary ticket** (same style as the show ticket; replaces the Review sentence):
- Stub: the dates (contiguous dates as a range "Sat 19-Sun 20", a single date "Sat 19", more than 2 non-contiguous dates "3 dates"); below, the month(s) in date order joined with an en dash ("Dec", "Dec-Jan"), plus the last date's year when it is not the current year ("Dec 2027", "Dec-Jan 2027"); below that, the time window (Any time, Morning, Afternoon, Evening, Night, or "6-9 PM" for Custom).
- Right: a pin + the first theatre's short label then "+ <next>" or "+N more"; then two labelled lines, a muted "Format" label with the format badge (the line is omitted for Any), and a muted "Seats" label with a seat icon and the seats text ("2 together", "any 2 of 14 marked", "G10, G11", "Any seat", or "Shows only"). A value that does not fit beside its label drops under it at its full width; at large font sizes the stub is held to half the ticket's width so the right side keeps its room, and the date line shrinks from 22 sp to 15 sp to stay on one line (only below 15 sp may a range break, right after the en dash). The lines wrap rather than clip.
- A fixed-show alert uses that show's own ticket instead.

**Per state:**
- **Watching**: "WATCHING SEATS IN", then one compact ticket per watched show: time and date in the stub; venue and "Screen 1 · checked 40 s ago" on the right.
- **Waiting for shows**: rows "Checking" ("ALLU Kokapet · 2 dates"), "Every" ("5 min · next in 3 min"), "Last check" ("2 min ago · no shows yet").
- **Failing**: an amber card with the reason and the last good check ("Can't reach BookMyShow. Last good check 12 min ago. SeatCue keeps retrying."), a Fix button that opens Setup when the cause is a phone setting, and a row "Retrying | every 5 min".
- **Stopped**: "BookMyShow refused the request, so SeatCue stopped checking. ... Delete this alert and make a new one."
- **Paused**: "Paused · not checking".
- **Ended**: a muted ticket and "Watched 6 shows · no seats opened" (or "seats opened").

**Actions** (bottom): Pause or Resume, and Delete (returns to Home and uses Home's undo). Ended alerts get **Watch again** instead of Pause. The status pill and each ticket read as single TalkBack descriptions.

### 5.8 Alarm

A full-screen activity over the lock screen on a darker background (`#050807`) with two static radial glows. The content block is centred in the space above the slider (it scrolls when text is large); no fixed top or bottom gaps. Top to bottom:
- A 120 dp ring around the seat count, large number in the accent colour. Its static glow reaches at most 20 dp past the ring, and the title starts at least 28 dp below the ring.
- "Seats are open" (title).
- The movie line (movie only; the ticket carries the format).
- The show ticket (5.6) under it.
- Seat badges, one per seat id ("G10", "G11"), accent fill, rounded top corners.
- A full-pill slide track at the bottom (64 dp high, "Slide to book" followed by three faint chevrons). The 56 dp knob has an equal 4 dp inset on every side, the primary gradient and a right-arrow icon. Sliding stops the ring and opens the show's booking URL the same way Match's "Book on BookMyShow" does (BookMyShow app if installed, else the browser). On a locked phone the ring stops at once, the system asks to unlock, and the booking page opens only after the unlock; if the unlock is cancelled the alarm screen stays with its links. If no app can open the URL, Match opens instead. TalkBack: the knob exposes a "Book on BookMyShow" action.
- Under the track two text links, each at least 48 dp tall: "See seats first" (stops the ring and opens Match) and "Dismiss" (stops the ring and closes).
- Alarm style (Appearance): Theme or High contrast ("hardest to miss").

### 5.9 Setup checklist (first run, and from Settings or the Home pill)

Title "Keep watching\nin the background"; subtitle "Once per phone. Skipping any of these can miss an alert." Compact rows, label left and value right: "Notifications | On ✓", "Alarm over lock screen | On ✓", "Battery: Unrestricted | Fix ›", "<Brand>: never sleeping apps | Show me ›", "Your city | Hyderabad" (plus "Exact alarms" on Android 12/12L when off). OK values are accent; "Fix ›" and "Show me ›" are amber. A full-width "Done" button.
- Tapping the value launches the fix in one tap (the relevant system settings page; if none exists, a toast "Open Settings > Apps > SeatCue"). Tapping the row body opens a short explanation dialog, so the card itself stays compact. The city row opens the city sheet.
- Explanations: battery "Lets SeatCue restart within seconds if the phone kills it, and keep checking through deep sleep. Without it alerts can be missed."; notifications "Seat and show updates arrive as notifications."; lock screen "So the alarm can take over the screen when seats open."; exact alarms "Wakes the watcher on time while the phone is idle."
- **Brand tips** (matched on the phone's manufacturer): Samsung "Settings > Battery > Background usage limits > Never sleeping apps > add SeatCue"; OnePlus "Battery optimisation > SeatCue > Don't optimise, and allow Auto-launch"; Xiaomi/Redmi/Poco "Battery saver > No restrictions, and turn on Autostart"; Vivo/iQOO "Background power consumption > SeatCue > Allow, and allow Autostart"; Oppo/Realme "SeatCue > Allow background activity, and allow Auto-launch".
- The Home pill and subtitle summarise failing critical items (battery, notifications, lock screen); the list is re-read when the app is resumed.

### 5.10 Settings

Settings uses the checklist's visual language: label left, value or chevron right, hairline cards. "‹ My Alerts" is the back link. Order:

1. **City**: current city (opens the city picker).
2. **Appearance** (6.4): "Theme, colours, app icon".
3. **Check intervals**: "Seat check" ("How often a show's seats are checked once it is open. Min 30 s") and "Show check" ("How often we look for new shows while waiting for them to open. Min 5 min"), each a − / + stepper (seat 30 s steps to 5 min; show check 1 min steps, 5-30 min). Note: "Shorter intervals notice a seat sooner, but use more battery and risk BookMyShow slowing the app down."
4. **ntfy forwarding** (4.10): a switch "Forward alerts to ntfy" with the sub-line "Alerts are also posted to an ntfy topic, so a friend can get them", server and topic fields (hint "Anyone who knows the topic name can read it: pick something hard to guess"), and a "Send test" button ("Sent. Check your ntfy app." or "Failed. <reason>").
5. **Setup checklist** (5.9).
6. **About & licences**: version; "Watches BookMyShow for seats that open up and rings an alarm. Not affiliated with BookMyShow."; open-source libraries and their licences; the full icon-set licence text (ISC with the Feather MIT section); and **format logo credits** with source, licence and any modification (logos distributed under CC BY-SA are credited here), ending with "All logos are trademarks of their respective owners, shown only to identify screen formats, and removed on request."

### 5.11 Copy that is fixed text

These strings are part of the product and are asserted by tests; change them deliberately.

| Where | Text |
|---|---|
| Seat alarm title | Seats are open |
| Alarm dismiss link | Dismiss |
| Alarm see-seats link | See seats first |
| Alarm slide track | Slide to book |
| Alarm slide TalkBack action | Book on BookMyShow |
| Sold-out notice | BookMyShow marked this show as sold out, so the seat layout is unavailable right now. |
| Step 3 default card | Any matching show |
| Step 3 section | OR A SHOW ALREADY LISTED |
| Review footer | If BookMyShow is down, the alert is saved and keeps checking |
| Review seat alert | Alarm, rings until dismissed |
| Review format alert | Notification |
| Match actions | Book on BookMyShow / Keep watching other shows |
| Home empty title | Create your first alert |
| Home nothing watched | Nothing is being watched; All your alerts have ended. Watch one again or create a new alert. / Your alerts are paused or have ended. Resume one or create a new alert.; subtitle "5 alerts · none watching" |
| Home delete | Alert deleted (Undo) |
| Ongoing notification | Watching 3 alerts · 1 failing · 1 stopped |
| Follow-up | 4 more seats opened · middle rows H, J |
| Setup title / subtitle | Keep watching in the background / Once per phone. Skipping any of these can miss an alert. |
| Clear | <N> marked · Clear; Undo · cleared <N> |
| Leaving Create | Discard this alert? / Your movie, theatres and dates will be lost. / Keep editing / Discard |
| Step 4 subtitle | Step 4 of 4 · tap seats or drag a block |
| Appearance glass helper | How frosted the cards look |

---

## 6. Visual system

### 6.1 Themes

Three themes, each with a dark and a light variant:

- **Borealis**: pine-black / pale-mint paper, a faint seafoam-to-lilac "northern lights" glow, gradient used only on the primary action and selected chips, Manrope titles. This is the reference theme: layouts and measurements are defined against Borealis dark.
- **Frost**: iOS-style frosted glass over a muted dusty-blue / sand / slate backdrop, monochrome controls, hairline edges. Emphasis is solid ink in both modes (the same rule as Material You over a grey wallpaper): the selected fill is the text colour with the page colour on it, and selected chips also carry a check tick. Glass intensity is adjustable.
- **Material You**: colours from the wallpaper (or the custom colour).

Mode: System (default, follows the phone), Dark, Light.

### 6.2 Tokens

Each theme defines the same token set: background, text, muted text, accent, accent 2 (the primary gradient's second stop), on-accent text, card surface, hairline, secondary pill colours, background glow, warning, failure and the seat-state colours. Defaults:

| Token | Borealis dark | Borealis light | Frost dark | Frost light |
|---|---|---|---|---|
| Background | `#0A0F0E` | `#F2F5F3` | `#0E1013` | `#EDEFF2` |
| Text | `#E6EEEB` | `#0F1F1A` | `#F2F4F7` | `#0F1115` |
| Muted text | `#8FA39D` | `#5E716B` | `#9AA1AC` | `#6B717B` |
| Accent | `#9FE3CF` | `#2F7D6B` | `#F2F4F7` (the text colour) | `#0F1115` |
| Primary action | gradient `#9FE3CF` to `#B9A8F5`, text `#08120F` | gradient `#2F7D6B` to `#6B5BA8`, text white | solid `#F2F4F7` ink, text `#0E1013` (selected chips, filled buttons, finished progress, the chosen segment, a switch on; chips also get a tick) | solid `#0F1115` ink, text white (same rule) |
| Card surface | white 3.5% | white 70% | glass: white 4-16% + blur up to 28 dp (token `#1E2026` 42% stays for contrast maths) | glass: white 30-65% + blur up to 28 dp (token white 48%) |
| Hairline | accent 14% | accent 16% | white 14% (dividers); glass card edge white 10-20% | white 80% (dividers); glass card edge white 55-85% |
| Corner radius (Round) | 22 dp cards | 22 dp | 26 dp | 26 dp |

**Frost glass.** Every card in Frost (grouped rows, check and radio rows, Home's spotlight and "nothing is being watched" cards) is one shared surface that follows Appearance > Glass intensity (0-100 %, default 60 %): a backdrop blur of 28 dp x intensity, a white tint (dark 4 -> 16 %, light 30 -> 65 %), a white 1 dp edge (dark 10 -> 20 %, light 55 -> 85 %) and, above 50 %, a faint highlight along the top edge (up to 10 %). The blur needs Android 12 (API 31); on Android 11 only the tint and edge change. One blur backdrop is provided above every screen and each screen's background marks itself as its source. Borealis and Material You cards stay flat and ignore the slider; tickets keep their own tinted gradient. Frost's backdrop is a soft aurora mesh: four wide colour fields (ellipses roughly 80-100 % of the screen wide and 60-70 % as tall, at the top right, left, bottom right and bottom left) that fade smoothly from their centre colour to clear and melt into each other, with no edges and no visible shapes, plus fine film grain (dark: overlay at 10 %, light: soft light at 16 %; follows Appearance > Film grain) painted into the backdrop itself, so glass blurs it away and shows as a smoother, softer patch. Colours are rich mid-tones at 55 % alpha in dark mode (palette 1: `#4179C8`, `#6B51B8`, `#4EA9BC`, `#546CB6`) and pastels at 80 % in light (`#9ABFF4`, `#B4A1EC`, `#A0E1EE`, `#A2B5EB`); palettes 2-5 keep their own hues, and a custom seed gives primary, tertiary, secondary, primary re-toned to HCT tone 50 (dark) or 80 (light). Glass intensity deepens the tint over the mesh, so the slider stays visible. A glass card can sit on any part of it, so Frost's contrast has two tiers. Text and actions (text, accent) are never below 4.5:1 on any surface the glass can show: the lightest and the heaviest tint, over the bare page and over the brightest and the darkest colour the overlapping fields make anywhere text can sit (the screen less a 6 % margin). Captions and status lines (muted, warning, failure, pill text), which always carry a label or an icon too, are held at 4.5:1 on the page and on glass over the plain page, and may drop to 3:1 on glass over the fields at heavy frost. Each is moved only as far from its table value as that needs (Frost dark: muted about `#B6BCC3`, failure about `#FFA2A2`, warning unchanged; Frost light: muted about `#686D77`).

Status colours: warning `#F5C38B` (dark), failure `#FF9A9A`. Borealis dark's working values (from which dp sizes derive): hairlines at 10-14% accent, unselected chip border at 20%, checkbox border at 40%; the glow is two layered radials (seafoam top-left, lilac top-right) over the background; the alarm screen uses darker `#050807`.

Custom colours: the user picks **one** colour and the app derives the whole palette and enforces readable text contrast (`Contrast.ensure`). Every foreground/background pair from custom or themed colours is passed through the contrast guard.

Typography: titles Manrope (700-800, slight negative letter spacing) in Borealis, a system sans in Frost, body Inter; the Serif title option uses Instrument Serif. Section labels are uppercase 12-13 sp with letter spacing.

### 6.3 Layout rules

- Design width 360 dp; side padding 21 dp; cards 21 dp radius; hairlines 1 dp.
- **No button may sit on top of a movie tile's title or artwork** (anywhere, including the Appearance preview). Actions go in their own row below the tile.
- Poster art: whole portraits on Home (2:3); banner (2:1) cropped on Match and Alert details hero; Create's movie grid keeps portrait tiles.
- Large text and font scale must not clip: wrap titles, ellipsize chips, let the ticket's right side wrap.
- **Scrolling content fades, it is never hard-cut or covered**: a scroll area under a pinned header fades out over its top 16 dp once scrolled (`topFadeEdge`), and where a floating control (Create's hint and Next, Home's Create pill) or pinned buttons sit over a scroll area, the area's bottom edge fades out the same way (`bottomFadeEdge`, an alpha mask, so what is behind shows through: the theme's background, Frost's mesh; nothing is painted over it; the fade takes no touches), with enough end padding that the last item scrolls clear. The fade is as tall as the control area: Create, the measured dock plus 24 dp; Home, the pill area; Match, Alert details and Setup, 24 dp above the pinned buttons.

### 6.4 Appearance settings

A live preview card at the top (the mock's size, not full-screen; its "Watching" chip and "Create alert" button sit in their own row below the poster) and the controls:

| Group | Control |
|---|---|
| Look | Mode (System / Dark / Light); True black (dark only, "Pure black in dark mode, saves OLED battery"); Theme tiles; Palette (5 curated palettes per theme + custom colour) |
| Atmosphere | Poster ambience (Off / Subtle / Vivid, "Background glow from the spotlight poster"); Film grain; Glass intensity (Frost only; "How frosted the cards look", see 6.2) |
| Motion | Animations (System / Full / Reduced); Moving background. **Hidden while signature motion is parked** (6.5); stored values are kept and ignored |
| Shape and type | Titles (Sans / Serif); Corners (Round / Soft / Square) |
| Seat map | Seat colours (Theme / High contrast); Colour-blind safe ("Adds shapes and patterns to every seat state"), with a preview of free, booked, wanted, match |
| Seat alarm screen | Style (Theme / High contrast) |
| App icon | Icon variants (match theme, Borealis, Frost, Material You, mono) and "Match theme automatically" (off by default: a fresh install keeps the Borealis icon; installs that saved it on keep it) |

Controls that do not apply are greyed with the reason in place of the helper text ("Frost theme only", "Dark mode only").

### 6.5 Motion

- **Signature motion is parked.** One build-time switch (`MOTION_PARKED`) turns off the AGSL aurora, parallax, rolling counters, breathing and shimmer pills, seat ripples, the alarm's pulsing rings and particles, the light sweep trail and the shared-element transition. The code stays for later. The background is the static Borealis glow; the alarm's rings are drawn static.
- **What still moves**: the plain horizontal slide between screens and Create steps (no crossfade double exposure), the step button's ring, and platform sheet and dropdown motion.
- **Reduced motion**: when Animations = Reduced, or System with the system animation scale at 0, every animation shows its static end state (no infinite transitions, no shader time).
- Motion runs only while the UI is visible; it never affects the background watcher.
- Predictive back is off (see the navigation note at the top of section 5). Leaving the app uses Android's default close.

### 6.6 Smoothness bar

All motion must be smooth, measured on the phone: **janky frames at most 5 %** on the bench build for every transition SeatCue owns (screen slides, Create step slides, sheets, dropdowns). Debug builds overstate jank because Compose is unoptimised; measure `app.seatcue.bench`:

```
adb shell dumpsys gfxinfo app.seatcue.bench reset
adb shell input tap <x> <y>      # trigger the transition
adb shell dumpsys gfxinfo app.seatcue.bench   # janky %, 90th/99th percentile
```

Use direct `adb shell input tap`, three or more runs, and report the 90th and 99th percentile. A baseline profile (`:baselineprofile`) ships with release and bench. The system keyboard's own show animation is exempt from the bar (opening the movie search field on step 1 shows about 5 janky frames while the IME animates, 8-11 %); SeatCue's own transitions are not.

### 6.7 Accessibility rules

- Every interactive element has a role and a meaningful name: step button names (5.3), "Settings", "Fix setup issue", "Clear <N> marked seats", "Decrease/Increase <interval>".
- State must reach the accessibility node: switches read as one control ("Together, Off, switch"), selected chips expose selected state.
- Colour is never the only cue: booked seats carry a bar, high-contrast and colour-blind-safe modes add shapes, status pills carry text.
- Touch targets at least 48 dp (the Clear action, steppers, chips' row hit areas).
- Tickets, status pills and the alert tile each read as a single description.
- Large text: titles wrap, chips ellipsize, tickets wrap on the right side.
- A TalkBack pass on a device is planned (section 9).

---

## 7. Format and theatre display rules

Display text is derived from BookMyShow's raw strings for readability. **Matching, saving and the spec always keep the raw string.**

### 7.1 Format logos

A format chip, ticket badge or sub-line shows a logo when the raw format contains a known brand keyword (matched as a whole word or phrase, case-insensitive, whitespace normalised). Logos ship as vector drawables (DTS:X as PNG), tinted to the text colour when single-colour.

| Keywords (first row that matches wins) | Logo |
|---|---|
| `DOLBY CINEMA` | Dolby Cinema (the mark is padded so it is not congested) |
| `DOLBY VISION` | Dolby Vision |
| `ATMOS` | Dolby Atmos |
| `IMAX` | IMAX |
| `4DX` | 4DX |
| `SCREENX`, `SCREEN X` | ScreenX |
| `DTS:X`, `DTS-X`, `DTSX`, `DTS X` | DTS:X |
| `BARCO` | Barco (full colour, not tinted) |

A format with several brands ("LASER 4K ATMOS") shows the first known brand by this priority. Unknown formats show one standard theatre icon. The same keyword list guards screen-name stripping (7.5); a test keeps both equal.

### 7.2 Chip and badge text

- **Logo plus text.** The text is the display name without the logo brand's own words and their plurals, and without connectors dangling at either end: "HDR BY BARCO" with the Barco logo reads "HDR"; "DOLBY CINEMAS" with the Dolby Cinema logo leaves nothing and is logo-only (the full name is in the accessible description). An unknown format keeps its full text. The ticket badge shows the logo and the format name.
- **Logo sizing.** In a chip or badge with text, the logo's letters are as tall as the text's capitals and sit on the text's baseline (it follows the user's font scale); the Dolby marks are two-line, so their top line ("Dolby") sits on the baseline and the caption hangs below, and a mark that would hang more than 14 dp under the baseline (large text) is centred instead. Logo-only chips keep today's size (16 dp, the Dolby Cinema and Dolby Vision marks 23 dp); a logo-only badge is 13 dp, the stacked Dolby marks 18 dp. The Barco logo is a 16 dp tile (13 dp in a badge), centred on the text's capitals. A stacked Dolby mark in a badge with text is never smaller than 18 dp; in a chip no mark is taller than the chip's inside (36 dp), so nothing is clipped at large text. The unknown-format icon is 1.15 x the capitals' height.
- **Badge wrapping.** On the alert-details ticket the badge is a small flow: the logo, then the words, which drop under the logo (up to two lines) when the line is too narrow, so the words are never squeezed to nothing.
- **Casing.** Display names are title case: all-caps words of 3+ letters become title case ("AIR COOLED" to "Air Cooled"); connectors stay lower case ("by", "with", "and"); digits, symbols and mixed case stay as sent. A keep-caps list stays in capitals: `IMAX`, `4DX`, `RGB`, `LED`, `HDR`, `PCX`, `PXL`, `ICE`, `QSC`, `VIP`, `VVIP`, `DTS`, `XE`, `EPIQ`, `BIGPIX`, `MX4D`. Special forms: "Dolby", "Cinema", "Atmos", "Vision", "Laser", "ScreenX", "Barco".
- **SCREEN X.** The two-word "SCREEN X" (as INOX sends it) is one format and displays as "ScreenX" with the ScreenX logo.
- **Sub-lines** keep full names (no logo-word trimming), de-duplicated by normalised text so "HDR By Barco" and "HDR BY Barco" appear once.
- Category names on the Category preset use the same idea: capitals become title case, format acronyms keep their form, two-letter codes and VIP stay.

### 7.3 What a theatre offers

A theatre's formats are the union of:
- its **screen formats**: the distinct show `Attributes` (for example `DOLBY CINEMA`, `LASER 4K ATMOS`) across its open dates, for any movie, from `byvenue` (open dates from `ShowDatesArray`; at most 10 requests per theatre; cached 24 h);
- its **edition formats**: the cinemas page's per-venue `availableEventFormats` (for example `DOLBY CINEMA 2D|MS INFVSN 3D|2D`), with a trailing " 2D"/" 3D" removed and bare 2D/3D dropped.

Theatres found only through the search fallback use screen formats only. Format chips are "Any" + the union over ticked theatres, de-duplicated by normalised text; when one chip's text contains another's, the shorter is kept.

### 7.4 Theatre logos (by chain) and monograms

- **Venue logo**: from `showtimes-by-event` (each venue card's header image `.../cinema-icon/<chain>.png`, keyed by venue code), cached by venue code.
- **Chain logo**: every response also teaches the chain. The chain is the part of the venue name before the first ":", trimmed, case-insensitive ("PVR: Nexus Mall" gives "pvr"; "AMB Cinemas: Gachibowli" gives "amb cinemas"); a name without ":" is used whole, so independent single screens ("Sri ...", "Sai ...") never share a logo. Learned chains are kept on disk, so any theatre of a known chain shows its logo even if it is not showing the chosen movie.
- **Seed table** for first use: names beginning with pvr, inox, cinepolis, asian, amb, prasads, miraj, movietime, aparna, connplex, cineverse, art cinev1, gpr, jp, movie max, mahalaxmi, roongta resolve to their `cinema-icon` file by prefix.
- **Preference order**: the venue's own logo, then the chain's, then a monogram. BookMyShow's `default.png` is never shown.
- **Monogram**: a 32 dp rounded tile in the accent tint holding the first two letters of the chain word in accent text ("AL" for ALLU, "AA" for AAA), legible in Borealis and Frost.
- Logos show at 32 dp, rounded, in the dropdown and in ticked rows.

### 7.5 Names

- **Short venue label**: the part before ":" without the generic words, then the first word after it ("ALLU Cinemas: Kokapet" to "ALLU Kokapet"); used in tickets, Home lines and crumbs.
- **Screen display**: no leading "<digits>:", all-caps words in title case, acronyms (IMAX, 4DX) as they are ("3:CHANDRAKALA" to "Chandrakala").
- **Screen-name strip.** Some theatres put the screen's own name in BookMyShow's format field (screen "3:CHANDRAKALA" sends "CHANDRAKALA AIR COOLED"; "1:LAXMIKALA" sends "LAXMIKALA DOLBY ATMOS BARCO LASER"). When a show's format starts with its screen's name (the part after "<digits>:"), that name is removed as whole words, case-insensitively, and the rest is kept ("Air Cooled", even though it is a comfort label). A name that is itself a format keyword ("2:IMAX" with "IMAX 2D") is never stripped. Nothing else is filtered, because new formats keep appearing. Format lists cached before this rule are ignored.
- **Rows named per area** (3.3) display with their letter on the map and their qualified name in text ("Gold · A").

---

## 8. Testing and verification

### 8.1 Unit tests

Over a thousand JVM tests (JUnit, with Robolectric and the Compose test rule for UI), run with `cd android && ./gradlew testDebugUnitTest`. They cover:
- decryption and parsing against captured real responses as fixtures (all three token formats, spacer rows, repeated row letters, mixed-class rows, sold-out answers, malformed input);
- show and seat matching (centre rounding, row ranges, Together, accessibility, category), dedupe, and the engine: state-in/state-out ticks with a fake clock, baselines, newly-opened rules, dropped-show history, first-seen shows, sold-out, upgrade from old state, failing and stopping, batching;
- the request queue (spacing, back-off) and the loop, wake strategy and service plumbing;
- message texts, ticket logic, and the screens (Compose tests assert copy, one-line chips, ellipsis, accessibility names, and the absence of a button over artwork).

A test is written first for every bug (red, then green). Parsing fixtures use real captured responses; a probe over dozens of theatres across chains and cities has to parse with zero failures after any parser change.

### 8.2 On-device e2e harness

`android/e2e` drives the **debug** build on a phone over Wi-Fi adb with Maestro flows, saving one screenshot per step and pairing each with its design mock side by side for review. Flows cover: create an alert through Review without saving (city, movie, theatres, formats, dates, show, seats, review), the city picker from every entry point, movie and theatre dropdowns, Settings, Appearance, Setup, back navigation, and Alarm and Match through the debug broadcasts. Rules:
- Flows stop at Review and never tap "Start watching" (it would save an alert and could ring a real alarm).
- The harness refuses to drive the real release app unless explicitly overridden; the alarm flow only runs on a debug build.
- Debug broadcasts: `DEBUG_SEED` (an alert from a JSON spec), `DEBUG_ALARM` (rings through the real alarm path for a paused debug alert), `DEBUG_CLEAR`, `DEBUG_APPEARANCE` (theme and mode, with restore).
- Release builds have no debug receiver and no test tags; the release is checked by hand (8.4). `grep -c DebugReceiver` on the merged release manifest must print 0.

### 8.3 Background verification (once per release, on a phone)

Needs notifications allowed, battery Unrestricted, and one alert active for the whole session (a fixed show later today for seat watching; a dates-only alert for Stage 1). Check, with `adb logcat -s SeatCue` open:

| Check | Expect |
|---|---|
| Ongoing notification | "Watching 1 alert", "Last check HH:mm" moves on every poll |
| Stage 1, screen off, 30 min | polls about every 5 min; an `RTC_WAKEUP` alarm is set; no wake lock held between passes |
| Seat watching, screen off, 30 min | polls about every 60 s; `SeatCue:watch` lock held |
| Doze (forced, unplugged) 20 min | cadence continues (Stage 1 may be late by up to about 10 min); nothing missed after Doze |
| Reboot | after the first unlock, within about a minute, the notification is back without opening the app |
| App update (`install -r`) | service back after the install |
| Process killed | restarts by itself (sticky restart, or the watchdog within about 2 min while seat watching) |
| Force-stop | watching stays stopped until the app is opened (Android's rule) |
| No active alerts | notification, service, wake lock and alarms all gone |
| Failing label | airplane mode about 10 min: "1 failing" after 5 failed polls, recovers with the network |
| Alarm: locked, silent, DND | screen wakes, rings, vibrates; slide books on BookMyShow; See seats first opens Match; auto-stops at 5 min; Dismiss and Stop work; a second alarm gives one ring |
| OEM battery killers | repeat the screen-off checks overnight with the phone's strictest battery manager and note what each brand needs |

Record phone model, Android version and date next to results.

### 8.4 Bench measurements and release hand-check

- Smoothness (6.6) on the bench build for: Home to Settings and back, city sheet open and back, Create step slides, dropdown scroll, Back with the theatre dropdown open. Each must stay at or under 5 % janky.
- Release: `./gradlew :app:testDebugUnitTest :app:lintRelease :app:assembleRelease` (0 lint errors), install the signed release over the previous one (data kept), and walk Home, Settings, Appearance and Create steps 1-2 by hand without saving. Confirm the Home banner, empty state and Settings render in the release build.
- Never save an alert that could ring on a real phone without warning its owner first.

---

## 9. Planned, not in v0.1

None of these exist in the app yet; do not document or depend on them as behaviour.

- **Alarm sound picker.** Settings > Alarm sound: "Default alarm", any system alarm, ringtone or notification sound, or an audio file the user picks (persistable read permission kept), with a short preview on the alarm stream. If the chosen sound cannot be played later (file deleted, permission revoked) the alarm falls back to the default alarm sound, never silent, and records an event.
- **Activity and issues log** in Settings: a day-grouped timeline of failures and notable events (category icon, plain title such as "Couldn't reach BookMyShow", the alert it belongs to, relative time). Repeats coalesced when written (same code, alert and part within 10 minutes become one record with a count and first/last time), expandable. Filters: Network, BookMyShow, Delivery, Lookups, Watching stopped, Setup, Alarm, System; per-alert filter; detail view (what failed, the error text, what the app did). Kept 14 days (at most 5,000 records), Clear all, Share as plain text, and a badge for new issues.
- **Record failures silently policy.** Network and BookMyShow errors, delivery problems, lookups, setup changes, alarm fallbacks and system events are recorded quietly to that log; only "watching stopped" (a fatal data-format error) is both logged and notified (and forwarded to ntfy). It also **removes the 5-failures "checks failing" notification** that v0.1 still posts: Failing would then be shown only quietly on the Home card, in the details screen and in the ongoing notification, with no sound, pop-up or ntfy.
- **Icons** for the city picker (a landmark grid for top cities plus a plain list) and for Settings and its nested screens.
- **Empty-state illustration** on My Alerts that nudges Create, and **polished empty, error, not-found and nothing-configured states** everywhere (today they are plain text lines).
- **App-opening animation** (splash).
- **Seat-drag smoothness**: painting a block across the map is not yet as smooth as the rest.
- **Keyboard-open hitch**: about five janky frames when the keyboard opens on Create step 1 (the inset-driven relayout is the suspect).
- **Rows slider for repeated-letter halls**: halls that restart row letters per class (3.3) show slider stops only for rows whose letter is unique in the hall. A letter range such as "C–E" still matches rows C–E of every class (by row label), and marking seats, row-letter taps, Centre and Category work; a slider by row position with the class name is planned.
- **TalkBack pass on a real device** across all screens.
- Signature motion (6.5), once it can meet the smoothness bar, and the original design's richer motion list (shared-element transitions, parallax, ripples, rolling counters).
- Fixing the Node script's seat-layout parser for the zone token format (the Node `bms.js --seats` supports the classic and PVR/INOX formats only).

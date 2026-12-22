# SeatCue design: current state and decisions (v0.3.0)

`docs/SPEC.md` says how the app behaves. This file records the design intent and the owner decisions behind the current look, including what was tried and dropped, so nobody redoes it. Where this file and the code disagree, the code wins.

## Look

- **One theme family: Frost** (default, palette 1) plus **Material You**. Borealis was removed after 0.2.0; a saved Borealis choice loads as Frost. Both have dark and light modes.
- **Frost**: aurora mesh backdrop (four feathered colour fields plus film grain), frosted-glass cards (Haze blur, one shared `cardSurface`, follows Glass intensity, default 60 %), hairline edges, **white-ink emphasis** (selected chips and primary buttons are solid text-colour fills; this is intended, not a bug; chips also carry a tick). Dark glass tints with `#181B22`, not white. The blur needs Android 12+.
- **True black** is on by default and switches on automatically when the user picks Dark, or System while the phone is dark. It is never switched off automatically.
- **Motion is on app-wide** by owner decision (`MOTION_PARKED = false`): aurora, parallax, rolling counters, breathing glow, pulse rings, shared-element transitions. Reduced motion shows static end states. Smoothness bar: janky frames at most 5 % on the bench build (last measured: idle 0 %, Settings 4.1 % which is the tightest, Create 0.7 %).
- **Opening animation** (item 29, option B): the icon blooms into the aurora mesh. Bloom 250 ms, hold 450 ms, dissolve 250 ms (`ui/motion/Opening.kt`). Instant with Reduce motion. After touching `MainActivity` or the splash theme, always cold-start on a phone: Robolectric missed a recycled-bitmap crash here once.

## Components the owner fixed

- **Tickets** (`AlertTicket`, `ShowTicket`, `TicketFrame`): stub is **30 %** of the width everywhere (Home list, details, Create step 3); 7 dp notches with a 3.5 dp fillet; round-dot perforation inset so the first and last dots stay inside the card. Do not restyle borders, tint or layout when a mock redraws them.
- **Seat pills** on Home tickets: 24 dp, armchair icon (the owner tried other icons and asked for the armchair back), two rows at most, then "+N". The Alert details screen lists every seat.
- **Long-press alert menu**: a glass popup placed right under the touch point, flips above when there is no room. `AlertMenuPosition` reserves no bottom inset because the popup window already excludes system bars (measured, not guessed).
- **City chip** on Home: glass pill, solid 22 sp filled pin, chevron, width cap 164 dp. The pin must be visibly larger than the city text, but "not too big".
- **Format badge**: optical gaps between logo and text, not box gaps. Theme tile names and format badges use `OpticalText` helpers. All text styles have `LINE_HEIGHT = 1.3.em`.
- **Alarm screen**: Frost aurora backdrop and ring tint from the palette glow, pulse rings (30 fps quantised, static aurora), 1.2x ticket, seat chips shown in full (no 6-chip cap). Slide-to-book clears keep-screen-on.
- **Setup**: the brand tip's "Open battery settings" opens the maker's own battery page (Samsung: Device Care > Battery), falling back to the app's ignore-battery-optimisation list, then app details, then a toast.
- **Floating controls never hard-cut content**: scroll areas fade at edges (`topFadeEdge`, `bottomFadeEdge`). No button sits on a poster title or artwork.
- **Posters**: Coil with a custom OkHttp client; per-city listings cache (fresh under 15 min, stale-while-revalidate to 6 h, fall back up to 7 days). BookMyShow requests stay serialised at least 1 s apart in `RequestQueue`. Never weaken that.

## Decisions on the polish round (items 16-29), all built in 0.3.0

Create step 1 selected card and monogram tiles; step 3 listed shows as mini tickets with "Any matching show" first; step 4 "Don't watch seats" as its own card above a full-width seat map; Review warning callout and jump-back chips; Alert details Ended / Waiting / Paused states; Match with an outlined "Keep watching other shows" and a larger ink "Book on BookMyShow" (the screen arc stays a dome, never inverted); Setup dialog; Appearance; ntfy explainer; About links; Settings icons; city picker with line landmark glyphs (Hyderabad Charminar, Mumbai Gateway of India, Delhi India Gate, Bengaluru Vidhana Soudha, Chennai Central, Kolkata Howrah Bridge, Pune Shaniwar Wada, Kochi lighthouse; pin fallback); My Alerts empty state with fanned posters and a 3-step strip; error and not-found family; breathing glow on Next only while enabled.

## Standing rules for any UI work

1. Mock first, owner approves, then build. Judge screens on completeness, alignment and polish, not on parity with an older mock.
2. Build only what a mock proposes. Mocks often redraw existing elements wrongly (ticket borders, the Match arc, data and copy). Unchanged elements stay as the app draws them today.
3. Decent vertical gaps between cards and sections. Nothing touches an edge.
4. Check every changed screen on a real phone beside the previous screenshot before saying done. Tests alone do not count.
5. Touch targets at least 48 dp. Colour is never the only cue.

## Deliberately left as is

- `docs/assets/og.jpg` (the share image) is the site's own hero art. The owner chose to keep it.
- The landing page uses hand-built HTML and CSS phone replicas (`docs/assets/css/screens.css`), except chapter 6, which shows a real alarm screenshot (`docs/assets/alarm.jpg`; its demo date is in the past, cosmetic).
- Appearance preview's "Create alert" button has no action.
- Real-app themes: a saved Borealis theme converts to Frost on first launch of 0.3.0.

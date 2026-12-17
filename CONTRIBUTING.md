# Contributing to SeatCue

Thanks for helping. SeatCue is a small project made by volunteers, so clear, focused contributions are the
easiest to review. By taking part you agree to follow the [code of conduct](CODE_OF_CONDUCT.md).

## Before you start

- **Bugs and ideas:** search the [issues](https://github.com/kibyte-crew/seatcue/issues) first, then open one
  using the forms. For anything bigger than a small fix, open an issue to talk it through before writing
  code, so nobody's time is wasted.
- **Security problems:** do not open a public issue. Follow [SECURITY.md](SECURITY.md).
- **Good first issues:** look for the [`good first issue`](https://github.com/kibyte-crew/seatcue/labels/good%20first%20issue)
  label.
- **Keep it private:** don't put real personal data, booking IDs or tokens in issues, pull requests or test
  fixtures. Use made-up values.

## The two parts

| Part | Where | What it is |
|---|---|---|
| Android app | `android/` | The app: Jetpack Compose UI, watch engine, BookMyShow client, alarm and notifications, Room storage |
| Node CLI | repo root (`*.js`) | The command-line watchers: `lookup.js`, `bms.js`, `formats.js`. See [docs/cli.md](docs/cli.md) |

The website in `docs/` is published with GitHub Pages and has its own checks in `tools/landing/`.

## Set up

You need JDK 17 and the Android SDK for the app, and Node 18 or newer for the CLI and the site checks.

```sh
git clone https://github.com/kibyte-crew/seatcue.git
cd seatcue/android
./gradlew :app:assembleDebug
```

The APK is written to `android/app/build/outputs/apk/debug/`. For the CLI, run `npm install` at the repo root.
The [README](README.md#build-from-source) and [docs/SPEC.md](docs/SPEC.md) have more.

## Making a change

1. Fork the repo and branch from `main`.
2. Keep the pull request small and about one thing.
3. Run the checks for the part you touched before you push.

   **Android app** (from `android/`):

   ```sh
   ./gradlew :app:testDebugUnitTest :app:lintRelease
   ```

   **Command-line watchers:** run the script you changed with `--help` and with the options you touched.

   **Website** (only if `docs/` changed). Install the tools once, serve `docs/`, then run the checks from a
   second terminal:

   ```sh
   cd tools/landing
   npm ci
   npx playwright install chromium     # first time only

   python3 serve.py 8802 ../../docs                              # terminal 1
   node check-page.mjs                                           # terminal 2
   node check-links.mjs
   ```

   `serve.py` is a threaded server; the plain `python3 -m http.server` drops connections when the hero
   check opens many browsers at once. `check-hero-overlap.mjs` looks for the site on port 8801, so serve it there as well (or set `URL`):

   ```sh
   python3 serve.py 8801 ../../docs
   node check-hero-overlap.mjs
   ```

   It samples the hero animation for about 75 seconds per viewport. `check-page.mjs` and `check-links.mjs`
   take a base URL as an optional argument and default to port 8802.

4. Try the change on a phone or emulator. Say in the pull request how you checked it.
   [android/e2e/README.md](android/e2e/README.md) describes the adb-driven checks for a connected phone.
5. Open the pull request and fill in the template. CI must pass. `main` needs a review before it merges.

Write commit messages as conventional commits: `type(scope): summary`, in the present tense, with a few
sentences about why when it isn't obvious. Recent examples:

- `feat(android): alert details screen`
- `fix(android): a sold-out show is a good check, so its released seats ring`
- `fix(site): stack the hero meta line up to 439px`
- `test(site): landing page checks and screenshot tools`
- `docs: README with logo, badges, links and a features table`

## BookMyShow's unofficial APIs

SeatCue talks to BookMyShow's unofficial, undocumented web APIs, which sit behind Cloudflare and can change or
block the app at any time. Keep that in mind when you change anything that reads them.

- Keep request volume low and respect the existing request queue and back-off. Don't add faster polling.
- Be careful when capturing fixtures with `tools/capture-fixtures.js`: bodies are saved unchanged, so check
  that nothing personal ended up in them before you commit.
- Don't commit real booking IDs, cookies, tokens or account details.
- SeatCue never books, holds or pays for anything, and a change that does is out of scope.

## Rules that protect users

These are not up for debate in a pull request, because breaking them would hurt people who trust SeatCue.

- No SeatCue server, account, ads, analytics, crash reporters or third-party telemetry. SeatCue talks to
  BookMyShow, and to an ntfy server only when the user turns forwarding on. A new network destination needs
  the [privacy policy](docs/privacy.html) changed in the same release.
- Never ask for a permission SeatCue doesn't clearly need.
- Never commit keystores, `keystore.properties` or any secret. If you commit one by accident, tell the
  maintainers straight away so it can be rotated.

## Code style

- Kotlin in the app and Node.js in the CLI. Match the style of the file you are editing.
- Write the reason in a comment when the code does something surprising. Skip comments that repeat the code.
- User-facing text lives in `strings.xml`. Keep it short and plain, written from the user's side of the screen.

## Debug builds

A debug build is a separate app, `app.seatcue.debug`. It installs beside the real SeatCue without replacing it,
and has its own alerts and settings.

## Project layout

| Path | Contents |
|---|---|
| `android/` | The app: Jetpack Compose UI, watch engine, BookMyShow client, alarm and notifications, Room storage |
| `android/e2e/` | adb-driven checks for a connected phone (debug build) |
| `*.js` | The command-line watchers |
| `tools/` | `capture-fixtures.js` for test fixtures, and `landing/` for the website checks |
| `docs/` | The project website (GitHub Pages), the spec, screenshots and brand assets |

## Releases

Maintainers publish releases, each with a signed APK and its SHA-256 checksum. Release builds read their
signing key from a git-ignored `android/keystore.properties`. Contributors never need the signing key.

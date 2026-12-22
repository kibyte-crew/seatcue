# Working rules, tooling and lessons

## Owner's rules (still in force)

- Every commit ends with a Claude `Co-Authored-By` trailer naming the model that did the work.
- Commit, push, merge or release only when the owner asks. Never request a review from a person or bot without the owner's explicit consent.
- Never commit secrets. `android/seatcue-release.jks` and `android/keystore.properties` are git-ignored; never print the password.
- Use they/them for anyone whose pronouns are not stated.
- UI work: mock first (HTML rendered with headless Chrome), owner approves, then build, then check on a real phone beside the mock. See `DESIGN.md`.
- Smoothness: janky frames at most 5 % on the bench build for every transition the app owns.

## Phone safety

- Test only on `app.seatcue.debug` or `app.seatcue.bench`. Never uninstall, clear data of, or force-stop the real `app.seatcue`; check its `lastUpdateTime` before and after phone work. The owner has installed releases over it themselves or asked for it explicitly (`adb install -r`, data kept).
- Never save a real alert. A debug alarm ring (`DEBUG_ALARM`) must be stopped at once.
- Debug and bench app data is throwaway; no backups or restores needed.
- Do not change the phone's system colours with adb: on Samsung it does not revert (the Monochrome palette switch survives `settings delete`; only the owner can re-pick in Wallpaper and style).
- Privacy: do not screenshot with the notification shade open or personal content on screen. The README screenshots have the status bar cropped.
- The phone must be awake and unlocked for taps; the e2e guard refuses to act when another app is in front.

## Build and test

```
export JAVA_HOME=/opt/homebrew/opt/openjdk@17   # any JDK 17
export ANDROID_HOME=$HOME/Library/Android/sdk
cd android
./gradlew :app:testDebugUnitTest :app:assembleDebug :app:assembleBench :app:lintRelease -q
```

- Read gradle's own exit code, never one hidden behind a pipe. A compile error once let a stale APK get installed.
- Test counts are in `app/build/test-results/testDebugUnitTest/*.xml` (1413 at 0.3.0). Robolectric tests miss real-device crashes: cold-start on a phone after touching `MainActivity`, the splash or anything with bitmaps.
- `android/local.properties` (SDK path) is local and untracked; recreate it.
- Device harness: `android/e2e/adb.sh` (`launch`, `shot`, `tree`, `tapid`, `tapt`, `tap`, `swipe`, `type`, `back`, `broadcast`). Debug broadcasts: `DEBUG_SEED`, `DEBUG_ALARM` (rings!), `DEBUG_CLEAR`, `DEBUG_APPEARANCE`. The bench build exposes no resource ids, so use `tapt` (tap by text). `android/e2e/README.md` has the rest. Wireless adb pairing: `android/e2e/pair.sh`.
- Bench measurement: `adb shell dumpsys gfxinfo app.seatcue.bench reset`, run the transition three or more times, read janky % and the 90th and 99th percentile (SPEC 6.6).

## Release routine

1. Bump `versionCode` and `versionName` in `android/app/build.gradle.kts`; update the SPEC title line, line 3 and the build table; add a CHANGELOG entry and the link references.
2. Full suite, `lintRelease`, `assembleRelease`. Check the APK with `apksigner verify --print-certs`: the SHA-256 must be `ae1bc9496c9380b5b52ffc61991466b4640d3ce5132e07bf8f3c0b7803ba9c9f` (same key as 0.1.0 to 0.3.0).
3. Commit `chore(release): SeatCue x.y.z`, `git tag -a vX.Y.Z`, push `main` and the tag over HTTPS.
4. `gh release create vX.Y.Z --latest --verify-tag` with the APK and a `shasum -a 256` file; notes follow the 0.3.0 layout.
5. The README and the landing page link to `releases/latest`, so they need no edit per release.

GitHub auth on the old machine: the SSH key and default `gh` login were a read-only work account; pushes used HTTPS with the owner's keychain credential, and releases needed the owner's token passed as `GH_TOKEN` with `GITHUB_TOKEN` unset. On a new machine just log in as the repo owner (`gh auth login` with write scope).

## Things that bite

- **BookMyShow throttling.** Burst requests get HTTP 429/403. All app traffic goes through `core/bms/RequestQueue.kt` (at least 1 s apart, 403 back-off). Keep probes from a laptop sequential with pauses.
- **Persisted JSON** (`AlertSpec`, `SeatPreference`, `Show`, `AlertWatchState`): every new field needs a default so older rows decode. Alerts must survive updates.
- **Seat ids**: repeated row letters are renamed per class (ruling R30). Changing the id scheme breaks existing alerts with marked seats.
- **Samsung**: switching the launcher icon alias can close the app once. Brand battery steps differ per maker (SPEC 5.10).
- **Agents and worktrees** (when using subagents): `git stash` is shared across worktrees, so never stash in an agent worktree; reset an agent worktree to the right base before work; run a cold start on the phone after splash changes.
- **Landing page**: static files in `docs/`, served by GitHub Pages from `main`. Local preview: `python3 -m http.server -d docs 8000`. Check the motion-paused state first when a phone mock looks wrong (`.motion-paused .ph::before`).
- **Not tracked on purpose**: `android/e2e/out/` (screenshots), `docs/design/` and `.superpowers/` on the old machine (history, superseded plans, finished mocks, logo explorations). Nothing in them is needed any more; what mattered is in this folder and in `docs/SPEC.md`.

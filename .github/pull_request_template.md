## What changed and why

## How it was checked

- [ ] `./gradlew :app:testDebugUnitTest :app:lintRelease` passes (from `android/`)
- [ ] The app builds and the change was tried on a device or emulator
- [ ] If `docs/` changed: `check-page.mjs`, `check-hero-overlap.mjs` and `check-links.mjs` in `tools/landing/` pass

## Privacy and safety

- [ ] No real booking IDs, tokens, cookies or personal data in code, fixtures or logs
- [ ] No new permission or network destination (or it is explained above)
- [ ] BookMyShow request volume is not increased

## Docs

- [ ] The README, website or privacy policy is updated if this changes what users see or what SeatCue sends

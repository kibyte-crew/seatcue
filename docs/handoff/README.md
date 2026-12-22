# SeatCue hand-off pack

Written 2026-12-22 when the original working machine was retired. It carries what used to live only in local, git-ignored notes. Read these in order:

| File | What it is |
|---|---|
| [`../SPEC.md`](../SPEC.md) | The app as built at v0.3.0. Authoritative for behaviour. Section 9 is the short planned list. |
| [`DESIGN.md`](DESIGN.md) | The design as it stands: owner decisions, what was rejected, rules that override mocks. Read before touching any UI. |
| [`PENDING.md`](PENDING.md) | Everything not built yet, with the root causes, findings and decisions already made. Start here to pick up work. |
| [`WORKING-RULES.md`](WORKING-RULES.md) | Owner's rules, build / test / release routine, phone safety, hard-won lessons. |
| [`mocks/`](mocks) | The one mock still needed as a build reference (activity log). Every other mock was built and is gone on purpose. |

## State at hand-off

- `main` has v0.3.0 (tag `v0.3.0`, GitHub release with `SeatCue-0.3.0.apk`, versionCode 3) plus a landing-page commit. 1413 unit tests green, `lintRelease` 0 errors.
- The owner's real phone runs 0.3.0. The landing page is served from `docs/` on `main` through GitHub Pages.
- Nothing is half-built. No open branches matter.

## Not in git, and why it matters

- **Release signing key** (`android/seatcue-release.jks` and `android/keystore.properties`) is git-ignored and exists on the old machine only. If it is lost, no update can ever install over the installed 0.x apps (users would have to uninstall first and lose their alerts). The owner must copy both files somewhere safe (password manager or encrypted backup) and never commit them. Release cert SHA-256 for checking: `ae1bc9496c9380b5b52ffc61991466b4640d3ce5132e07bf8f3c0b7803ba9c9f`.
- GitHub credentials for pushing and releasing are in the old machine's keychain. See `WORKING-RULES.md` for the routine on a new machine.
- Debug and bench app data on the owner's phone is throwaway.

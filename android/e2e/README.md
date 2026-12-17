# On-device check harness

Runs a flow on the owner's phone (wireless adb), saves screenshots and puts each next to its approved mock.

```sh
android/e2e/run.sh smoke                       # debug app (app.seatcue.debug), the default
android/e2e/run.sh smoke --app app.seatcue.bench # the bench (release-like) app
```

**The owner's real app (`app.seatcue`) is never driven.** `run.sh` and `adb.sh` refuse `APP=app.seatcue` (exit 1 / 2, nothing sent to the
phone) unless `E2E_REAL_APP=1` is set on purpose; even then `launch` and `run.sh` print a loud warning, because they force-stop and restart the
real app. `flows/alarm.sh` is stricter: it rings an alarm, so it only runs on a `*.debug` build, with no override, and its cleanup force-stops
only `$APP`. `bash android/e2e/guards-test.sh` checks these rules with a fake adb, and the weekend dates `flows/create.sh` ticks (`weekend.py`), without a phone.

Needs the debug app installed (`cd android && ./gradlew :app:installDebug`), the phone unlocked and connected, Maestro
(`/opt/homebrew/bin/maestro`, run with Java 17 from `/opt/homebrew/opt/openjdk@17`; `run.sh` sets that) and ffmpeg.

## Output

`out/<flow>/` (git-ignored). A screenshot named `NN-<what>@<mock>` is paired with `mocks/<mock>.png` into
`NN-<what>-vs-<mock>.png` (phone left, mock right, both 1400 px tall). A screenshot named `NN-<what>` has no mock and is not paired.
`run.sh` prints every path it wrote. Mock names: `home, create1-movie, create2-theatres, create3-show, create4-seats,
create5-review, alarm, match, setup, appearance-1..4`.

## Writing a flow

`flows/<flow>.yaml` is a Maestro flow; `appId` is rewritten from `--app`. Use `takeScreenshot: 03-theatres@create2-theatres`
(no extension; Maestro adds `.png`). Compose test tags are visible as resource ids in debug builds (`id: fix-battery`).
Flows must stop at Review: never tap "Start watching" (it saves an alert and can ring a real alarm). Alarm and Match screens
are reached with the debug broadcasts only.

## adb helper

`adb.sh shot NAME | tree | tap X Y | tapt TEXT | tapid TEST_TAG | type TEXT | back | swipe X1 Y1 X2 Y2 [MS] | pinch CX CY R0 R1 [MS] | launch | broadcast ACTION`.
`pinch` is two fingers on a horizontal line through (CX,CY), R0 px either side, moving to R1 px (R1 > R0 zooms in). `input` has no multi-touch, so it
writes the touch screen's events with `sendevent`; it exits 2 and does nothing if the phone does not allow that. Both fingers are lifted by a trap in
the same shell and again by a separate adb call afterwards, so a dropped session cannot leave one on the glass; the gesture takes about 0.4 s.
`broadcast DEBUG_SEED --es spec "'<AlertSpec json>'"`, `broadcast DEBUG_ALARM`, `broadcast DEBUG_CLEAR`, `broadcast DEBUG_APPEARANCE --es theme FROST --es mode LIGHT`
(theme BOREALIS|FROST|MATERIAL_YOU, mode SYSTEM|DARK|LIGHT; `--ez restore true` puts back the look the first change found, so a flow that
switches it must restore it at the end) go to the debug receiver of
`$APP` (default `app.seatcue.debug`). Seed with a past show date so the watcher can never find seats and ring.

`tap`, `tapt`, `type`, `back`, `swipe` and `pinch` refuse (stderr message, exit 1) unless the focused window is exactly `$APP`, so a stray input never
lands in another app, or in another SeatCue build such as the real app, on the owner's phone. `E2E_ALLOW_ANY_APP=1` skips that check for a
flow that must act outside the app on purpose. `shot`, `tree`, `launch` and `broadcast` are not guarded by it (`launch` force-stops `$APP`, which is
why the real app is refused above).

## Maestro vs adb fallback

Maestro 2.14 drives Android 17 fine, so flows are YAML. If its driver breaks on a future Android, add `flows/<flow>.sh`
(written with `adb.sh`, saving shots via `adb.sh shot NN-what@mock`) and run `E2E_DRIVER=adb run.sh <flow>`; the output
contract is the same. Note: Maestro 2.x only writes screenshots under `--test-output-dir`, so `run.sh` lifts them out of there.

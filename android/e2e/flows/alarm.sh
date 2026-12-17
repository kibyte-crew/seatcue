#!/bin/bash
# Alarm and Match, driven with the debug broadcasts only: DEBUG_ALARM stores one paused, finished-match debug alert (never polled; seat map
# built in the debug build, so it works offline) and rings it through the real path (G10 + G11). Never saves an alert from the UI.
# The full-screen alarm only shows over a locked, dark screen (an unlocked phone gets a heads-up instead), so this flow turns the screen off
# first: afterwards the owner must unlock the phone. The ring is always stopped on exit, and the flow fails if an AlarmService is still up.
# Pairs 01-alarm with mocks/alarm.png and 02-match with mocks/match.png. Run via: android/e2e/run.sh alarm
# Only the debug build (app.seatcue.debug) is allowed: the flow rings an alarm and force-stops $APP, and must never do either to the owner's real app.
set -e
H=$(cd "$(dirname "$0")/.." && pwd); A="$H/adb.sh"
ADB=${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}; SERIAL=${SERIAL:-adb-RZGL11T2CLX-5xmNgf._adb-tls-connect._tcp}
APP=${APP:-app.seatcue.debug}
a(){ "$ADB" -s "$SERIAL" "$@"; }
case "$APP" in
  app.seatcue.debug) ;;
  *) echo "alarm.sh: refusing APP=$APP: this flow rings an alarm and force-stops the app, so it only runs on the debug build (app.seatcue.debug)." >&2; exit 1;;
esac

# Fail before ringing anything if the alarm screen could not show: without this permission the ring runs with no screen to dismiss it.
fsi=$(a shell appops get "$APP" USE_FULL_SCREEN_INTENT 2>/dev/null | tr -d '\r')
case "$fsi" in
  *": allow"*) ;;
  *) echo "alarm.sh: USE_FULL_SCREEN_INTENT is not allowed for $APP (appops says: ${fsi:-nothing}). Allow it once with:" >&2
     echo "  $ADB -s $SERIAL shell appops set $APP USE_FULL_SCREEN_INTENT allow" >&2
     exit 1;;
esac

cleanup(){
  local rc=$? out
  trap - EXIT
  "$A" tapt "Dismiss · stop ringing" >/dev/null 2>&1 || true
  sleep 1
  # Always stop the app (that ends the service, the sound and the notification), whether or not an alarm screen ever appeared.
  a shell am force-stop "$APP" >/dev/null 2>&1 || true
  sleep 1
  # Then check. If adb itself fails the state is UNKNOWN, never "stopped".
  if out=$(a shell dumpsys activity services "$APP" 2>/dev/null); then
    if printf '%s' "$out" | grep -q "AlarmService"; then
      echo "alarm.sh: AlarmService is STILL running; stop it with: $ADB -s $SERIAL shell am force-stop $APP" >&2; rc=1
    fi
  else
    echo "alarm.sh: !!! Could not confirm the ring stopped — check the phone and stop it manually !!!" >&2; rc=1
  fi
  echo "alarm.sh: the phone screen was turned off for this flow; unlock it now." >&2
  exit $rc
}
trap cleanup EXIT

"$A" broadcast DEBUG_CLEAR >/dev/null; sleep 2
a shell input keyevent KEYCODE_SLEEP; sleep 2      # idempotent, unlike KEYCODE_POWER (26)
"$A" broadcast DEBUG_ALARM >/dev/null; sleep 5
"$A" shot 01-alarm@alarm
# Slide to open: drag the knob (found by its description) across the track, ending near the right screen edge.
size=$(a shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${size%x*}
b=$("$A" dump | python3 -c '
import sys,re,xml.etree.ElementTree as E
for n in E.fromstring(sys.stdin.read()).iter("node"):
  if n.get("content-desc")=="Slide to open":
    x1,y1,x2,y2=map(int,re.findall(r"\d+",n.get("bounds")));print((x1+x2)//2,(y1+y2)//2);break')
[ -n "$b" ] || { echo "alarm.sh: slide knob not found" >&2; exit 1; }
set -- $b
"$A" swipe "$1" "$2" $((W - 30)) "$2" 500; sleep 4
# A locked phone asks for the PIN before Match can show: only shoot Match when the app is in front.
if a shell dumpsys window 2>/dev/null | grep -E 'mCurrentFocus' | grep -q "$APP/app.seatcue.MainActivity"; then
  "$A" shot 02-match@match
  "$A" back; sleep 1
else
  echo "alarm.sh: Match is not in front (phone still locked), so no 02-match shot. Unlock the phone, then open the app (adb.sh launch) to look at Match." >&2
fi

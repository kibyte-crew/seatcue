#!/bin/bash
# Alarm and Match, driven with the debug broadcasts only: DEBUG_SEED seeds a past-dated alert (it cannot ring), DEBUG_ALARM rings a fake
# alarm through the real path (id 999999, G10 + G11). Never saves an alert from the UI. The ring is stopped at the end, whatever happens.
# Pairs 01-alarm with mocks/alarm.png and 02-match with mocks/match.png. Run via: android/e2e/run.sh alarm
set -e
H=$(cd "$(dirname "$0")/.." && pwd); A="$H/adb.sh"
ADB=${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}; SERIAL=${SERIAL:-adb-RZGL11T2CLX-5xmNgf._adb-tls-connect._tcp}
spec="'{\"city\":\"hyderabad\",\"regionCode\":\"HYD\",\"movieQuery\":\"x\",\"movieTitle\":\"Monsoon Static\",\"eventGroup\":null,\"format\":null,\"languages\":[],\"venueCodes\":[],\"dates\":[\"20200101\"],\"windows\":[],\"fixedShow\":null,\"seats\":{\"count\":2,\"together\":false,\"rows\":null,\"centre\":false,\"category\":null,\"pickedSeatIds\":[\"G10\",\"G11\"],\"watchSeats\":true},\"eventCode\":null}'"
stop_ring(){ "$A" tapt "Dismiss · stop ringing" >/dev/null 2>&1 || true; }
trap stop_ring EXIT
"$A" broadcast DEBUG_CLEAR >/dev/null; sleep 2
"$A" broadcast DEBUG_SEED --es spec "$spec" >/dev/null; sleep 1
"$A" broadcast DEBUG_ALARM >/dev/null; sleep 4
"$A" shot 01-alarm@alarm
# Slide to open: drag the knob (found by its description) across the track, ending near the right screen edge.
size=$("$ADB" -s "$SERIAL" shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); W=${size%x*}
b=$("$A" dump | python3 -c '
import sys,re,xml.etree.ElementTree as E
for n in E.fromstring(sys.stdin.read()).iter("node"):
  if n.get("content-desc")=="Slide to open":
    x1,y1,x2,y2=map(int,re.findall(r"\d+",n.get("bounds")));print((x1+x2)//2,(y1+y2)//2);break')
[ -n "$b" ] || { echo "alarm.sh: slide knob not found" >&2; exit 1; }
set -- $b
"$A" swipe "$1" "$2" $((W - 30)) "$2" 500; sleep 4
"$A" shot 02-match@match
"$A" back; sleep 1

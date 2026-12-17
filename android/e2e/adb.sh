#!/bin/bash
# Tiny adb driver for the owner's phone.
#   adb.sh shot NAME | tree | dump | tap X Y | tapt TEXT | tapid TEST_TAG | type TEXT | back | swipe X1 Y1 X2 Y2 [MS] | launch | broadcast ACTION [extra am args]
# APP (default app.seatcue.debug) is the package driven; E2E_OUT (default e2e/out/adhoc) is where `shot` writes.
# ACTION is the short name, e.g. DEBUG_SEED; it goes to the debug receiver of $APP only.
ADB=${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}
SERIAL=${SERIAL:-adb-RZGL11T2CLX-5xmNgf._adb-tls-connect._tcp}
APP=${APP:-app.seatcue.debug}
HERE=$(cd "$(dirname "$0")" && pwd)
OUT=${E2E_OUT:-$HERE/out/adhoc}
a(){ "$ADB" -s "$SERIAL" "$@"; }
dump(){ a shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; a exec-out cat /sdcard/ui.xml; }
# Input commands only run while a SeatCue app is in front, so a stray tap can never hit another app (e.g. after Home or a crash).
# E2E_ALLOW_ANY_APP=1 skips the check for a flow that must act outside the app on purpose.
guard(){
  [ "${E2E_ALLOW_ANY_APP:-}" = 1 ] && return 0
  local f; f=$(a shell dumpsys window 2>/dev/null | grep -E 'mCurrentFocus' | head -1)
  case "$f" in
    *" app.seatcue.debug/"*|*" app.seatcue.bench/"*|*" app.seatcue/"*) return 0;;
  esac
  echo "adb.sh: refusing $1: foreground is not app.seatcue(.debug) [${f:-no focus}]. Run 'adb.sh launch' or set E2E_ALLOW_ANY_APP=1." >&2; exit 1
}
case "$1" in tap|tapt|tapid|type|back|swipe) guard "$1";; esac
case "$1" in
  shot) mkdir -p "$OUT"
     if a exec-out screencap -p > "$OUT/$2.png" && [ -s "$OUT/$2.png" ]; then echo "$OUT/$2.png"
     else rm -f "$OUT/$2.png"; echo "adb.sh: screencap failed for $2" >&2; exit 1; fi;;
  dump) dump;;
  tree) dump | python3 -c '
import sys,xml.etree.ElementTree as E
r=E.fromstring(sys.stdin.read())
for n in r.iter("node"):
  t=n.get("text","");d=n.get("content-desc","");i=n.get("resource-id","")
  if t or d or (n.get("clickable")=="true"):
    print(("C " if n.get("clickable")=="true" else "  ")+n.get("bounds")+" "+repr(t[:60])+(" desc="+repr(d[:60]) if d else "")+(" id="+i if i else ""))';;
  tap) a shell input tap "$2" "$3";;
  tapt) b=$(dump | python3 -c '
import sys,re,xml.etree.ElementTree as E
q=sys.argv[1];r=E.fromstring(sys.stdin.read())
for n in r.iter("node"):
  if q in (n.get("text","")+"|"+n.get("content-desc","")):
    x1,y1,x2,y2=map(int,re.findall(r"\d+",n.get("bounds")));print((x1+x2)//2,(y1+y2)//2);break' "$2")
     if [ -n "$b" ]; then a shell input tap $b && echo "tapped $2 @ $b"; else echo "NOT FOUND: $2"; exit 1; fi;;
  tapid) b=$(dump | python3 -c '
import sys,re,xml.etree.ElementTree as E
q=sys.argv[1];r=E.fromstring(sys.stdin.read())
for n in r.iter("node"):
  if n.get("resource-id","").endswith("/"+q) or n.get("resource-id","")==q:
    x1,y1,x2,y2=map(int,re.findall(r"\d+",n.get("bounds")));print((x1+x2)//2,(y1+y2)//2);break' "$2")
     if [ -n "$b" ]; then a shell input tap $b && echo "tapped id $2 @ $b"; else echo "NOT FOUND id: $2"; exit 1; fi;;
  type) a shell input text "$(echo "$2" | sed 's/ /%s/g')";;
  back) a shell input keyevent KEYCODE_BACK;;
  swipe) a shell input swipe "$2" "$3" "$4" "$5" "${6:-300}";;
  launch) a shell am force-stop "$APP"; a shell monkey -p "$APP" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; echo "launched $APP";;
  broadcast) act=$2; shift 2
     a shell am broadcast -n "$APP/app.seatcue.debug.DebugReceiver" -a "app.seatcue.$act" "$@";;
  *) sed -n 2,5p "$0"; exit 1;;
esac

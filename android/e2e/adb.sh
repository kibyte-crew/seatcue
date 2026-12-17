#!/bin/bash
# Tiny adb driver for the owner's phone.
#   adb.sh shot NAME | tree | dump | tap X Y | tapt TEXT | tapid TEST_TAG | type TEXT | back | swipe X1 Y1 X2 Y2 [MS] | pinch CX CY R0 R1 [MS] | launch | broadcast ACTION [extra am args]
# APP (default app.seatcue.debug) is the package driven; E2E_OUT (default e2e/out/adhoc) is where `shot` writes.
# ACTION is the short name, e.g. DEBUG_SEED; it goes to the debug receiver of $APP only.
# The owner's real app is app.seatcue: it is never driven (launch force-stops it) unless E2E_REAL_APP=1 is set on purpose.
ADB=${ADB:-$HOME/Library/Android/sdk/platform-tools/adb}
SERIAL=${SERIAL:-adb-RZGL11T2CLX-5xmNgf._adb-tls-connect._tcp}
APP=${APP:-app.seatcue.debug}
HERE=$(cd "$(dirname "$0")" && pwd)
OUT=${E2E_OUT:-$HERE/out/adhoc}
REAL_APP=app.seatcue
if [ "$APP" = "$REAL_APP" ] && [ "${E2E_REAL_APP:-}" != 1 ]; then
  echo "adb.sh: refusing APP=$REAL_APP, the owner's real app (launch force-stops it, input lands in it). Drive app.seatcue.debug or app.seatcue.bench, or set E2E_REAL_APP=1 on purpose." >&2; exit 1
fi
a(){ "$ADB" -s "$SERIAL" "$@"; }
dump(){ a shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; a exec-out cat /sdcard/ui.xml; }
# Input commands only run while $APP itself is in front, so a stray tap can never hit another app (e.g. after Home or a crash), nor another
# SeatCue build such as the owner's real app. E2E_ALLOW_ANY_APP=1 skips the check for a flow that must act outside the app on purpose.
guard(){
  [ "${E2E_ALLOW_ANY_APP:-}" = 1 ] && return 0
  local f; f=$(a shell dumpsys window 2>/dev/null | grep -E 'mCurrentFocus' | head -1)
  case "$f" in
    *" $APP/"*) return 0;;
  esac
  echo "adb.sh: refusing $1: foreground is not $APP [${f:-no focus}]. Run 'adb.sh launch' or set E2E_ALLOW_ANY_APP=1." >&2; exit 1
}
case "$1" in tap|tapt|tapid|type|back|swipe|pinch) guard "$1";; esac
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
  pinch) # Two fingers on a horizontal line through (CX,CY), R0 px either side of it, moving to R1 px (R1 > R0 zooms in). `input` has no
     # multi-touch, so this writes the touch screen's events with sendevent. Exit 2 (nothing done) if the phone does not allow that.
     ADB="$ADB" SERIAL="$SERIAL" python3 - "$2" "$3" "$4" "$5" "${6:-400}" <<'PY' || exit $?
import os,re,subprocess,sys
cx,cy,r0,r1,ms=[float(v) for v in sys.argv[1:6]]
adb=[os.environ["ADB"],"-s",os.environ["SERIAL"],"shell"]
def sh(cmd): return subprocess.run(adb+[cmd],capture_output=True,text=True)
def fail(msg): print("adb.sh pinch: "+msg,file=sys.stderr); sys.exit(2)
dev=None
for block in re.split(r"add device \d+: ",sh("getevent -p").stdout)[1:]:
    m=re.match(r"(/dev/input/event\d+)",block)
    x=re.search(r"(?:0035|ABS_MT_POSITION_X)\s*:.*?max (\d+)",block); y=re.search(r"(?:0036|ABS_MT_POSITION_Y)\s*:.*?max (\d+)",block)
    if m and x and y and re.search(r"(?:002f|ABS_MT_SLOT)\s*:",block): dev=(m.group(1),int(x.group(1)),int(y.group(1))); break
if not dev: fail("no multi-touch screen found in getevent -p")
size=re.search(r"(\d+)x(\d+)",sh("wm size").stdout)
if not size: fail("cannot read the screen size")
sw,sh_=int(size.group(1)),int(size.group(2))
path,mx,my=dev
def raw(x,y): return round(x*mx/(sw-1)),round(y*my/(sh_-1))
def ev(t,c,v): return "sendevent %s %d %d %d"%(path,t,c,v)
def pos(slot,x,y):
    rx,ry=raw(x,y); return [ev(3,47,slot),ev(3,53,rx),ev(3,54,ry)]
# Both fingers lift in three places, so one can never be left on the glass: a trap in the same shell (it runs when that shell ends for any
# reason, a dropped adb session included), and a separate adb call after this one, even when the gesture failed. Lifting twice is harmless.
ups=[ev(3,47,0),ev(3,57,4294967295),ev(3,47,1),ev(3,57,4294967295),ev(1,330,0),ev(0,0,0)]
steps=8
cmds=[]
for i in range(steps+1):
    r=r0+(r1-r0)*i/steps
    if i==0:
        for slot in (0,1): cmds+=[ev(3,47,slot),ev(3,57,100+slot)]
        cmds.append(ev(1,330,1))
    cmds+=pos(0,cx-r,cy)+pos(1,cx+r,cy)+[ev(0,0,0),"sleep %.3f"%(ms/1000/steps)]
try:
    r=subprocess.run(adb+["trap '%s' EXIT HUP INT TERM; %s"%(";".join(ups),";".join(cmds))],capture_output=True,text=True,timeout=20)
finally:
    subprocess.run(adb+[";".join(ups)],capture_output=True,text=True,timeout=10)
if r.returncode!=0 or "could not" in (r.stdout+r.stderr).lower() or "permission" in (r.stdout+r.stderr).lower(): fail("sendevent refused: "+(r.stdout+r.stderr).strip()[:200])
PY
     ;;
  launch) [ "$APP" = "$REAL_APP" ] && echo "adb.sh: !!! E2E_REAL_APP=1: force-stopping and restarting the REAL app $APP on the owner's phone !!!" >&2
     a shell am force-stop "$APP"; a shell monkey -p "$APP" -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; echo "launched $APP";;
  broadcast) act=$2; shift 2
     a shell am broadcast -n "$APP/app.seatcue.debug.DebugReceiver" -a "app.seatcue.$act" "$@";;
  *) sed -n 2,5p "$0"; exit 1;;
esac

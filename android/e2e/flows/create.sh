#!/bin/bash
# Create flow through screens 1-5, with the seat map of screen 4 on a listed show. Stops at Review: never taps "Start watching", never saves an alert.
# Run via: android/e2e/run.sh create
set -e
H=$(cd "$(dirname "$0")/.." && pwd); A="$H/adb.sh"
"$A" launch; sleep 5
# The floating pill hides when every alert has ended (Home shows the calm card's own Create button instead).
"$A" tapid create-pill 2>/dev/null || "$A" tapid empty-create 2>/dev/null || "$A" tapt "Create alert"; sleep 3
"$A" shot 01-movie@create1-movie
"$A" tapt "Dune"; sleep 2
"$A" shot 01b-tile-selected@create1-movie
"$A" tapid movie-search; sleep 1.5
"$A" shot 02-dropdown-top10
"$A" type "moon"; sleep 3
"$A" shot 03-search-results
"$A" tapid movie-row; sleep 2
"$A" shot 04-chosen@create1-movie
"$A" tapid city-chip; sleep 2.5
"$A" shot 05-city-sheet
"$A" back; sleep 1
# Screen 2: theatres & dates
"$A" tapid next; sleep 2.5
"$A" shot 06-theatres-empty@create2-theatres
"$A" tapid theatre-search; sleep 1.5
"$A" shot 07-theatre-dropdown
"$A" type "a"; sleep 1.5
"$A" shot 07b-theatre-dropdown-a   # many chains: real logos or monograms, never the faint default tile
"$A" type "llu"; sleep 1.5
"$A" shot 08-theatre-filtered
"$A" tapid theatre-option; sleep 2.5
"$A" shot 09-theatre-chosen
# A second theatre, as the mock shows two ticked rows.
"$A" tapid theatre-search; sleep 1; "$A" type "pvr"; sleep 1.5
"$A" tapid theatre-option; sleep 2.5
# Everything below is picked by test tag, never by text that other nodes (e.g. a theatre's formats line) can contain.
ischecked(){ "$A" dump | python3 -c '
import sys,xml.etree.ElementTree as E
sys.exit(0 if any(n.get("resource-id","").split("/")[-1]==sys.argv[1] and n.get("checked")=="true" for n in E.fromstring(sys.stdin.read()).iter("node")) else 1)' "$1"; }
# Scroll the page one step: `scrollpage down` shows what is below, `up` what is above. Swipes normally run at x=700, y 1500-2400; with TAPSC_ANCHOR (a
# test tag that is always below the seat map) they start on that control instead, because one finger that starts on the map marks seats and never scrolls.
anchorxy(){ "$A" dump | python3 -c '
import sys,re,xml.etree.ElementTree as E
for n in E.fromstring(sys.stdin.read()).iter("node"):
  if n.get("resource-id","").split("/")[-1]==sys.argv[1]:
    b=list(map(int,re.findall(r"\d+",n.get("bounds")))); print((b[0]+b[2])//2,(b[1]+b[3])//2); break' "$1"; }
scrollpage(){
  if [ -n "${TAPSC_ANCHOR:-}" ]; then
    local xy; xy=$(anchorxy "$TAPSC_ANCHOR"); [ -n "$xy" ] || { echo "FLOW STATE WRONG: scroll anchor $TAPSC_ANCHOR is not on screen" >&2; exit 1; }
    set -- "$1" $xy
    if [ "$1" = down ]; then "$A" swipe "$2" "$3" "$2" "$(( $3 - 700 ))" 300; else "$A" swipe "$2" "$3" "$2" "$(( $3 + 700 ))" 300; fi
  elif [ "$1" = down ]; then "$A" swipe 700 2400 700 1500 300
  else "$A" swipe 700 1500 700 2200 300; fi
}
# Tap by test tag, scrolling the page up until the chip is above the pinned Next button.
tapsc(){ for _ in 1 2 3 4 5 6; do
  y=$("$A" dump | python3 -c '
import sys,re,xml.etree.ElementTree as E
for n in E.fromstring(sys.stdin.read()).iter("node"):
  if n.get("resource-id","").split("/")[-1]==sys.argv[1]:
    b=list(map(int,re.findall(r"\d+",n.get("bounds")))); print((b[1]+b[3])//2); break' "$1")
  if [ -n "$y" ] && [ "$y" -gt 1100 ] && [ "$y" -lt 2650 ]; then "$A" tapid "$1"; sleep 0.8; [ "$2" = nocheck ] || ischecked "$1" || { echo "FLOW STATE WRONG: $1 not selected after tap" >&2; exit 1; }; return; fi
  if [ -n "$y" ] && [ "$y" -le 1100 ]; then scrollpage up; else scrollpage down; fi; sleep 0.6
done; echo "tapsc: could not reach $1" >&2; exit 1; }
# Format fit: tap each format chip in turn (with its row scrolled into view) until the theatre rows show both a "Lists " and a
# "Never listed " line, then shoot. If no chip does, the ticked theatres share every format: skip, don't fail.
top(){ for _ in 1 2 3 4 5 6; do "$A" swipe 700 1000 700 2300 250; done; sleep 0.8; }
subs(){ "$A" dump | python3 -c '
import sys,xml.etree.ElementTree as E
subs=[n.get("text","") for n in E.fromstring(sys.stdin.read()).iter("node") if n.get("resource-id","").split("/")[-1]=="theatre-sub"]
print("L" if any(t.startswith("Lists ") for t in subs) else "-", "N" if any(t.startswith("Never listed ") for t in subs) else "-")'; }
FITTED=
for i in 0 1 2 3 4 5; do
  top
  "$A" dump | grep -q "format-$i\"" || { "$A" swipe 700 2400 700 1500 300; sleep 0.6; "$A" dump | grep -q "format-$i\"" || break; }
  (tapsc "format-$i") >/dev/null 2>&1 || break
  sleep 1; top
  if [ "$(subs)" = "L N" ]; then FITTED=1; break; fi
done
if [ -n "$FITTED" ]; then "$A" shot 02c-format-fit@create2-theatres; echo "format fit ok (format-$i)"
else echo "SKIP format-fit: ticked theatres share all formats"; fi
tapsc format-any; sleep 0.8
tapsc format-0; sleep 1
# The coming weekend. On a Sunday its second day is the 8th date, behind "More dates" (weekend.py says so): open that first.
read -r SAT SUN NEEDMORE < <(python3 "$H/weekend.py")
if [ "$NEEDMORE" = 1 ]; then tapsc dates-more nocheck; sleep 1; fi
for D in $SAT $SUN; do tapsc "date-$D"; sleep 0.6; done
tapsc time-evening; sleep 1
for _ in 1 2 3 4 5 6; do "$A" swipe 700 1000 700 2300 250; done; sleep 0.8   # back to the top so the shot lines up with the mock
# Each chip was verified selected right after its tap (above). Fail loudly if the top of the page is not the mock's state: two ticked theatre rows and Next enabled.
"$A" dump | python3 -c '
import sys,xml.etree.ElementTree as E
r=E.fromstring(sys.stdin.read()); bad=[]
def tag(n): return n.get("resource-id","").split("/")[-1]
nodes=[n for n in r.iter("node")]
rows=[n for n in nodes if tag(n)=="theatre-row"]
if len(rows)<2 or any(n.get("checked")!="true" for n in rows): bad.append("expected >=2 ticked theatre rows, got %d" % len(rows))
nx=[n for n in nodes if tag(n)=="next"]
if not nx or not any(c.get("clickable")=="true" for c in nx[0].iter("node")): bad.append("Next is not enabled")
if bad: print("FLOW STATE WRONG: "+"; ".join(bad), file=sys.stderr); sys.exit(1)
print("state ok")' || exit 1
"$A" shot 02-theatres@create2-theatres
# The dates and time window further down, then the rest of the dates ("More dates").
"$A" swipe 700 2400 700 900 300; sleep 0.8
"$A" shot 02b-dates-time@create2-theatres
# Screens 3 (Show), 4 (Seats, on a listed show's map) and 5 (Review) with the state above. Then back to screen 2 for the extra shots.
hasid(){ "$A" dump | python3 -c '
import sys,xml.etree.ElementTree as E
sys.exit(0 if any(n.get("resource-id","").split("/")[-1]==sys.argv[1] for n in E.fromstring(sys.stdin.read()).iter("node")) else 1)' "$1"; }
need(){ hasid "$1" || { echo "FLOW STATE WRONG: $1 not on screen" >&2; exit 1; }; }
"$A" tapid next; sleep 3
need step-show
"$A" shot 03-show@create3-show
# Screen 4 needs a fixed show for its map: open the first listed show (ALLU's if there is one). With none listed the controls are checked without a map.
SHOWXY=$("$A" dump | python3 -c '
import sys,re,xml.etree.ElementTree as E
best=None
for n in E.fromstring(sys.stdin.read()).iter("node"):
  t=n.get("text","")
  if re.match(r"^[A-Z][a-z]{2} \d+ · \d+:\d\d [AP]M · ",t):
    b=list(map(int,re.findall(r"\d+",n.get("bounds")))); c=((b[0]+b[2])//2,(b[1]+b[3])//2)
    if best is None or "ALLU" in t: best=c
    if "ALLU" in t: break
if best: print(*best)')
if [ -n "$SHOWXY" ]; then "$A" tap $SHOWXY; sleep 1; else echo "NOTE: no listed show on screen 3: screen 4 is checked without its map" >&2; fi
"$A" tapid next; sleep 3
need step-seats
# State of the seat map from the dump: free-seat centres (from each seat's position and the seats' pitch: a transformed node's own size is not
# trustworthy), how many seats read "wanted", and the Seats needed value. Prints one JSON object.
seatinfo(){ "$A" dump | python3 -c '
import sys,re,json,xml.etree.ElementTree as E
free=[];wanted=0;wat=[];needed=None;chips={}
for n in E.fromstring(sys.stdin.read()).iter("node"):
  d=n.get("content-desc",""); i=n.get("resource-id","").split("/")[-1]
  b=list(map(int,re.findall(r"\d+",n.get("bounds") or "0 0 0 0")))
  if re.match(r"^[A-Z]+\d+ (free|wheelchair)$",d): free.append((b[0],b[1]))
  elif re.match(r"^[A-Z]+\d+ (booked and )?wanted$",d): wanted+=1; wat.append((b[0],b[1]))
  if i=="seats-needed": needed=n.get("text")
  if i.startswith("chip-"): chips[i]=n.get("checked")=="true" or n.get("selected")=="true"
px=py=0
if free:
  rows={}
  for x,y in free: rows.setdefault(y,[]).append(x)
  d=[b-a for xs in rows.values() for a,b in zip(sorted(xs),sorted(xs)[1:]) if b>a]
  px=min(d) if d else 0
  ys=sorted(rows); dy=[b-a for a,b in zip(ys,ys[1:]) if b>a]; py=min(dy) if dy else 0
print(json.dumps({"free":free,"wanted":wanted,"wanted_at":wat,"needed":needed,"px":px,"py":py,"chips":chips}))'; }
jf(){ python3 -c 'import sys,json;d=json.load(sys.stdin);print(eval(sys.argv[1]))' "$1"; }
if hasid seat-map; then
  I=$(seatinfo)
  [ "$(echo "$I" | jf 'len(d["free"])')" -gt 20 ] || { echo "FLOW STATE WRONG: the seat map shows fewer than 20 free seats" >&2; exit 1; }
  [ "$(echo "$I" | jf 'd["wanted"]')" = 0 ] || { echo "FLOW STATE WRONG: seats are marked before any tap or drag" >&2; exit 1; }
  # Drag a block with one finger: from a seat ~30% across and ~35% down the free seats to a seat ~62% across and ~60% down (across the first aisle on most halls).
  DRAG=$(echo "$I" | python3 -c '
import sys,json
d=json.load(sys.stdin); f=d["free"]; px,py=d["px"],d["py"]
xs=[p[0] for p in f]; ys=[p[1] for p in f]
def near(fx,fy):
  tx=min(xs)+fx*(max(xs)-min(xs)); ty=min(ys)+fy*(max(ys)-min(ys))
  p=min(f,key=lambda q:(q[0]-tx)**2+(q[1]-ty)**2); return p[0]+px//2,p[1]+py//2
a=near(0.30,0.35); b=near(0.62,0.60); print(*a,*b)')
  "$A" swipe $DRAG 700; sleep 1.2
  I=$(seatinfo)
  W=$(echo "$I" | jf 'd["wanted"]'); N=$(echo "$I" | jf 'd["needed"]')
  [ "$W" -ge 2 ] || { echo "FLOW STATE WRONG: dragging a block marked $W seats" >&2; exit 1; }
  [ "$N" -ge "$(( W > 6 ? 6 : W ))" ] && [ "$N" -le 6 ] || { echo "FLOW STATE WRONG: Seats needed is $N after marking $W seats (it follows the marks, 1-6)" >&2; exit 1; }
  "$A" shot 04-seats@create4-seats
  # A shortcut chip replaces the marks: Centre (the mock's selected chip). The chips sit under the map on screen, so no scrolling should be needed;
  # if it is, the swipes start on the Seats needed value (always below the map), never on the seat map, where a finger marks seats.
  TAPSC_ANCHOR=seats-needed tapsc chip-centre
  I=$(seatinfo)
  [ "$(echo "$I" | jf 'd["chips"].get("chip-centre")')" = True ] || { echo "FLOW STATE WRONG: chip-centre is not lit after tapping it" >&2; exit 1; }
  [ "$(echo "$I" | jf 'd["wanted"]')" -ge 2 ] || { echo "FLOW STATE WRONG: the Centre chip marked no seats" >&2; exit 1; }
  "$A" shot 04d-seats-centre
  # Light and Frost (design 5.4.1: other themes and modes apply their own tokens to the same layout): the debug receiver switches the look, and the
  # phone's own look is put back afterwards, also if the flow stops half way.
  restore_look(){ "$A" broadcast DEBUG_APPEARANCE --ez restore true >/dev/null 2>&1 || true; }
  trap restore_look EXIT
  # One pixel inside a marked seat (its tint is the theme's accent over the page) tells each look from the others: it must change with the mode and
  # with the theme, so a broadcast that did nothing, or the wrong thing, fails here instead of giving four identical shots.
  command -v ffmpeg >/dev/null || { echo "FLOW STATE WRONG: ffmpeg is needed to check the looks" >&2; exit 1; }
  WXY=$(echo "$I" | python3 -c 'import sys,json;d=json.load(sys.stdin);w=sorted(d["wanted_at"]);m=w[len(w)//2];print(m[0]+d["px"]//2,m[1]+d["py"]//2)')
  pixel(){ ffmpeg -v error -i "$1" -vf "crop=1:1:$2:$3" -f rawvideo -pix_fmt rgb24 - | od -An -tu1 | tr -s ' \n' ' ' | sed 's/^ //; s/ $//'; }
  dist(){ python3 -c 'import sys;a=list(map(int,sys.argv[1].split()));b=list(map(int,sys.argv[2].split()));print(sum(abs(x-y) for x,y in zip(a,b)))' "$1" "$2"; }
  for LOOK in "BOREALIS DARK 04e-seats-dark" "BOREALIS LIGHT 04f-seats-light" "FROST DARK 04g-seats-frost" "FROST LIGHT 04h-seats-frost-light"; do
    set -- $LOOK
    "$A" broadcast DEBUG_APPEARANCE --es theme "$1" --es mode "$2" >/dev/null; sleep 2.5
    need seat-map
    [ "$(seatinfo | jf 'd["chips"].get("chip-centre")')" = True ] || { echo "FLOW STATE WRONG: the Centre chip is not lit after switching to $1 $2" >&2; exit 1; }
    SHOT=$("$A" shot "$3")
    eval "PX_$1_$2=\"\$(pixel \"\$SHOT\" $WXY)\""
    # each switch must show: this shot against the one before it (the first has nothing of its own to be compared with; the pairs below cover it)
    eval "NOW_PX=\$PX_$1_$2"
    if [ -n "${PREV_PX:-}" ]; then
      DP=$(dist "$PREV_PX" "$NOW_PX")
      [ "$DP" -ge 24 ] || { echo "FLOW STATE WRONG: switching to $1 $2 changed nothing on screen (marked-seat pixel $PREV_PX -> $NOW_PX, difference $DP < 24)" >&2; exit 1; }
    fi
    PREV_PX=$NOW_PX
  done
  for PAIR in "BOREALIS_DARK BOREALIS_LIGHT 60 the mode" "FROST_DARK FROST_LIGHT 60 the mode" "BOREALIS_DARK FROST_DARK 24 the theme" "BOREALIS_LIGHT FROST_LIGHT 24 the theme"; do
    set -- $PAIR
    eval "P=\$PX_$1; Q=\$PX_$2"
    D=$(dist "$P" "$Q")
    [ "$D" -ge "$3" ] || { echo "FLOW STATE WRONG: $1 and $2 look alike (marked-seat pixel $P vs $Q, difference $D < $3): $4 $5 did not change" >&2; exit 1; }
  done
  restore_look; trap - EXIT; sleep 2
  # Two fingers zoom in (needs sendevent on the phone: adb.sh pinch exits 2 when that is not allowed, and the zoomed shot is skipped).
  P0=$(echo "$I" | jf 'd["px"]')
  CX=$(echo "$DRAG" | awk '{print int(($1+$3)/2)}'); CY=$(echo "$DRAG" | awk '{print int(($2+$4)/2)}')
  if "$A" pinch "$CX" "$CY" 70 300 400; then
    sleep 1; I=$(seatinfo); P1=$(echo "$I" | jf 'd["px"]')
    [ "$P1" -ge "$(( P0 * 3 / 2 ))" ] || { echo "FLOW STATE WRONG: seat pitch $P0 -> $P1 px after the pinch: the map did not zoom" >&2; exit 1; }
    "$A" shot 04c-seats-zoomed
  else echo "NOTE: pinch not possible through adb on this phone: do the zoomed shot by hand" >&2; fi
else
  tapsc chip-centre
fi
"$A" tapid next; sleep 3
need step-review; need review-sentence; need start-watching   # present only: Start watching is NEVER tapped
"$A" dump | python3 -c '
import sys,xml.etree.ElementTree as E
t=[n.get("text","") for n in E.fromstring(sys.stdin.read()).iter("node") if n.get("resource-id","").split("/")[-1]=="review-sentence"]
if not t or not t[0].startswith("Alert me when"): print("FLOW STATE WRONG: review sentence is %r" % t, file=sys.stderr); sys.exit(1)' || exit 1
"$A" shot 05-review@create5-review
for _ in 1 2 3; do "$A" back; sleep 1.5; done
need step-theatres
if [ "$NEEDMORE" != 1 ]; then tapsc dates-more nocheck; sleep 1; fi   # on a Sunday the list is already open: a date past the first week starts it expanded
"$A" shot 10-more-dates
# More chains ticked, to see their logos in the rows (not a mock state).
for _ in 1 2 3 4 5 6; do "$A" swipe 700 1000 700 2300 250; done; sleep 0.8
for Q in asian inox prasads; do
  "$A" tapid theatre-search; sleep 1; "$A" type "$Q"; sleep 1.5
  "$A" tapid theatre-option; sleep 2.5
done
"$A" shot 11-ticked-chains

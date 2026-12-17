#!/bin/bash
# Create flow through screens 1-3 and 5 (Task 8 adds screen 4's seat map). Stops at Review: never taps "Start watching", never saves an alert.
# Run via: android/e2e/run.sh create
set -e
H=$(cd "$(dirname "$0")/.." && pwd); A="$H/adb.sh"
"$A" launch; sleep 5
"$A" tapid create-pill; sleep 3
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
# Tap by test tag, scrolling the page up until the chip is above the pinned Next button.
tapsc(){ for _ in 1 2 3 4 5 6; do
  y=$("$A" dump | python3 -c '
import sys,re,xml.etree.ElementTree as E
for n in E.fromstring(sys.stdin.read()).iter("node"):
  if n.get("resource-id","").split("/")[-1]==sys.argv[1]:
    b=list(map(int,re.findall(r"\d+",n.get("bounds")))); print((b[1]+b[3])//2); break' "$1")
  if [ -n "$y" ] && [ "$y" -gt 1100 ] && [ "$y" -lt 2650 ]; then "$A" tapid "$1"; sleep 0.8; [ "$2" = nocheck ] || ischecked "$1" || { echo "FLOW STATE WRONG: $1 not selected after tap" >&2; exit 1; }; return; fi
  if [ -n "$y" ] && [ "$y" -le 1100 ]; then "$A" swipe 700 1500 700 2200 300; else "$A" swipe 700 2400 700 1500 300; fi; sleep 0.6
done; echo "tapsc: could not reach $1" >&2; exit 1; }
# Format fit: pick a format only some of the ticked theatres list (its chip says "N of M theatres"). The chips and the rows are
# not always in the hierarchy together, so each is asserted with the page scrolled to it: chips first, then the top.
top(){ for _ in 1 2 3 4 5 6; do "$A" swipe 700 1000 700 2300 250; done; sleep 0.8; }
fitchip(){ "$A" dump | python3 -c '
import sys,xml.etree.ElementTree as E
for n in E.fromstring(sys.stdin.read()).iter("node"):
  i=n.get("resource-id","").split("/")[-1]
  d=n.get("content-desc","")
  if i.startswith("format-") and i!="format-any" and " of " in d and d.endswith(" theatres"): print(i); break'; }
FIT=$(fitchip)
if [ -z "$FIT" ]; then "$A" swipe 700 2400 700 1500 300; sleep 0.6; FIT=$(fitchip); fi
[ -n "$FIT" ] || { echo "FLOW STATE WRONG: no format chip shows an N of M count (all ticked theatres list every format)" >&2; exit 1; }
tapsc "$FIT"; sleep 1
top
"$A" dump | python3 -c '
import sys,xml.etree.ElementTree as E
subs=[n.get("text","") for n in E.fromstring(sys.stdin.read()).iter("node") if n.get("resource-id","").split("/")[-1]=="theatre-sub"]
if not any(t.startswith("Lists ") for t in subs) or not any(t.startswith("Never listed ") for t in subs): print("FLOW STATE WRONG: expected a Lists and a Never listed sub-line, got %r" % subs, file=sys.stderr); sys.exit(1)
print("format fit ok")' || exit 1
"$A" shot 02c-format-fit@create2-theatres
tapsc format-any; sleep 0.8
tapsc format-0; sleep 1
SAT=$(python3 -c 'import datetime as d;t=d.datetime.now(d.timezone(d.timedelta(hours=5,minutes=30))).date();s=t+d.timedelta((5-t.weekday())%7);print(s,s+d.timedelta(1))')
for D in $SAT; do tapsc "date-$D"; sleep 0.6; done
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
# Screens 3 (Show) and 5 (Review) with the state above; screen 4 passes with its defaults. Then back to screen 2 for the extra shots.
hasid(){ "$A" dump | python3 -c '
import sys,xml.etree.ElementTree as E
sys.exit(0 if any(n.get("resource-id","").split("/")[-1]==sys.argv[1] for n in E.fromstring(sys.stdin.read()).iter("node")) else 1)' "$1"; }
need(){ hasid "$1" || { echo "FLOW STATE WRONG: $1 not on screen" >&2; exit 1; }; }
"$A" tapid next; sleep 3
need step-show
"$A" shot 03-show@create3-show
"$A" tapid next; sleep 2.5
need step-seats
"$A" tapid next; sleep 3
need step-review; need review-sentence; need start-watching   # present only: Start watching is NEVER tapped
"$A" dump | python3 -c '
import sys,xml.etree.ElementTree as E
t=[n.get("text","") for n in E.fromstring(sys.stdin.read()).iter("node") if n.get("resource-id","").split("/")[-1]=="review-sentence"]
if not t or not t[0].startswith("Alert me when"): print("FLOW STATE WRONG: review sentence is %r" % t, file=sys.stderr); sys.exit(1)' || exit 1
"$A" shot 05-review@create5-review
for _ in 1 2 3; do "$A" back; sleep 1.5; done
need step-theatres
tapsc dates-more nocheck; sleep 1
"$A" shot 10-more-dates
# More chains ticked, to see their logos in the rows (not a mock state).
for _ in 1 2 3 4 5 6; do "$A" swipe 700 1000 700 2300 250; done; sleep 0.8
for Q in asian inox prasads; do
  "$A" tapid theatre-search; sleep 1; "$A" type "$Q"; sleep 1.5
  "$A" tapid theatre-option; sleep 2.5
done
"$A" shot 11-ticked-chains

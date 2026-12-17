#!/bin/bash
# Settings, city row -> city sheet, first-run Setup, Appearance parts 1-3, and Appearance in Frost light. Driven by adb.sh (taps by test tag,
# each paired shot is preceded by an assertion on what is on screen). Never saves an alert; changes nothing but the look, and puts that back
# on exit (DEBUG_APPEARANCE --ez restore true), whatever happens. Pairs 03-setup with mocks/setup.png and 05..08 with appearance-1..4.
# Run via: android/e2e/run.sh settings
set -e
H=$(cd "$(dirname "$0")/.." && pwd); A="$H/adb.sh"
restore(){ "$A" broadcast DEBUG_APPEARANCE --ez restore true >/dev/null 2>&1 || true; }
trap restore EXIT
has(){ "$A" dump | grep -q "$1"; }
# expect TEXT: the state may take a moment to show (dialogs, sheets), so look for up to ~6 s before calling the flow wrong.
expect(){ for _ in 1 2 3 4 5 6 7 8; do has "$1" && return; sleep 0.8; done; echo "FLOW STATE WRONG: expected '$1' on screen" >&2; exit 1; }
# Scroll the page until the node with text $1 starts above y=$2 (px); swipes 1000 px each, up to 8 times.
scrolltop(){ for _ in 1 2 3 4 5 6 7 8; do
  y=$("$A" dump | python3 -c '
import sys,re,xml.etree.ElementTree as E
for n in E.fromstring(sys.stdin.read()).iter("node"):
  if n.get("text","")==sys.argv[1]:
    print(re.findall(r"\d+",n.get("bounds"))[1]); break' "$1")
  [ -n "$y" ] && [ "$y" -le "$2" ] && return
  "$A" swipe 700 2200 700 1200 400; sleep 0.8
done; echo "scrolltop: could not bring '$1' to the top" >&2; exit 1; }
scrollup(){ for _ in 1 2 3 4 5 6 7 8; do "$A" swipe 700 1200 700 2200 300; sleep 0.4; done; }

"$A" broadcast DEBUG_APPEARANCE --es theme BOREALIS --es mode DARK >/dev/null; sleep 1
"$A" launch; sleep 5
"$A" tapid settings-gear; sleep 2
expect "My Alerts"; expect "Appearance"
"$A" shot 01-settings
"$A" tapid settings-City; sleep 2.5
expect "Choose your city"
"$A" shot 02-settings-city-sheet
"$A" back; sleep 1.2
"$A" tapid "settings-Setup checklist"; sleep 2.5
expect "Once per phone"
"$A" shot 03-setup@setup
# The first row that needs something (it has a "-why" target); the brand row always does, so there is always one.
why=$("$A" dump | python3 -c '
import sys,re,xml.etree.ElementTree as E
for n in E.fromstring(sys.stdin.read()).iter("node"):
  m=re.match(r"setup-(\w+)-why$",n.get("resource-id","").split("/")[-1])
  if m: print(m.group(1)); break')
[ -n "$why" ] || { echo "FLOW STATE WRONG: no Setup row with a why target" >&2; exit 1; }
"$A" tapid "setup-$why-why"; sleep 1.2
expect "setup-explanation"; [ "$why" = brand ] || expect "fix-$why"   # the dialog's tags show, and a not-OK item offers its fix
"$A" shot 04-setup-explanation
"$A" back; sleep 1.2
expect "Once per phone"; ! has "setup-explanation" || { echo "FLOW STATE WRONG: Back did not close the dialog" >&2; exit 1; }   # closing the dialog keeps Setup
"$A" tapid "setup-$why-why"; sleep 1.2; expect "setup-explanation"
"$A" tap 540 200; sleep 1.2   # a tap outside the dialog (top of the scrim) closes it too
expect "Once per phone"; ! has "setup-explanation" || { echo "FLOW STATE WRONG: tap outside did not close the dialog" >&2; exit 1; }
"$A" back; sleep 1.5
"$A" tapid settings-Appearance; sleep 2.5
expect "MATCH FOUND"
"$A" shot 05-appearance-look@appearance-1
scrolltop "ATMOSPHERE" 700; expect "Film grain"
"$A" shot 06-appearance-atmosphere@appearance-2
scrolltop "SEAT MAP" 700; expect "Match theme automatically"
"$A" shot 07-appearance-seat-icon@appearance-3
scrollup
"$A" broadcast DEBUG_APPEARANCE --es theme FROST --es mode LIGHT >/dev/null; sleep 2.5
expect "MATCH FOUND"; expect "Dark mode only"
"$A" shot 08-appearance-frost-light@appearance-4

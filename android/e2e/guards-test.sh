#!/bin/bash
# Self-test of the e2e safety rules, run on the laptop with a fake adb: no phone is touched. Run: bash android/e2e/guards-test.sh
#   - the owner's real app (app.seatcue) is never driven unless E2E_REAL_APP=1, and then launch warns loudly;
#   - input commands run only while exactly $APP is in front (not another SeatCue build, not the real app);
#   - flows/alarm.sh only runs on a *.debug build and its cleanup force-stops only $APP.
HERE=$(cd "$(dirname "$0")" && pwd)
T=$(mktemp -d); trap 'rm -rf "$T"' EXIT
mkdir "$T/bin"
printf '#!/bin/sh\nexit 0\n' > "$T/bin/sleep"; chmod +x "$T/bin/sleep"   # the flows sleep for seconds between steps
cat > "$T/adb" <<'FAKE'
#!/bin/bash
shift 2   # -s SERIAL
echo "$*" >> "$FAKE_LOG"
case "$*" in
  "shell dumpsys window") echo "  mCurrentFocus=Window{1a2b3c u0 ${FAKE_FOCUS:-none}}";;
  "shell appops get "*) echo "USE_FULL_SCREEN_INTENT: allow";;
  "shell wm size") echo "Physical size: 1080x2400";;
  "exec-out cat /sdcard/ui.xml") echo '<hierarchy><node content-desc="Slide to open" bounds="[100,200][300,400]"/></hierarchy>';;
  "exec-out screencap -p") echo PNG;;
  "shell dumpsys activity services "*) echo "no services";;
esac
FAKE
chmod +x "$T/adb"

FAILS=0
run(){ : > "$T/log"; env PATH="$T/bin:$PATH" ADB="$T/adb" SERIAL=fake FAKE_LOG="$T/log" E2E_OUT="$T/out" "$@" >"$T/stdout" 2>"$T/stderr"; RC=$?; }
logged(){ grep -Eq -- "$1" "$T/log"; }
ok(){ if eval "$2"; then echo "ok   $1"; else echo "FAIL $1"; FAILS=$((FAILS + 1)); fi; }

# adb.sh: the real app
run APP=app.seatcue bash "$HERE/adb.sh" launch
ok "adb.sh refuses the real app by default" '[ $RC -ne 0 ] && grep -q "refusing" "$T/stderr"'
ok "...and sends the phone nothing" '[ ! -s "$T/log" ]'
run APP=app.seatcue bash "$HERE/adb.sh" broadcast DEBUG_CLEAR
ok "...for every command, not just launch" '[ $RC -ne 0 ] && [ ! -s "$T/log" ]'
run APP=app.seatcue E2E_REAL_APP=1 bash "$HERE/adb.sh" launch
ok "E2E_REAL_APP=1 lets launch run" '[ $RC -eq 0 ] && logged "force-stop app\.seatcue\$"'
ok "...with a loud warning" 'grep -q "REAL app app.seatcue" "$T/stderr"'

# adb.sh: input only while exactly $APP is in front
run APP=app.seatcue.debug FAKE_FOCUS="app.seatcue.debug/app.seatcue.MainActivity" bash "$HERE/adb.sh" tap 1 2
ok "tap runs while \$APP is in front" '[ $RC -eq 0 ] && logged "input tap 1 2"'
for other in app.seatcue app.seatcue.bench app.seatcue.debugger app.other; do
  run APP=app.seatcue.debug FAKE_FOCUS="$other/app.seatcue.MainActivity" bash "$HERE/adb.sh" tap 1 2
  ok "tap refused while $other is in front (APP=app.seatcue.debug)" '[ $RC -ne 0 ] && ! logged "input tap"'
done
run APP=app.seatcue.bench FAKE_FOCUS="app.seatcue.bench/app.seatcue.MainActivity" bash "$HERE/adb.sh" back
ok "APP=app.seatcue.bench: back runs on the bench build" '[ $RC -eq 0 ] && logged "KEYCODE_BACK"'
run APP=app.seatcue.bench FAKE_FOCUS="app.seatcue.debug/app.seatcue.MainActivity" bash "$HERE/adb.sh" back
ok "APP=app.seatcue.bench: back refused while the debug build is in front" '[ $RC -ne 0 ] && ! logged "KEYCODE_BACK"'
run APP=app.seatcue.debug E2E_ALLOW_ANY_APP=1 FAKE_FOCUS="com.android.settings/.Settings" bash "$HERE/adb.sh" tap 1 2
ok "E2E_ALLOW_ANY_APP=1 still skips the focus check" '[ $RC -eq 0 ] && logged "input tap 1 2"'

# run.sh
run bash "$HERE/run.sh" smoke --app app.seatcue
ok "run.sh refuses --app app.seatcue without E2E_REAL_APP=1" '[ $RC -ne 0 ] && grep -q "refusing" "$T/stderr" && [ ! -s "$T/log" ]'

# flows/alarm.sh
for bad in app.seatcue app.seatcue.bench app.seatcue.baseline; do
  run APP=$bad E2E_REAL_APP=1 bash "$HERE/flows/alarm.sh"
  ok "alarm.sh refuses APP=$bad before touching the phone" '[ $RC -ne 0 ] && grep -q "refusing" "$T/stderr" && [ ! -s "$T/log" ]'
done
run APP=app.seatcue.debug FAKE_FOCUS="app.seatcue.debug/app.seatcue.MainActivity" bash "$HERE/flows/alarm.sh"
ok "alarm.sh runs on a .debug build" '[ $RC -eq 0 ] && logged "DEBUG_ALARM"'
ok "...its cleanup force-stops \$APP" 'logged "force-stop app\.seatcue\.debug\$"'
ok "...and never the real app" '! logged "force-stop app\.seatcue\$"'

# flows/create.sh: the coming weekend's dates (weekend.py), and when the second day is behind "More dates" (the 8th date on screen)
for offset in 0 1 2 3 4 5 6; do
  today=$(python3 -c "import datetime as d;print(d.date(2026,12,14)+d.timedelta($offset))")   # a Monday, then the days after it
  out=$(python3 "$HERE/weekend.py" "$today" 2>&1)
  ok "weekend.py $today ($(python3 -c "import datetime as d;print(d.date.fromisoformat('$today').strftime('%A'))")): '$out'" 'python3 - "$today" "$out" <<PY
import sys,datetime as d
t=d.date.fromisoformat(sys.argv[1]); sat,sun,more=sys.argv[2].split()
sat=d.date.fromisoformat(sat); sun=d.date.fromisoformat(sun)
assert sat.weekday()==5 and 0<=(sat-t).days<=6, "first is the coming Saturday (today if it is one)"
assert sun==sat+d.timedelta(1), "second is the Sunday after it"
assert more==("1" if (sun-t).days>=7 else "0") and (more=="1")==(t.weekday()==6), "More dates is needed exactly when the Sunday is the 8th date: only on a Sunday"
PY'
done
bash -n "$HERE/flows/create.sh" && ok "flows/create.sh parses" true

[ $FAILS -eq 0 ] && echo "all guard checks passed" || { echo "$FAILS guard check(s) failed"; exit 1; }

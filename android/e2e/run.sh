#!/bin/bash
# run.sh <flow> [--app app.seatcue.debug|app.seatcue.bench]
# The owner's real app (app.seatcue) is refused: a flow stops and restarts the app, and seeds or clears alerts. E2E_REAL_APP=1 allows it on purpose.
# Runs flows/<flow>.yaml with Maestro (falls back to flows/<flow>.sh driven by adb.sh), writes screenshots to out/<flow>/,
# then pair.sh builds the NN-<what>-vs-<mock>.png side-by-sides. See README.md.
set -e
HERE=$(cd "$(dirname "$0")" && pwd)
FLOW=${1:?usage: run.sh <flow> [--app <package>]}; shift
export APP=app.seatcue.debug
while [ $# -gt 0 ]; do case "$1" in --app) APP=$2; shift 2;; *) echo "unknown arg $1" >&2; exit 2;; esac; done
if [ "$APP" = app.seatcue ]; then
  [ "${E2E_REAL_APP:-}" = 1 ] || { echo "run.sh: refusing --app app.seatcue, the owner's real app (flows stop and restart the app). Use app.seatcue.debug or app.seatcue.bench, or set E2E_REAL_APP=1 on purpose." >&2; exit 2; }
  echo "run.sh: !!! E2E_REAL_APP=1: this flow will stop and restart the REAL app app.seatcue on the owner's phone !!!" >&2
fi
export SERIAL=${SERIAL:-adb-RZGL11T2CLX-5xmNgf._adb-tls-connect._tcp}
OUT="$HERE/out/$FLOW"; export E2E_OUT="$OUT"
rm -rf "$OUT"; mkdir -p "$OUT"
export JAVA_HOME=${MAESTRO_JAVA_HOME:-/opt/homebrew/opt/openjdk@17}

if [ -f "$HERE/flows/$FLOW.yaml" ] && [ "${E2E_DRIVER:-maestro}" = maestro ]; then
  sed "s/^appId:.*/appId: $APP/" "$HERE/flows/$FLOW.yaml" > "$OUT/.flow.yaml"
  (cd "$OUT" && /opt/homebrew/bin/maestro --device "$SERIAL" test --no-ansi --test-output-dir "$OUT/.maestro" .flow.yaml) >&2
  # Maestro 2.x keeps takeScreenshot files under the test-output dir (<ts>/<flow>/takeScreenshot/): lift them up to $OUT.
  find "$OUT/.maestro" -path '*/takeScreenshot/*.png' -exec mv {} "$OUT"/ \;
  rm -rf "$OUT/.maestro"
elif [ -f "$HERE/flows/$FLOW.sh" ]; then
  bash "$HERE/flows/$FLOW.sh" >&2
else
  echo "no flows/$FLOW.yaml or flows/$FLOW.sh" >&2; exit 2
fi
rm -f "$OUT/.flow.yaml"
shopt -s nullglob; shots=("$OUT"/*.png)
if [ ${#shots[@]} -eq 0 ]; then echo "run.sh: flow '$FLOW' produced no screenshots in $OUT" >&2; exit 1; fi
printf 'shot: %s\n' "${shots[@]}"
"$HERE/pair.sh" "$OUT"

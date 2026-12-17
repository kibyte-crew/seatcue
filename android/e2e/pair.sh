#!/bin/bash
# pair.sh <outdir>: for every NN-<what>@<mock>.png in <outdir>, write NN-<what>-vs-<mock>.png
# (phone left, mock right, both scaled to 1400 px tall). Prints every path written.
set -e
DIR=${1:?usage: pair.sh <outdir>}
HERE=$(cd "$(dirname "$0")" && pwd)
FFMPEG=${FFMPEG:-/opt/homebrew/bin/ffmpeg}
for f in "$DIR"/*@*.png; do
  [ -e "$f" ] || continue
  base=$(basename "$f" .png); what=${base%@*}; mock=${base#*@}
  m="$HERE/mocks/$mock.png"
  [ -f "$m" ] || { echo "no mock $mock for $base" >&2; continue; }
  out="$DIR/$what-vs-$mock.png"
  "$FFMPEG" -y -loglevel error -i "$f" -i "$m" \
    -filter_complex "[0:v]scale=-2:1400[a];[1:v]scale=-2:1400[b];[a][b]hstack=inputs=2" -frames:v 1 "$out"
  echo "$out"
done

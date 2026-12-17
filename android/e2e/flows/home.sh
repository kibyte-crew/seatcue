#!/bin/bash
# Home (layout C), city sheet, seeded Home, Settings via the gear. Driven by adb.sh because it seeds alerts with DEBUG_SEED.
# Never saves a real alert: the seeded alerts are past-dated, so nothing can ring. Run via: android/e2e/run.sh home
set -e
H=$(cd "$(dirname "$0")/.." && pwd); A="$H/adb.sh"
spec(){ echo "'{\"city\":\"hyderabad\",\"regionCode\":\"HYD\",\"movieQuery\":\"x\",\"movieTitle\":\"$1\",\"eventGroup\":null,\"format\":null,\"languages\":[],\"venueCodes\":[],\"dates\":[\"20200101\"],\"windows\":[],\"fixedShow\":null,\"seats\":{\"count\":2,\"together\":false,\"rows\":null,\"centre\":false,\"category\":null,\"pickedSeatIds\":[\"G10\",\"G11\"],\"watchSeats\":true},\"eventCode\":null}'"; }
"$A" broadcast DEBUG_CLEAR >/dev/null; sleep 2
"$A" launch; sleep 5
"$A" shot 01-home-empty@home
"$A" tapt "Hyderabad ▾"; sleep 2
"$A" shot 02-city-sheet
"$A" back; sleep 1   # closes the sheet; Hyderabad is the default city
for t in "Monsoon Static" "The Last Signal" "Glass Harbor"; do "$A" broadcast DEBUG_SEED --es spec "$(spec "$t")" >/dev/null; sleep 1; done
"$A" launch; sleep 5
"$A" shot 03-home-seeded@home
"$A" tapt "Settings"; sleep 2     # gear
"$A" shot 04-settings
"$A" back; sleep 1

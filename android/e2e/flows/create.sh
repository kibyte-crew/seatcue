#!/bin/bash
# Create flow through screen 2 (Tasks 7-8 extend it). Stops long before Review's "Start watching"; never saves an alert.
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
"$A" type "allu"; sleep 1.5
"$A" shot 08-theatre-filtered
"$A" tapid theatre-option; sleep 2.5
"$A" shot 09-theatre-chosen
"$A" tapt "Dolby Cinema"; sleep 1
"$A" tapt "Weekend"; sleep 1
"$A" swipe 700 2000 700 1000 400; sleep 1
"$A" tapt "Evening"; sleep 1
"$A" shot 02-theatres@create2-theatres

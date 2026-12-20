#!/bin/sh
# Regression tests of the LR RAW engine on the host (also run by CI). SAN=1 for sanitizers.
set -e
cd "$(dirname "$0")"
T=${T:-/tmp/lr-raw-tests}
mkdir -p "$T"
./build.sh
R=./run_raw${SAN:+_san}
python3 gen_burst.py astronaut "$T/b_clean" 1 0 0 0 7 0.5
python3 gen_burst.py astronaut "$T/b_day" 8 1.5e-4 1e-6 0 7 0.5
python3 gen_burst.py astronaut "$T/b_night" 12 2.5e-3 3e-5 0 11 0.08
python3 gen_burst.py chelsea "$T/b_motion" 8 4e-4 2e-6 1 5 0.5
$R "$T/b_clean" 1 4 0 0 "$T/clean1.ppm" 2
$R "$T/b_day" 1 4 0 0 "$T/day1.ppm" 2
$R "$T/b_day" 8 4 0 0 "$T/day8.ppm" 2
$R "$T/b_day" 8 1 0 0 "$T/vivid.ppm" 2
$R "$T/b_night" 12 4 0 0 "$T/night12.ppm" 12.5
$R "$T/b_motion" 8 4 0 0 "$T/motion8.ppm" 2
$R "$T/b_day" 8 1 0.5 0.6 "$T/rot0.ppm" 2 1 0
$R "$T/b_day" 8 1 0.5 0.6 "$T/rot90.ppm" 2 1 90
$R "$T/b_day" 8 1 0.5 0.6 "$T/crop.ppm" 2 1 90 558 992
$R "$T/b_day" 8 1 0.45 0.6 "$T/ae_under.ppm" 0.5 1 0 0 0 0.20
$R "$T/b_day" 8 1 0.45 0.6 "$T/ae_ok.ppm" 2 1 0 0 0 0.20
python3 check.py "$T"

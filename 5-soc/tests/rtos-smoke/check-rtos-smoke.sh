#!/usr/bin/env bash
# SPDX-License-Identifier: MIT
# The smoke test of the real-time kernel: two tasks take turns, and a key from
# the script arrives through the interrupt controller.
#
#   check-rtos-smoke.sh <Vsim> <rtos-smoke.elf> <script.txt> <output file>

set -u
sim=$1 elf=$2 script=$3 out=$4

"$sim" +elf="$elf" +phone-script="$script" +max-cycles=5000000 > "$out"
code=$?

# The lines of the tasks only, as one line; then one letter for each turn.
letters=$(grep -x '[AB]*' "$out" | tr -d '\n')
turns=$(printf '%s' "$letters" | tr -s 'AB')
switches=$((${#turns} - 1))
claims=$(grep -cx 'claim 3' "$out")

echo "exit code $code, $switches switches, $claims line(s) of claim 3"
if [ "$code" -eq 0 ] && [ "$switches" -ge 10 ] && [ "$claims" -eq 1 ]; then
    echo "  OK      check-rtos-smoke"
else
    echo "  FAIL    check-rtos-smoke"
    exit 1
fi
#!/usr/bin/env bash
# Measures one or more versions of "Foyarr Benchmark" on the connected device, one after the other
# with the same tests, and prints the numbers.
#   benchmark/compare.sh <test.apk> <name>=<app.apk> [<name>=<app.apk> ...]
# ROUNDS (default 1): how often to go through all versions, so that a slow moment hits both.
# TESTS: only these classes, comma separated.
set -uo pipefail
test_apk="$1"; shift
app=io.github.blackrelaxoo.foyarr.benchmark
tests=io.github.blackrelaxoo.foyarr.macrobenchmark
classes="${TESTS:-$tests.StartupBenchmark,$tests.HomeScrollBenchmark,$tests.RailBenchmark}"
out=/sdcard/Android/media/$tests/additional_test_output
results=build/benchmark-results
rm -rf "$results"; mkdir -p "$results"
failed=0
adb shell svc power stayon true
adb install -r -t "$test_apk" || exit 1
for round in $(seq "${ROUNDS:-1}"); do
  for version in "$@"; do
    name="${version%%=*}"
    adb uninstall "$app" > /dev/null 2>&1
    adb install -r "${version#*=}" || exit 1
    adb shell rm -rf "$out"
    adb shell am instrument -w -e class "$classes" -e androidx.benchmark.suppressErrors EMULATOR,LOW-BATTERY \
      -e additionalTestOutputDir "$out" "$tests/androidx.test.runner.AndroidJUnitRunner" | tee "$results/$name-$round.log"
    grep -q "^OK (" "$results/$name-$round.log" || failed=1
    adb pull "$out" "$results/$name-$round" > /dev/null
  done
done
python3 "$(dirname "$0")/results.py" "$results"
exit $failed

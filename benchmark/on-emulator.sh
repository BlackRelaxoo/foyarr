#!/usr/bin/env bash
# What the "Benchmark" workflow does on its emulators. PART is what this one does: "start" and
# "scroll" measure all versions, "profile" records the baseline profile.
set -uo pipefail
tests=io.github.blackrelaxoo.foyarr.macrobenchmark
adb logcat -c && adb logcat -G 8M
# GitHub's machines have no graphics chip: at 1080p one frame took 0.4 s, whatever the app did. The
# same layout in a small picture leaves the app's own work as the larger part.
adb shell wm size 640x360 && adb shell wm density 107
if [ "$PART" = profile ]; then
  adb install -r -t ../apks/test.apk && adb install -r ../apks/record.apk
  adb shell am instrument -w -e class "$tests.BaselineProfileGenerator" -e androidx.benchmark.suppressErrors EMULATOR \
    -e additionalTestOutputDir "/sdcard/Android/media/$tests/profile" "$tests/androidx.test.runner.AndroidJUnitRunner" | tee profile.log
  mkdir -p build/profile && adb pull "/sdcard/Android/media/$tests/profile" build/profile
  grep -q "^OK (" profile.log
  exit
fi
# Start only as on a TV that knows the app's profile: four versions take long enough.
[ "$PART" = start ] && export TESTS="$tests.StartupBenchmark#coldStartWithBaselineProfile"
[ "$PART" = scroll ] && export TESTS="$tests.HomeScrollBenchmark,$tests.RailBenchmark"
versions=()
for apk in ../apks/*.apk; do
  name=$(basename "$apk" .apk)
  [ "$name" = test ] || versions+=("$name=$apk")
done
bash benchmark/compare.sh ../apks/test.apk "${versions[@]}"
result=$?
# A run that ended on the launcher: did the app crash, hang, or was it killed? Made-up server, made-up user.
echo "Crashes, hangs and kills:"
adb logcat -d -b crash | tail -n 80
adb logcat -d -b events | grep -E "am_(crash|anr|kill|low_memory)" | grep -i -E "foyarr|low_memory" | tail -n 40
exit $result

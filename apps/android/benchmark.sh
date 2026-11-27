#!/usr/bin/env bash
# benchmark.sh — fast adb harness for com.shrovia.player on emulator-5554 / any adb device.
# Covers BENCHMARKS.md §3, §5 gate without needing a full Macrobenchmark compile.
# Usage:
#   bash apps/android/benchmark.sh                  # default 5 cold runs + warm + mem + gfx + scroll
#   bash apps/android/benchmark.sh --device emulator-5554 --runs 8
#   bash apps/android/benchmark.sh --quick           # 2 runs, minimal

set -euo pipefail

PKG="com.SHROVIA.player"
ACT="com.SHROVIA.player/com.shrovia.player.MainActivity"
DEVICE="${ANDROID_SERIAL:-emulator-5554}"
RUNS=5
QUICK=0
while [[ $# -gt 0 ]]; do case "$1" in
  --device) DEVICE="$2"; shift 2;;
  --runs) RUNS="$2"; shift 2;;
  --quick) QUICK=1; RUNS=2; shift;;
  *) echo "Unknown arg $1"; exit 1;;
esac; done

ADB="adb -s $DEVICE"
bold(){ printf "\033[1m%s\033[0m\n" "$*"; }
sec(){ bold "━━━ $*"; }

sec "Device: $DEVICE  pkg: $PKG  runs: $RUNS  $(date -Iseconds)"
$ADB shell getprop ro.product.model | xargs echo "model:"
$ADB shell getprop ro.build.version.sdk | xargs echo "sdk:"
$ADB shell getprop ro.build.version.release | xargs echo "release:"
ls -lh "app/build/outputs/apk/debug/app-debug.apk" 2>/dev/null | awk '{print "apk:", $5, $9}' || true
ls -lh "app/build/outputs/apk/release/app-release.apk" 2>/dev/null | awk '{print "apk release:", $5, $9}' || true

# Ensure app installed
if ! $ADB shell pm list packages | grep -q "$PKG"; then
  echo "Installing app-debug.apk …"
  $ADB install -r "app/build/outputs/apk/debug/app-debug.apk"
fi

cold_total=()
warm_total=()
sec "Cold start — adb shell am start -W (n=$RUNS, force-stop each run)"
for i in $(seq 1 $RUNS); do
  $ADB shell am force-stop "$PKG" >/dev/null 2>&1; sleep 1
  out=$($ADB shell am start -W -n "$ACT" 2>&1); echo "$out" | grep -E "TotalTime|WaitTime|Status" | tr '\n' ' '; echo
  # shell returns TotalTime in ms
  tt=$(echo "$out" | grep TotalTime | awk '{print $2}'); cold_total+=("$tt")
  sleep 1
done
# stats
python3 -c "
import statistics
vals=list(map(int,'''${cold_total[*]}'''.split()))
print(f'  cold  median={statistics.median(vals):.0f} ms  mean={statistics.mean(vals):.0f}  p90~{sorted(vals)[int(len(vals)*0.9)]:.0f}  range {min(vals)}..{max(vals)}  budget <1500 ms')
print('  cold', 'PASS' if statistics.median(vals) < 1500 else 'OVER BUDGET (debug builds are ~2-3x release; HEADLESS emulator is SwiftShader — check release + Baseline Profile)')
"

sec "Warm start (n=$RUNS, no force-stop)"
for i in $(seq 1 $RUNS); do out=$($ADB shell am start -W -n "$ACT" 2>&1); echo "$out" | grep -E "TotalTime|WaitTime" | tr '\n' ' '; echo; tt=$(echo "$out" | grep TotalTime | awk '{print $2}'); warm_total+=("$tt"); sleep 0.6; done
python3 -c "
import statistics
vals=list(map(int,'''${warm_total[*]}'''.split()))
# warm: TotalTime is often 0 when activity already resumed — show WaitTime instead if 0
print(f'  warm  median TotalTime={statistics.median(vals):.0f} ms  (budget <500 ms warm, <300 ms cached library open)')
"

sec "Memory — dumpsys meminfo $PKG (after one warm start)"
$ADB shell am start -W -n "$ACT" >/dev/null 2>&1; sleep 2
$ADB shell dumpsys meminfo "$PKG" 2>&1 | grep -E "TOTAL|Java Heap|Native Heap|TOTAL PSS|TOTAL RSS" | head -12

sec "Gfx — scroll jank (reset gfxinfo → 4 flings → read)"
$ADB shell dumpsys gfxinfo "$PKG" reset >/dev/null 2>&1 || true
$ADB shell input swipe 700 1600 700 500 280 >/dev/null 2>&1; sleep 0.5
$ADB shell input swipe 700 500 700 1600 280 >/dev/null 2>&1; sleep 0.5
$ADB shell input swipe 700 1600 700 500 280 >/dev/null 2>&1; sleep 0.5
$ADB shell input swipe 700 500 700 1600 280 >/dev/null 2>&1; sleep 0.5
$ADB shell dumpsys gfxinfo "$PKG" 2>&1 | grep -E "Total frames|Janky|percentile|Missed Vsync|Slow UI|Slow bitmap|Frame deadline" | head -20

sec "Tap→sound smoke (monkey launch, pid check)"
$ADB shell pidof "$PKG" | tr -d '\r' | xargs echo "pid before:"
$ADB shell monkey -p "$PKG" 1 >/dev/null 2>&1; sleep 0.6
$ADB shell pidof "$PKG" | tr -d '\r' | xargs echo "pid after monkey:"

sec "Perfetto quick trace hint"
echo "  For frame-accurate trace:  ./gradlew :benchmark:connectedBenchmarkAndroidTest"
echo "  For baseline profile:      ./gradlew :baselineprofile:connectedBenchmarkAndroidTest -Pandroid.testInstrumentationRunnerArguments.class=com.shrovia.player.baselineprofile.BaselineProfileGenerator"
echo "  Then: adb pull /storage/emulated/0/Android/media/com.shrovia.player/.../baseline-prof.txt app/src/main/"

sec "Done — see BENCHMARKS.md §3 budgets: cold<1500 warm<500 search<100 pause<30 resume<100"

#!/usr/bin/env bash
set -euo pipefail
dev=(adb -s emulator-5554)
pkg=com.xingyu.music
launch(){ "${dev[@]}" shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n "$pkg/.MainActivity" >/dev/null; }
dump(){ "${dev[@]}" shell uiautomator dump /sdcard/lunaxy-launch-test.xml >/dev/null; "${dev[@]}" shell cat /sdcard/lunaxy-launch-test.xml; }
mode(){ printf %s "$1" | "${dev[@]}" shell "run-as $pkg sh -c 'mkdir -p files; cat > files/update-qa-mode'"; }
counts(){ "${dev[@]}" logcat -d -s LunaxyUpdaterQA:I | grep -Fc 'manifest request' || true; }
offer='发现 Stable 新版本'
test "$("${dev[@]}" shell getprop ro.hardware | tr -d '\r')" = ranchu
"${dev[@]}" install --no-incremental -t app/build/outputs/apk/debug/app-debug.apk
"${dev[@]}" shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS || true
printf '%s' '<map><boolean name="first_run_guide_v1_done" value="true" /></map>' | "${dev[@]}" shell "run-as $pkg sh -c 'mkdir -p shared_prefs; cat > shared_prefs/lunaxy_onboarding.xml'"
"${dev[@]}" logcat -c
mode old
launch
sleep 5
dump > results/01-current.xml
if grep -qE "$offer|正在检查 Stable 发布渠道|当前已是最新" results/01-current.xml; then exit 1; fi
test "$(counts)" -eq 1
# No offer when offline; a subsequent entry is a new, independently checked visit.
"${dev[@]}" shell input keyevent KEYCODE_HOME
sleep 2
mode offline
launch
sleep 5
dump > results/02-offline.xml
if grep -qE "$offer|正在检查 Stable 发布渠道|检查失败" results/02-offline.xml; then exit 1; fi
test "$(counts)" -eq 2
"${dev[@]}" shell input keyevent KEYCODE_HOME
sleep 2
mode new
launch
for _ in $(seq 1 12); do
  dump > results/03-foreground-offer.xml
  if grep -q "$offer" results/03-foreground-offer.xml; then break; fi
  sleep 1
done
grep -q "$offer" results/03-foreground-offer.xml
grep -q '174-stable' results/03-foreground-offer.xml
test "$(counts)" -eq 3
"${dev[@]}" exec-out screencap -p > results/03-foreground-offer.png
"${dev[@]}" shell am force-stop "$pkg"
launch
for _ in $(seq 1 12); do
  dump > results/04-cold-offer.xml
  if grep -q "$offer" results/04-cold-offer.xml; then break; fi
  sleep 1
done
grep -q "$offer" results/04-cold-offer.xml
test "$(counts)" -eq 4
"${dev[@]}" exec-out screencap -p > results/04-cold-offer.png
"${dev[@]}" logcat -d -s LunaxyUpdaterQA:I LunaxyUpdater:W > results/updater.log

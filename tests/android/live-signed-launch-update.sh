#!/usr/bin/env bash
set -euo pipefail
dev=(adb -s emulator-5554)
pkg=com.xingyu.music
offer='发现 Stable 新版本'
launch(){ "${dev[@]}" shell am start -W -a android.intent.action.MAIN -c android.intent.category.LAUNCHER -n "$pkg/.MainActivity"; }
dump(){ timeout 11 "${dev[@]}" shell uiautomator dump /sdcard/lunaxy-live.xml >/dev/null && "${dev[@]}" shell cat /sdcard/lunaxy-live.xml; }
await_offer(){
  label=$1
  deadline=$((SECONDS+75))
  while ((SECONDS<deadline)); do
    if dump > "results/$label.xml" && grep -q "$offer" "results/$label.xml" && grep -q '177-stable' "results/$label.xml"; then
      "${dev[@]}" exec-out screencap -p > "results/$label.png"
      printf 'LIVE_AUTO_OFFER %s after %ds\n' "$label" "$((75-deadline+SECONDS))"
      return 0
    fi
    sleep 2
  done
  "${dev[@]}" exec-out screencap -p > "results/$label-missing.png"
  printf 'MISSING_LIVE_AUTO_OFFER %s\n' "$label"
  return 1
}
save_logs(){ "${dev[@]}" logcat -d -s LunaxyUpdater:V AndroidRuntime:E ActivityTaskManager:I > results/live-logcat.txt || true; }
trap save_logs EXIT
test "$("${dev[@]}" shell getprop ro.hardware | tr -d '\r')" = ranchu
"${dev[@]}" install --no-incremental "$RUNNER_TEMP/lunaxy-1762.apk"
"${dev[@]}" shell pm grant "$pkg" android.permission.POST_NOTIFICATIONS || true
# Simulate an existing user by marking the original welcome guide complete in
# this isolated emulator only. APK, TLS, release URL and updater remain untouched.
"${dev[@]}" root
"${dev[@]}" wait-for-device
test "$("${dev[@]}" shell id -u | tr -d '\r')" = 0
printf '%s' '<map><boolean name="first_run_guide_v1_done" value="true" /></map>' | "${dev[@]}" shell "set -e; d=/data/user/0/$pkg; uid=\$(stat -c %u \$d); mkdir -p \$d/shared_prefs; cat > \$d/shared_prefs/lunaxy_onboarding.xml; chown \$uid:\$uid \$d/shared_prefs \$d/shared_prefs/lunaxy_onboarding.xml; chmod 771 \$d/shared_prefs; chmod 660 \$d/shared_prefs/lunaxy_onboarding.xml; restorecon -RF \$d/shared_prefs"
"${dev[@]}" unroot
"${dev[@]}" wait-for-device
"${dev[@]}" logcat -c
"${dev[@]}" shell am force-stop "$pkg"
launch
cold=0; await_offer 01-cold || cold=$?
"${dev[@]}" shell input keyevent KEYCODE_BACK
"${dev[@]}" shell input keyevent KEYCODE_HOME
sleep 2
launch
warm=0; await_offer 02-warm || warm=$?
"${dev[@]}" shell am force-stop "$pkg"
"${dev[@]}" install --no-incremental -r "$RUNNER_TEMP/lunaxy-1772.apk"
launch
sleep 12
dump > results/03-current.xml
if grep -qE "$offer|正在检查 Stable 发布渠道|当前已是最新" results/03-current.xml; then
  echo "Current version made an unsolicited update UI"; exit 1
fi
echo 'CURRENT_SILENT 1772; official same-signer cover install completed'
test "$cold" -eq 0 && test "$warm" -eq 0

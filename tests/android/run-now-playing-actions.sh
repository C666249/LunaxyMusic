#!/usr/bin/env bash
# Run only on a disposable Android emulator whose com.xingyu.music is not installed.
# Build :app:assembleDebug first; ANDROID_HOME and JAVA_HOME select Android SDK 36 / JDK.
set -euo pipefail
root=$(cd "$(dirname "${BASH_SOURCE[0]}")/../.." && pwd)
serial=${1:?Pass an explicit disposable emulator serial e.g. emulator-5554}
[[ "$serial" =~ ^emulator-[0-9]+$ ]] || { echo "Android emulator serial required." >&2; exit 2; }
sdk=${ANDROID_HOME:?}
bt="$sdk/build-tools/36.0.0"
jar="$sdk/platforms/android-36/android.jar"
adb=("$sdk/platform-tools/adb" -s "$serial")
key=${LUNAXY_DEBUG_KEYSTORE:-${ANDROID_USER_HOME:-$HOME/.android}/debug.keystore}
if [[ ! -f "$key" && -z "${LUNAXY_DEBUG_KEYSTORE:-}" && -f "$HOME/.config/.android/debug.keystore" ]]; then
    key="$HOME/.config/.android/debug.keystore"
fi
debug="$root/app/build/outputs/apk/debug/app-debug.apk"
out=${2:-$(mktemp -d)}
mkdir -p "$out"
out=$(cd "$out" && pwd)
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
if [[ "$("${adb[@]}" shell getprop sys.boot_completed | tr -d '\r')" != 1 ]]; then
    echo "The emulator is not fully booted." >&2; exit 2
fi
hw=$("${adb[@]}" shell getprop ro.hardware | tr -d '\r')
[[ "$hw" == ranchu || "$hw" == goldfish ]] || { echo "Unexpected test device." >&2; exit 2; }
if "${adb[@]}" shell pm path com.xingyu.music | grep -q '^package:'; then
    echo "Refusing to overwrite an existing Lunaxy installation; use a fresh emulator." >&2; exit 2
fi
classes="$root/app/build/intermediates/javac/debug/compileDebugJavaWithJavac/classes"
[[ -f "$debug" ]] || { echo "Missing debug APK: $debug" >&2; exit 2; }
[[ -d "$classes" ]] || { echo "Missing debug Java classes: $classes" >&2; exit 2; }
[[ -f "$key" ]] || { echo "Missing Gradle debug keystore: $key" >&2; exit 2; }
"$JAVA_HOME/bin/jar" cf "$work/app.jar" -C "$classes" .
build_runner() {
    local pkg=$1 class=$2 source=$3 dir="$work/$1"
    mkdir -p "$dir/classes" "$dir/dex"
    "$JAVA_HOME/bin/javac" --release 17 -encoding UTF-8 -cp "$jar:$work/app.jar" -d "$dir/classes" "$source"
    "$JAVA_HOME/bin/jar" cf "$dir/test.jar" -C "$dir/classes" .
    "$bt/d8" --min-api 26 --lib "$jar" --classpath "$work/app.jar" --output "$dir/dex" "$dir/test.jar"
    cat > "$dir/AndroidManifest.xml" <<XML
<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="$pkg" android:versionCode="1" android:versionName="1">
    <uses-sdk android:minSdkVersion="26" android:targetSdkVersion="36"/>
    <application android:hasCode="true" android:label="Lunaxy test"/>
    <instrumentation android:name="$class" android:targetPackage="com.xingyu.music" android:functionalTest="true"/>
</manifest>
XML
    "$bt/aapt2" link -I "$jar" --manifest "$dir/AndroidManifest.xml" -o "$dir/raw.apk"
    zip -j -q "$dir/raw.apk" "$dir/dex/classes.dex"
    "$bt/zipalign" -f 4 "$dir/raw.apk" "$dir/aligned.apk"
    "$bt/apksigner" sign --ks "$key" --ks-key-alias androiddebugkey --ks-pass pass:android --key-pass pass:android --out "$dir/test.apk" "$dir/aligned.apk"
}
pkg=com.xingyu.music.playeractionsqa
class=com.xingyu.music.qa.NowPlayingActionsInstrumentation
build_runner "$pkg" "$class" "$root/tests/android/NowPlayingActionsInstrumentation.java"
"${adb[@]}" install --no-incremental -t "$debug"
"${adb[@]}" install --no-incremental -t "$work/$pkg/test.apk"
timeout -k 3s 10s "${adb[@]}" shell svc wifi disable || true
timeout -k 3s 10s "${adb[@]}" shell svc data disable || true
overall=0
for mode in dark light narrow; do
    echo "Starting Android menu QA: $mode"
    "${adb[@]}" shell am force-stop com.xingyu.music
    "${adb[@]}" shell pm clear com.xingyu.music
    "${adb[@]}" shell pm grant com.xingyu.music android.permission.POST_NOTIFICATIONS || true
    "${adb[@]}" shell wm density 320
    if [[ "$mode" == narrow ]]; then
        "${adb[@]}" shell wm size 640x1440
        "${adb[@]}" shell settings put system font_scale 1.0
    else
        "${adb[@]}" shell wm size 780x1688
        "${adb[@]}" shell settings put system font_scale 1.0
    fi
    mkdir -p "$out/$mode"
    set +e
    timeout -k 6s 110s "${adb[@]}" shell am instrument -w -r -e mode "$mode" "$pkg/$class" 2>&1 |
        tee "$out/$mode/instrumentation.log"
    code=${PIPESTATUS[0]}
    set -e
    if [[ "$code" != 0 ]] ||
            ! grep -Fq "PLAYING_ACTIONS_PASS mode=$mode" "$out/$mode/instrumentation.log" ||
            ! grep -Fq 'INSTRUMENTATION_CODE: -1' "$out/$mode/instrumentation.log"; then
        overall=1
    fi
    for shot in 01-normal.png 02-immersive.png 03-offline.png 04-clear-queue-toast.png failure.png; do
        if "${adb[@]}" shell run-as com.xingyu.music test -f "files/$shot"; then
            "${adb[@]}" exec-out run-as com.xingyu.music cat "files/$shot" > "$out/$mode/$shot"
        elif [[ "$shot" != failure.png ]]; then
            overall=1
        fi
    done
done
exit "$overall"

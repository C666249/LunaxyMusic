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
if [[ "${LUNAXY_V181_SONG_MENU:-0}" == 1 ]]; then
    pkg=com.xingyu.music.songmenuqa
    class=com.xingyu.music.qa.V181SongMenuInstrumentation
    build_runner "$pkg" "$class" "$root/tests/android/V181SongMenuInstrumentation.java"
    "${adb[@]}" install --no-incremental -t "$debug"
    "${adb[@]}" install --no-incremental -r -t "$work/$pkg/test.apk"
    "${adb[@]}" shell pm grant com.xingyu.music android.permission.POST_NOTIFICATIONS || true
    for mode in normal reduced; do
        mkdir -p "$out/$mode"
        reduced=0
        if [[ "$mode" == reduced ]]; then
            reduced=1
            "${adb[@]}" shell am force-stop com.xingyu.music
            "${adb[@]}" shell pm clear com.xingyu.music
            "${adb[@]}" shell wm size 640x1280
            "${adb[@]}" shell wm density 320
        fi
        timeout 260 "${adb[@]}" shell am instrument -w -r -e isolated_emulator 1 -e reduced_motion "$reduced" "$pkg/$class" | tee "$out/$mode/run.log"
        for shot in v181-list-menu.png v181-current-menu.png v181-generic-menu.png v181-failure.png; do
            "${adb[@]}" exec-out run-as com.xingyu.music cat "files/$shot" > "$out/$mode/$shot" || true
            file "$out/$mode/$shot" | grep -q 'PNG image' || rm -f "$out/$mode/$shot"
        done
        grep -F 'song_menu=REAL_ANDROID_PLAYLIST_ROW_QUICK_ACTIONS_GLASS_SCOPE_PERSISTENCE_AND_BACK' "$out/$mode/run.log"
        grep -F 'INSTRUMENTATION_CODE: -1' "$out/$mode/run.log"
    done
    exit 0
fi
if [[ "${LUNAXY_MIST_IMPORT:-0}" == 1 ]]; then
    pkg=com.xingyu.music.mistimportqa
    class=com.xingyu.music.qa.PlaylistImportMistInstrumentation
    build_runner "$pkg" "$class" "$root/tests/android/PlaylistImportMistInstrumentation.java"
    "${adb[@]}" install --no-incremental -t "$debug"
    "${adb[@]}" install --no-incremental -r -t "$work/$pkg/test.apk"
    "${adb[@]}" shell pm grant com.xingyu.music android.permission.POST_NOTIFICATIONS || true
    timeout 150 "${adb[@]}" shell am instrument -w -r -e isolated_emulator 1 "$pkg/$class" 2>&1 | tee "$out/mist-import.log"
    grep -F 'mist_import=SHARED_UPDATER_PRESET_AND_REAL_FILE_PREVIEW_CANCEL_FAILURE_SELECTION_PERSISTENCE' "$out/mist-import.log"
    grep -F 'INSTRUMENTATION_CODE: -1' "$out/mist-import.log"
    for shot in mist-import-preview.png mist-import-outcome.png; do
        "${adb[@]}" exec-out run-as com.xingyu.music cat "files/$shot" > "$out/$shot"
        test -s "$out/$shot"
    done
    exit 0
fi
if [[ "${LUNAXY_MINI_PROGRESS:-0}" == 1 ]]; then
    pkg=com.xingyu.music.miniresolverqa
    class=com.xingyu.music.qa.MiniResolverStatusInstrumentation
    build_runner "$pkg" "$class" "$root/tests/android/MiniResolverStatusInstrumentation.java"
    "${adb[@]}" install --no-incremental -t "$debug"
    "${adb[@]}" install --no-incremental -r -t "$work/$pkg/test.apk"
    for mode in normal reduced; do
        mkdir -p "$out/$mode"
        "${adb[@]}" shell am force-stop com.xingyu.music
        if [[ "$mode" == reduced ]]; then
            # Only the newly installed disposable emulator app is reset.
            "${adb[@]}" shell pm clear com.xingyu.music
            "${adb[@]}" shell wm size 640x1440
            reduced=1
        else
            "${adb[@]}" shell wm size 780x1680
            reduced=0
        fi
        "${adb[@]}" shell wm density 320
        # This software-GPU geometry capture runs at half speed to retain intermediate
        # rendered frames on shared CI. Production timing is not changed.
        if [[ "$mode" == normal ]]; then
            "${adb[@]}" shell settings put global animator_duration_scale 2
        else
            "${adb[@]}" shell settings put global animator_duration_scale 1
        fi
        "${adb[@]}" shell pm grant com.xingyu.music android.permission.POST_NOTIFICATIONS || true
        if [[ "$mode" == normal && "${LUNAXY_MINI_CAPTURE_VIDEO:-0}" == 1 ]]; then
            "${adb[@]}" shell screenrecord --time-limit 24 --bit-rate 1600000 /sdcard/mini-demo.mp4 > "$out/$mode/capture.log" 2>&1 &
            recorder=$!
        fi
        timeout 112 "${adb[@]}" shell am instrument -w -r -e reduced_motion "$reduced" "$pkg/$class" 2>&1 | tee "$out/$mode/run.log"
        for shot in 01-finding 02-switch 03-verifying 04-check 05-collapsed 06-after-switch 07-failed 08-detail-finding 09-detail-check 10-detail-collapsed; do
            "${adb[@]}" exec-out run-as com.xingyu.music cat "files/mini-resolver-$shot.png" > "$out/$mode/$shot.png" || true
        done
        if [[ "$mode" == normal && -n "${recorder:-}" ]]; then
            wait "$recorder" || true
            "${adb[@]}" pull /sdcard/mini-demo.mp4 "$out/$mode/demo.mp4" >> "$out/$mode/capture.log" 2>&1 || true
        fi
        grep -F 'mini_progress=REAL_PLAYER_ADVANCE_AND_VERIFIED_REJECTION' "$out/$mode/run.log"
        grep -F 'mini_switch=CANCELLED_OBSOLETE_CALLBACK_AND_CURRENT_GENERATION_ONLY' "$out/$mode/run.log"
        grep -F 'mini_geometry=TITLE_COVER_PLAY_QUEUE_FIXED' "$out/$mode/run.log"
        grep -F 'mini_status_anchor=TOP_RIGHT_10DP_GAP' "$out/$mode/run.log"
        grep -F 'mini_success_anchor=TOP_CENTER_10DP_GAP' "$out/$mode/run.log"
        grep -F 'detail_resolver=HEADER_CENTER_NATIVE_SUCCESS_AUTO_HIDE' "$out/$mode/run.log"
        if [[ "$mode" == normal ]]; then
            grep -F 'controls_hero=BOTH_DIRECTIONS_SINGLE_OWNER' "$out/$mode/run.log"
            grep -F 'capsule_hero=SAME_LIVE_VIEW_AND_GLASS_INTERMEDIATE_FRAMES' "$out/$mode/run.log"
        else
            grep -F 'controls_hero=REDUCED_DIRECT' "$out/$mode/run.log"
            grep -F 'capsule_hero=SAME_LIVE_VIEW_AND_GLASS_REDUCED' "$out/$mode/run.log"
        fi
        grep -F 'mini_glass=SHARED_MINI_PLAYER_PROFILE' "$out/$mode/run.log"
        grep -F 'INSTRUMENTATION_CODE: -1' "$out/$mode/run.log"
        for shot in 01-finding 02-switch 03-verifying 04-check 05-collapsed 06-after-switch 07-failed 08-detail-finding 09-detail-check 10-detail-collapsed; do
            test -s "$out/$mode/$shot.png"
        done
    done
    exit 0
fi
if [[ "${LUNAXY_PLAYBACK_EVIDENCE:-0}" == 1 ]]; then
    pkg=com.xingyu.music.playevidence
    class=com.xingyu.music.qa.PlaybackEvidenceInstrumentation
    build_runner "$pkg" "$class" "$root/tests/android/PlaybackEvidenceInstrumentation.java"
    "${adb[@]}" install -t "$debug"
    "${adb[@]}" install --no-incremental -r -t "$work/$pkg/test.apk"
    "${adb[@]}" shell pm grant com.xingyu.music android.permission.POST_NOTIFICATIONS || true
    # No synthetic track before the first live slot. Android and host
    # independently verify the fixed count and fresh persistent stores.
    count=50
    python3 "$root/tests/android/playback_gate.py" --manifest "$out"
    # Each gate extends the *same* cohort. The next gate must never replace,
    # retry or skip a failure. Process boundaries only discard late callbacks:
    # preferences, provider cooldowns and route learning are not reset.
    errors=0
    score_status=0
    begin=0
    for end in 10 15 20 30 "$count"; do
        for ((i=begin; i<end; i++)); do
            log="$out/playback-$i.log"
            echo "online_attempt slot=$((i+1))/$count"
            if ! timeout -k 5s 10 "${adb[@]}" shell am force-stop com.xingyu.music; then
                echo "HARNESS_ERROR cannot isolate song_index=$i" | tee "$log"
                errors=$((errors+1))
                continue
            fi
            if ! timeout -k 5s 145 "${adb[@]}" shell am instrument -w -r -e song_index "$i" "$pkg/$class" 2>&1 | tee "$log" ||
                ! grep -qF 'INSTRUMENTATION_CODE: -1' "$log" || ! grep -qF 'online_result ' "$log"; then
                echo "HARNESS_ERROR online_harness_error song_index=$i" | tee -a "$log"
                errors=$((errors+1))
            fi
        done
        # Do not terminate the fixed 50-song cohort, even if earlier slots fail.
        python3 "$root/tests/android/playback_gate.py" "$out" "$end" || score_status=$?
        begin=$end
    done
    for ((i=0; i<count; i++)); do
        "${adb[@]}" exec-out run-as com.xingyu.music cat "files/qa-$i.png" > "$out/slot-$((i+1)).png" || true
        file "$out/slot-$((i+1)).png" | grep -q "PNG image" || rm -f "$out/slot-$((i+1)).png"
    done
    # All synthetic controls run after scoring, even after a failed gate.
    timeout -k 5s 10 "${adb[@]}" shell am force-stop com.xingyu.music
    timeout -k 5s 180 "${adb[@]}" shell am instrument -w -r -e song_index "$count" "$pkg/$class" 2>&1 | tee "$out/clock.log"
    grep -F 'offline_control=PLAYING_AND_ADVANCING' "$out/clock.log"
    grep -F 'cache_control=HTTP_GET_READY_AND_ADVANCING' "$out/clock.log"
    grep -F 'webview_clock_control=DEFER_WARM_AND_IGNORE_LATE_RESULT' "$out/clock.log"
    grep -F 'http_policy_control=DENY_SCOPE_AND_PLAY_AUTHORIZED_ALTERNATE' "$out/clock.log"
    grep -F 'switch_control=SKIP_QUEUED_AND_IGNORE_LATE_FAILURE' "$out/clock.log"
    grep -F 'INSTRUMENTATION_CODE: -1' "$out/clock.log"
    (( errors == 0 && score_status == 0 )) || exit 1
    exit 0
fi
queuepkg=com.xingyu.music.queueaccept155
queueclass=com.xingyu.music.validation.Queue154Instrumentation
choicepkg=com.xingyu.music.choiceaccept155
choiceclass=com.xingyu.music.qa.V154ChoiceInstrumentation
if [[ "${LUNAXY_162_AGENT:-0}" == 1 || "${LUNAXY_163_AGENT:-0}" == 1 ]]; then
    "${adb[@]}" install -t "$debug"
    for feature in Loop Queue Taste; do
        pkg="com.xingyu.music.accept162${feature,,}"
        class="com.xingyu.music.qa.V162${feature}Instrumentation"
        source="$root/tests/android/V162${feature}Instrumentation.java"
        build_runner "$pkg" "$class" "$source"
        "${adb[@]}" install --no-incremental -r -t "$work/$pkg/test.apk"
        "${adb[@]}" shell pm clear com.xingyu.music
        "${adb[@]}" shell pm grant com.xingyu.music android.permission.POST_NOTIFICATIONS || true
        if [[ "$feature" == Loop && -n "${AGNES_API_KEY:-}" ]]; then
            printf '%s' "$AGNES_API_KEY" | "${adb[@]}" shell -T run-as com.xingyu.music sh -c "'umask 077; mkdir -p cache && cat > cache/qa-provider'"
            unset AGNES_API_KEY
            timeout 230 "${adb[@]}" shell am instrument -w -r -e isolated_emulator 1 "$pkg/$class" | tee "$out/live.log"
            grep -F 'five online recommendations in exact live and persisted order' "$out/live.log"
            exit 0
            "${adb[@]}" shell pm clear com.xingyu.music
            "${adb[@]}" shell pm grant com.xingyu.music android.permission.POST_NOTIFICATIONS || true
        fi
        set +e
        timeout 230 "${adb[@]}" shell am instrument -w -r -e isolated_emulator 1 -e semantic_planner "${LUNAXY_163_AGENT:-0}" "$pkg/$class" \
            2>&1 | tee "$out/${feature,,}.log"
        status=${PIPESTATUS[0]}
        set -e
        while IFS= read -r shot; do
            shot=${shot%$'\r'}
            [[ "$shot" =~ ^v162-[a-z0-9-]+[.]png$ ]] || continue
            "${adb[@]}" exec-out run-as com.xingyu.music cat "files/$shot" > "$out/$shot"
            test -s "$out/$shot"
        done < <("${adb[@]}" shell run-as com.xingyu.music ls files || true)
        [[ "$status" == 0 ]]
        grep -F 'INSTRUMENTATION_CODE: -1' "$out/${feature,,}.log"
        case "$feature" in
            Loop) grep -F 'verified 30-minute PlaybackService countdown' "$out/loop.log"
                  if [[ "${LUNAXY_163_AGENT:-0}" == 1 ]]; then
                      grep -F 'semantic handset proposal via isolated native call' "$out/loop.log"
                      grep -F 'semantic paraphrase verified without duplicate write' "$out/loop.log"
                  fi ;;
            Queue) grep -F 'PASS 162 queue editor' "$out/queue.log" ;;
            Taste) grep -F 'V162 taste one-shot rerank consumed exactly once' "$out/taste.log"
                   grep -F 'V162 taste scope edit, mute and deletion verified' "$out/taste.log" ;;
        esac
        if grep -Eq 'INSTRUMENTATION_FAILED|shortMsg=Process crashed' "$out/${feature,,}.log"; then
            exit 1
        fi
    done
    exit 0
fi
if [[ "${LUNAXY_161_REPORTED:-0}" == 1 ]]; then
    build_runner "$choicepkg" "$choiceclass" "$root/tests/android/V154ChoiceInstrumentation.java"
    "${adb[@]}" install -t "$debug"
    "${adb[@]}" install --no-incremental -r -t "$work/$choicepkg/test.apk"
    "${adb[@]}" shell pm grant com.xingyu.music android.permission.POST_NOTIFICATIONS || true
    timeout 240 "${adb[@]}" shell am instrument -w -r -e isolated_emulator 1 -e v161_reported 1 "$choicepkg/$choiceclass" 2>&1 | tee "$out/choice.log"
    grep -F 'INSTRUMENTATION_CODE: -1' "$out/choice.log"
    grep -F 'reported queue wording places exact song third' "$out/choice.log"
    grep -F 'reported choice writes exact existing list' "$out/choice.log"
    for shot in v161-queue-offset v161-playlist-picker v161-playlist-done; do
        "${adb[@]}" exec-out run-as com.xingyu.music cat "files/$shot.png" > "$out/$shot.png"
        test -s "$out/$shot.png"
    done
    exit 0
fi
if [[ "${LUNAXY_160_RECOMMEND:-0}" == 1 ]]; then
    build_runner "$choicepkg" "$choiceclass" "$root/tests/android/V154ChoiceInstrumentation.java"
    "${adb[@]}" install -t "$debug"
    "${adb[@]}" install --no-incremental -r -t "$work/$choicepkg/test.apk"
    "${adb[@]}" shell pm grant com.xingyu.music android.permission.POST_NOTIFICATIONS || true
    timeout 180 "${adb[@]}" shell am instrument -w -r -e isolated_emulator 1 -e v160_recommend 1 "$choicepkg/$choiceclass" 2>&1 | tee "$out/choice.log"
    grep -F 'INSTRUMENTATION_CODE: -1' "$out/choice.log"
    grep -F 'five fixture tracks render without asking for write permission' "$out/choice.log"
    grep -F 'recommendation did not alter playback or library' "$out/choice.log"
    "${adb[@]}" exec-out run-as com.xingyu.music cat files/v160-rnb-after-analysis.png > "$out/recommendation.png"
    test -s "$out/recommendation.png"
    exit 0
fi
build_runner "$queuepkg" "$queueclass" "$root/tests/android154/Queue154Instrumentation.java"
build_runner "$choicepkg" "$choiceclass" "$root/tests/android/V154ChoiceInstrumentation.java"
"${adb[@]}" install -t "$debug"
"${adb[@]}" install --no-incremental -r -t "$work/$queuepkg/test.apk"
"${adb[@]}" install --no-incremental -r -t "$work/$choicepkg/test.apk"
"${adb[@]}" shell pm grant com.xingyu.music android.permission.POST_NOTIFICATIONS || true
timeout 300 "${adb[@]}" shell am instrument -w -r "$queuepkg/$queueclass" 2>&1 | tee "$out/queue.log" || true
# Only reset data belonging to the debug target just created by this script above.
"${adb[@]}" shell pm clear com.xingyu.music
"${adb[@]}" shell pm grant com.xingyu.music android.permission.POST_NOTIFICATIONS || true
timeout 300 "${adb[@]}" shell am instrument -w -r -e isolated_emulator 1 -e v155_motion "${LUNAXY_CHOICE_MOTION:-0}" -e v155_choices "${LUNAXY_UNIFIED_CHOICES:-0}" -e v156_language "${LUNAXY_156_LANGUAGE:-0}" -e v157_short_queue "${LUNAXY_157_SHORT_QUEUE:-0}" -e v158_playlist "${LUNAXY_158_PLAYLIST:-0}" "$choicepkg/$choiceclass" 2>&1 | tee "$out/choice.log" || true
for frame in idle selected; do
    "${adb[@]}" exec-out run-as com.xingyu.music cat "files/v154-choice-$frame.png" > "$out/choice-$frame.png" || true
done
grep -F 'PASS native Android queue' "$out/queue.log"
grep -F 'INSTRUMENTATION_CODE: -1' "$out/choice.log"

if [[ "${LUNAXY_CHOICE_MOTION:-0}" == 1 ]]; then
    grep -F 'Android draws intermediate clip geometry' "$out/choice.log"
    grep -F 'reverse drawer completes and detaches outgoing view' "$out/choice.log"
fi

if [[ "${LUNAXY_UNIFIED_CHOICES:-0}" == 1 ]]; then
    grep -F 'playlist choice resumed the original write exactly once in tap order' "$out/choice.log"
    grep -F 'explicit independent timer continued after confirmed queue placement' "$out/choice.log"
    for fixture in playlist placement; do
        "${adb[@]}" exec-out run-as com.xingyu.music cat "files/v155-choice-$fixture.png" > "$out/choice-$fixture.png" || true
    done
fi


if [[ "${LUNAXY_156_LANGUAGE:-0}" == 1 ]]; then
    grep -F 'actual composer paraphrase changes third upcoming once' "$out/choice.log"
    grep -F 'actual verified multi-goal receipt rendered' "$out/choice.log"
    "${adb[@]}" exec-out run-as com.xingyu.music cat files/v156-task-receipt.png > "$out/task-receipt.png" || true
    grep -F 'zero-tool defensive UI never shows task-complete green' "$out/choice.log"
    grep -F 'two-song panel does not allow confirmation after only one pick' "$out/choice.log"
    grep -F 'exact two-song phrasing reaches the native target picker' "$out/choice.log"
fi


if [[ "${LUNAXY_157_SHORT_QUEUE:-0}" == 1 ]]; then
    grep -F 'short queue renders two actual placement alternatives' "$out/choice.log"
    grep -F 'out-of-range ordinal changes neither queue nor playhead before consent' "$out/choice.log"
    grep -F 'cancelling short queue choice leaves it unchanged' "$out/choice.log"
    grep -F 'short queue selection writes exact approved tail once' "$out/choice.log"
    "${adb[@]}" exec-out run-as com.xingyu.music cat files/v157-short-queue.png > "$out/short-queue.png" || true
fi

if [[ "${LUNAXY_158_PLAYLIST:-0}" == 1 ]]; then
    grep -F 'real chip reaches native picker before any write' "$out/choice.log"
    grep -F 'cancelling themed picker leaves Android library empty' "$out/choice.log"
    grep -F 'fresh Android LibraryStore readback: local theme, one create, one add, exact C then A' "$out/choice.log"
    grep -F 'actual chip finished only with four stored receipts' "$out/choice.log"
    grep -F 'existing exact playlist goal resumes through add and readback with same ID and existing order' "$out/choice.log"
    grep -F 'already present exact song is verified on replay without another write' "$out/choice.log"
    grep -F 'playlist-only task leaves player and queue untouched' "$out/choice.log"
    for frame in pick done; do
        "${adb[@]}" exec-out run-as com.xingyu.music cat "files/v158-playlist-$frame.png" > "$out/playlist-$frame.png"
        test -s "$out/playlist-$frame.png"
    done
fi

if [[ "${LUNAXY_158_PLAYLIST:-0}" == 1 ]]; then
    "${adb[@]}" exec-out run-as com.xingyu.music cat files/v159-playlist-reused.png > "$out/playlist-reused.png"
    test -s "$out/playlist-reused.png"
fi

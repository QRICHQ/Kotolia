#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/.."
case "${1:-}" in
    android)
        sdk=${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Library/Android/sdk}}
        adb="$sdk/platform-tools/adb"
        serial=${ANDROID_SERIAL:-emulator-5554}
        [[ "$serial" == emulator-* ]] || { echo "Select a running emulator via ANDROID_SERIAL" >&2; exit 2; }
        work=$("$adb" -s "$serial" shell mktemp -d /data/local/tmp/kotolia.XXXXXXXX | tr -d '\r')
        [[ "$work" =~ ^/data/local/tmp/kotolia\.[a-zA-Z0-9]+$ ]] || exit 1
        trap '"$adb" -s "$serial" shell rm -r "$work"' EXIT
        "$adb" -s "$serial" push build/android-arm64-v8a/core/kotolia_audio_tests \
            build/jniLibs/arm64-v8a/{libsherpa-onnx-c-api,libonnxruntime,libc++_shared,libllama,libggml,libggml-base,libggml-cpu}.so \
            build/fixtures "$work/"
        "$adb" -s "$serial" shell "cd $work && chmod 755 kotolia_audio_tests && LD_LIBRARY_PATH=$work ./kotolia_audio_tests fixtures"
        ;;
    ios)
        exec xcrun simctl spawn "${SIMULATOR_UDID:-booted}" \
            "$PWD/build/ios-simulator/core/kotolia_audio_tests.app/kotolia_audio_tests" "$PWD/build/fixtures"
        ;;
    *) echo "Usage: $0 android|ios" >&2; exit 2 ;;
esac

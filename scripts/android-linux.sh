#!/usr/bin/env bash
set -euo pipefail

usage() {
    cat <<'EOF'
Usage: bash scripts/android-linux.sh <command> [options]

  setup [--accept-sdk-licenses]  Install SDK Platform 37.0 and Build Tools 36.0.0.
  verify [Gradle options]       Generate test fixtures, run unit tests, compile Android
                                instrumentation tests, and run lint.
  debug-apk [Gradle options]    Build app/build/outputs/apk/debug/app-debug.apk.

Requires Bash, JDK 25, Node.js 24 and Android SDK Command-line Tools (sdkmanager).
ANDROID_HOME defaults to ANDROID_SDK_ROOT or $HOME/Android/Sdk.
Use --accept-sdk-licenses only after reviewing the Android SDK licenses.
EOF
}

case "${1:-}" in
    setup|verify|debug-apk) command_name=$1; shift ;;
    -h|--help) usage; exit 0 ;;
    *) usage >&2; exit 2 ;;
esac

cd -- "$(dirname -- "${BASH_SOURCE[0]}")/.."
export ANDROID_HOME="${ANDROID_HOME:-${ANDROID_SDK_ROOT:-$HOME/Android/Sdk}}"
export ANDROID_SDK_ROOT="$ANDROID_HOME"

case "$command_name" in
    setup)
        if (( $# > 1 )) || { (( $# == 1 )) && [[ $1 != --accept-sdk-licenses ]]; }; then
            usage >&2
            exit 2
        fi
        if (( $# == 0 )) && [[ -f "$ANDROID_HOME/platforms/android-37.0/package.xml" &&
                -f "$ANDROID_HOME/platforms/android-37.0/android.jar" &&
                -f "$ANDROID_HOME/build-tools/36.0.0/package.xml" &&
                -x "$ANDROID_HOME/build-tools/36.0.0/aapt2" ]]; then
            printf 'Android SDK Platform 37.0 and Build Tools 36.0.0 are installed in %s.\n' "$ANDROID_HOME"
            exit 0
        fi
        sdkmanager="$ANDROID_HOME/cmdline-tools/latest/bin/sdkmanager"
        if [[ ! -x "$sdkmanager" ]]; then
            if ! sdkmanager="$(command -v sdkmanager)"; then
                printf 'Install Android SDK Command-line Tools under %s/cmdline-tools/latest or add sdkmanager to PATH.\n' "$ANDROID_HOME" >&2
                exit 1
            fi
        fi
        if (( $# == 1 )); then
            # sdkmanager may close the pipe while yes is still writing.
            (set +o pipefail; yes | "$sdkmanager" --sdk_root="$ANDROID_HOME" --licenses)
        fi
        "$sdkmanager" --sdk_root="$ANDROID_HOME" 'platforms;android-37.0' 'build-tools;36.0.0'
        ;;
    verify)
        mkdir -p tools/bilibili-export/samples
        node tools/bilibili-export/test/generate-sample.cjs
        ./gradlew :app:testDebugUnitTest :app:compileDebugAndroidTestKotlin :app:lintDebug --console=plain "$@"
        ;;
    debug-apk)
        ./gradlew :app:assembleDebug --console=plain "$@"
        ;;
esac

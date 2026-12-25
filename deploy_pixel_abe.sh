#!/usr/bin/env bash
# Build Pixel ABE APK, stamp version.json, configure ADB reverse if attached, and launch OTA server (port 8081)
set -e
cd "$(dirname "$0")"

SERVE_ONLY=false
CHANGELOG="Pixel ABE update"
for arg in "$@"; do
    if [ "$arg" = "--serve-only" ] || [ "$arg" = "-s" ]; then
        SERVE_ONLY=true
    else
        CHANGELOG="$arg"
    fi
done

mkdir -p dist

if [ "$SERVE_ONLY" = false ]; then
    BUILD_TS=$(date +%s)
    BUILD_DATE=$(date "+%Y-%m-%d %H:%M:%S")
    echo "=========================================="
    echo "Building Pixel ABE (timestamp=${BUILD_TS})..."
    echo "=========================================="
    ./gradlew assembleDebug -PpixelAbeBuildTs="${BUILD_TS}"

    cp app/build/outputs/apk/debug/app-debug.apk dist/pixelabe-debug.apk
    cat <<EOF > dist/version.json
{
  "version": "0.1.1-ota",
  "build_timestamp": ${BUILD_TS},
  "build_date": "${BUILD_DATE}",
  "apk_filename": "pixelabe-debug.apk",
  "changelog": "${CHANGELOG}"
}
EOF
    ls -lh dist/pixelabe-debug.apk dist/version.json
fi

if command -v adb >/dev/null 2>&1; then
    DEV_COUNT=$(adb devices 2>/dev/null | grep -v "List of devices" | grep "device$" | wc -l || echo 0)
    if [ "$DEV_COUNT" -gt 0 ]; then
        adb reverse tcp:8081 tcp:8081 2>/dev/null || true
        echo "ADB reverse active: phone 127.0.0.1:8081 -> PC :8081"
    fi
fi

exec python3 server/ota_server.py --port 8081

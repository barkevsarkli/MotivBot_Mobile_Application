#!/usr/bin/env bash
# Wakes the MotivBot pipeline on Hugging Face Spaces, builds the iOS app,
# and launches it in the iOS Simulator.
#
# Usage:
#   ./run_ios.sh                        # default simulator: iPhone 17
#   SIMULATOR="iPhone 16 Pro" ./run_ios.sh
#   UPLOADS=0 ./run_ios.sh              # do not send results to the study sheet
set -euo pipefail

ROOT="$(cd "$(dirname "$0")" && pwd)"
SIMULATOR="${SIMULATOR:-iPhone 17}"
SPACE_URL="https://flightmaestro-motivbot-pipeline.hf.space"
DERIVED_DATA="$ROOT/.build/DerivedData"
mkdir -p "$ROOT/.build"

# 1. Wake the Space in the background; a sleeping Space answers 503 for up to a minute.
curl -s -o /dev/null -m 90 "$SPACE_URL/gradio_api/info" &

# 2. Simulator
SIM_ID="$(xcrun simctl list devices available -j | python3 -c '
import json, sys
name = sys.argv[1]
for runtime, devices in json.load(sys.stdin)["devices"].items():
    for d in devices:
        if d["name"] == name and "iOS" in runtime:
            print(d["udid"]); sys.exit()
' "$SIMULATOR")"
if [[ -z "$SIM_ID" ]]; then
    echo "No available simulator named \"$SIMULATOR\"" >&2
    exit 1
fi
echo "Booting $SIMULATOR ($SIM_ID)"
xcrun simctl boot "$SIM_ID" 2>/dev/null || true
open -a Simulator

# 3. Study sheet: use the Android app's URL and token (docs/google-sheets.md). The file is ignored by git.
LOCAL_PROPERTIES="$ROOT/MotivBot_final/local.properties"
LOCAL_CONFIG="$ROOT/MotivBot.local.xcconfig"
if [[ ! -f "$LOCAL_CONFIG" && -f "$LOCAL_PROPERTIES" ]]; then
    # "//" starts a comment in an xcconfig file, so the URL is written as https:/$()/...
    (umask 077; sed -n -E '/^MOTIVBOT_RESULTS_(URL|TOKEN)=/{ s/=/ = /; s|://|:/$()/|; p; }' "$LOCAL_PROPERTIES" > "$LOCAL_CONFIG")
fi
UPLOAD_SETTINGS=()
if [[ "${UPLOADS:-1}" == "0" ]]; then
    UPLOAD_SETTINGS=(MOTIVBOT_RESULTS_URL=)
fi

# 4. Build
echo "Building MotivBot..."
xcodebuild -project "$ROOT/MotivBot.xcodeproj" -scheme MotivBot -configuration Debug \
    -destination "id=$SIM_ID" -derivedDataPath "$DERIVED_DATA" ${UPLOAD_SETTINGS[@]+"${UPLOAD_SETTINGS[@]}"} build -quiet

APP="$DERIVED_DATA/Build/Products/Debug-iphonesimulator/MotivBot.app"
BUNDLE_ID="$(/usr/libexec/PlistBuddy -c 'Print CFBundleIdentifier' "$APP/Info.plist")"

# 5. Install and launch
xcrun simctl install "$SIM_ID" "$APP"
xcrun simctl launch --terminate-running-process "$SIM_ID" "$BUNDLE_ID"

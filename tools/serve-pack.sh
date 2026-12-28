#!/bin/sh
# Offers a data pack on this computer to phones connected through adb, to try it before publishing it.
# The app must be built with -Pnavora.packUrl=http://127.0.0.1:8080/ (see docs/phase-3-data-pack.md).
# Usage: tools/serve-pack.sh [PACK_FOLDER]
# Then tap "Get the Kenya map" in the app. Stop with Ctrl-C once the phone says it has the latest version.
set -eu

PORT=8080
root=$(cd "$(dirname "$0")/.." && pwd)
pack=${1:-$root/tools/datapack/build/pack}

for file in manifest.json map.pmtiles roads.db.gz; do
    if [ ! -f "$pack/$file" ]; then
        echo "No $file in $pack. See \"Building a pack\" in docs/phase-3-data-pack.md." >&2
        exit 1
    fi
done

adb=$(command -v adb || true)
[ -n "$adb" ] || adb="${ANDROID_HOME:-$HOME/Library/Android/sdk}/platform-tools/adb"
if [ ! -x "$adb" ]; then
    echo "adb was not found. Set ANDROID_HOME to the Android SDK folder." >&2
    exit 1
fi

phones=$("$adb" devices | awk 'NR > 1 && $2 == "device" { print $1 }')
if [ -z "$phones" ]; then
    echo "No phone is connected. Plug it in, or pair it with wireless debugging, and allow debugging on it." >&2
    exit 1
fi
if lsof -nP -iTCP:$PORT -sTCP:LISTEN >/dev/null 2>&1; then
    echo "Port $PORT is already in use on this computer. Is this script already running?" >&2
    exit 1
fi

for phone in $phones; do
    "$adb" -s "$phone" reverse tcp:$PORT tcp:$PORT >/dev/null
    echo "Ready on $phone"
done
echo "Now tap \"Get the Kenya map\" in the app. Keep the phone connected until it finishes."

# Only this computer, and phones connected to it through adb, can reach the server.
cd "$pack"
exec python3 -m http.server $PORT --bind 127.0.0.1

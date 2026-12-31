#!/bin/bash
# Uses the shrunk app in the running emulator, in German. The unit and UI tests only cover the debug build.
#   android/scripts/smoke-test.sh <release.apk> <minified.apk> <folder for screenshots>
# The minified build is the release build for the backend at http://localhost:3000 (sign-up open).
set -euo pipefail
release=$1 minified=$2 out=$3 api=http://127.0.0.1:3000/api
mkdir -p "$out"

dump() { adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 && adb shell cat /sdcard/ui.xml; }

show() { # <name> <text that must be visible>
  for _ in $(seq 1 15); do
    sleep 2
    if dump | grep "$2" > /dev/null; then
      adb exec-out screencap -p > "$out/$1.png"
      return
    fi
  done
  adb exec-out screencap -p > "$out/$1-failed.png"
  adb logcat -d -t 300 '*:E'
  echo "::error::\"$2\" did not appear"
  exit 1
}

tap() { # <text>
  local center
  center=$(dump | tr '>' '\n' | grep "text=\"$1\"" | tail -1 |
    sed -E 's/.*bounds="\[([0-9]+),([0-9]+)\]\[([0-9]+),([0-9]+)\]".*/\1 \2 \3 \4/' | awk '{ print int(($1+$3)/2), int(($2+$4)/2) }')
  [ -n "$center" ] || { echo "::error::\"$1\" not found"; exit 1; }
  # shellcheck disable=SC2086 # two numbers
  adb shell input tap $center
  sleep 1
}

start() { adb shell am start -W -n "$1/cx.hein.wishlist.MainActivity"; }
open() { adb shell am start -W -a android.intent.action.VIEW -d "whateverwishlist://$2" "$1"; }
install() { adb install -r "$2"; adb shell cmd locale set-app-locales "$1" --locales de-DE; }

post() { # <path> <json> [token]
  curl -fsS -H 'Content-Type: application/json' ${3:+-H "Authorization: Bearer $3"} -d "$2" "$api$1"
}

adb logcat -c

app=cx.hein.wishlist.minified
email="smoke-$(date +%s)@example.com" password=smoke-test-password
token=$(post /auth/register "{\"email\":\"$email\",\"password\":\"$password\",\"displayName\":\"Smoke\"}" | jq -r .token)
list=$(post /wishlists '{"title":"Geburtstag","isPublic":true}' "$token")
post "/wishlists/$(jq -r .id <<< "$list")/items" '{"title":"Leselampe","price":24.9,"currency":"EUR"}' "$token" > /dev/null

install $app "$minified"
start $app
show minified-login "Eine Liste für all deine Wünsche"
open $app status
show minified-status "text=\"$(curl -fsS $api/health | jq -r .version)\""
adb shell am force-stop $app
start $app
show minified-start "Passwort"
tap "E-Mail"
adb shell input text "$email"
tap "Passwort"
adb shell input text "$password"
# The keyboard covers the button; Back closes it.
sleep 1
if adb shell dumpsys input_method | grep "mInputShown=true" > /dev/null; then adb shell input keyevent BACK; sleep 1; fi
tap "Anmelden"
show minified-lists "Geburtstag"
# The session survives a restart.
adb shell am force-stop $app
start $app
show minified-restarted "Geburtstag"
open $app "s/$(jq -r .shareToken <<< "$list")"
show minified-list "Leselampe"
adb uninstall $app

# The APK people download. Its server only answers requests from Germany, so just the app itself is checked.
app=cx.hein.wishlist
install $app "$release"
start $app
show release-login "Eine Liste für all deine Wünsche"
open $app status
show release-status "App-Version"
adb uninstall $app

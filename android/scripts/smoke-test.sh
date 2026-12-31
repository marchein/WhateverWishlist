#!/bin/bash
# Starts the finished (minified) APK in the running emulator in German and opens two screens:
#   android/scripts/smoke-test.sh WhateverWishlist.apk <folder for screenshots>
set -euo pipefail
apk=$1 out=$2 app=cx.hein.wishlist
mkdir -p "$out"

show() { # <name> <text that must be visible>
  for _ in $(seq 1 15); do
    sleep 2
    adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1 || continue
    if adb shell cat /sdcard/ui.xml | grep -q "$2"; then
      adb exec-out screencap -p > "$out/$1.png"
      return
    fi
  done
  adb exec-out screencap -p > "$out/$1-failed.png"
  adb logcat -d -t 300 '*:E'
  echo "::error::\"$2\" did not appear"
  exit 1
}

adb logcat -c
adb install -r "$apk"
adb shell cmd locale set-app-locales $app --locales de-DE
adb shell am start -W -n $app/.MainActivity
show release-login "Eine Liste für all deine Wünsche"
adb shell am start -W -a android.intent.action.VIEW -d whateverwishlist://status $app
show release-status "App-Version"
adb uninstall $app

#!/bin/bash
# Install the newest APK built by this repo on an Android device plugged in over
# USB (macOS). Uses an APK or artifact zip in ~/Downloads, else one on the device.
# The full output is left on the clipboard.
OUT=$(mktemp -d)
say() { echo; echo "== $*"; }

main() {
  say "Looking for adb"
  A=$(command -v adb)
  for c in ~/Library/Android/sdk/platform-tools/adb \
           /Applications/Unity/Hub/Editor/*/PlaybackEngines/AndroidPlayer/SDK/platform-tools/adb; do
    [ -z "$A" ] && [ -x "$c" ] && A=$c
  done
  if [ -z "$A" ]; then
    echo "not installed - downloading Google's platform tools (about 10 MB)"
    curl -fL# https://dl.google.com/android/repository/platform-tools-latest-darwin.zip -o "$OUT/pt.zip" \
      && unzip -qo "$OUT/pt.zip" -d "$OUT" || { say "FAILED: could not download adb"; return 1; }
    A=$OUT/platform-tools/adb
  fi
  echo "$A"

  say "Looking for the device (up to 60 seconds)"
  "$A" start-server </dev/null
  # Real devices only: an Android emulator open on this Mac shows up here too.
  for i in $(seq 30); do
    LIST=$("$A" devices </dev/null | tr -d '\r' | awk 'NR>1 && NF>=2 && $1 !~ /^(emulator-|localhost:|127\.0\.0\.1:)/ {print $1, $2}')
    SERIAL=$(echo "$LIST" | awk '$2=="device" {print $1; exit}')
    [ -n "$SERIAL" ] && [ "$("$A" -s "$SERIAL" shell getprop ro.kernel.qemu </dev/null | tr -d '\r')" = 1 ] && SERIAL=
    [ -n "$SERIAL" ] && break
    case $LIST in
      *unauthorized*) echo "  look at the device's screen and tap ALLOW" ;;
      "")             echo "  not seen yet - check the cable and that USB debugging is on" ;;
      *)              echo "  $LIST" ;;
    esac
    sleep 2
  done
  if [ -z "$SERIAL" ]; then
    say "FAILED: no real device found. adb sees:"
    "$A" devices -l </dev/null
    echo "USB devices on this Mac:"
    ioreg -p IOUSB -w0 2>/dev/null | grep -o '+-o [^@]*' | sed 's/+-o /  /' | sort -u
    return 1
  fi
  export ANDROID_SERIAL=$SERIAL  # every adb command below goes to this one
  echo "found: $("$A" shell getprop ro.product.model </dev/null | tr -d '\r'), Android $("$A" shell getprop ro.build.version.release </dev/null | tr -d '\r')"
  echo "already installed: $("$A" shell pm list packages </dev/null | tr -d '\r' | grep rexauto || echo none)"

  echo "version on it: $(version)"

  say "Looking for the APK"
  shopt -s nullglob
  # Newest download wins, whether the browser kept the zip or unpacked it.
  APKS=(~/Downloads/bigs2-android-apk*.zip ~/Downloads/bigs2-android*.apk ~/Downloads/bigs2-android-apk*/*.apk)
  if [ ${#APKS[@]} -gt 0 ]; then
    F=$(ls -t "${APKS[@]}" | head -1)
    case $F in
      *.zip) echo "$F"; unzip -qo "$F" -d "$OUT/apk"; F=$(ls "$OUT"/apk/*.apk | head -1) ;;
    esac
    echo "$F ($(($(wc -c < "$F") / 1048576)) MB)"
    say "Installing - look at the device in case it asks"
    "$A" install -r "$F" </dev/null
  else
    P=$("$A" shell "find /sdcard/ /storage/ -name 'bigs2-android*.apk' 2>/dev/null | head -1" </dev/null | tr -d '\r')
    if [ -z "$P" ]; then
      say "FAILED: no bigs2 APK in this Mac's Downloads or on the device"
      return 1
    fi
    echo "on the device: $P"
    "$A" shell "ls -l '$P'" </dev/null
    say "Installing - look at the device in case it asks"
    "$A" shell "cp '$P' /data/local/tmp/b2.apk && pm install -r /data/local/tmp/b2.apk; rm -f /data/local/tmp/b2.apk" </dev/null
  fi
  say "Version on the device now: $(version)"
}

version() { "$A" shell dumpsys package com.rexauto.port.bigs2 </dev/null | tr -d '\r' | sed -n 's/^ *versionName=//p' | head -1; }

main 2>&1 | tee "$OUT/log.txt"
command -v pbcopy >/dev/null && pbcopy < "$OUT/log.txt"
say "Finished. This output is on the clipboard."

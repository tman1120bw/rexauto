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
  for i in $(seq 30); do
    STATE=$("$A" devices </dev/null | awk 'NR>1 && $2 {print $2; exit}')
    [ "$STATE" = device ] && break
    case $STATE in
      unauthorized) echo "  look at the device's screen and tap ALLOW" ;;
      "")           echo "  not seen yet - check the cable" ;;
      *)            echo "  $STATE" ;;
    esac
    sleep 2
  done
  [ "$STATE" = device ] || { say "FAILED: no usable device (state: ${STATE:-none})"; return 1; }
  echo "found: $("$A" shell getprop ro.product.model </dev/null | tr -d '\r'), Android $("$A" shell getprop ro.build.version.release </dev/null | tr -d '\r')"
  echo "already installed: $("$A" shell pm list packages </dev/null | tr -d '\r' | grep rexauto || echo none)"

  say "Looking for the APK"
  shopt -s nullglob
  ZIPS=(~/Downloads/bigs2-android-apk*.zip)
  [ ${#ZIPS[@]} -gt 0 ] && unzip -qo "$(ls -t "${ZIPS[@]}" | head -1)" -d "$OUT/apk"
  APKS=("$OUT"/apk/*.apk ~/Downloads/bigs2-android*.apk ~/Downloads/bigs2-android-apk*/*.apk)
  if [ ${#APKS[@]} -gt 0 ]; then
    F=${APKS[0]}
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
}

main 2>&1 | tee "$OUT/log.txt"
command -v pbcopy >/dev/null && pbcopy < "$OUT/log.txt"
say "Finished. This output is on the clipboard."

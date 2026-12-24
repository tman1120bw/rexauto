#!/bin/bash
# Read the last crash and the performance report of the Bigs 2 app on a device
# plugged in over USB (macOS). Works whether or not the game is running, and changes
# nothing on the device. The output is left on the clipboard.
PKG=com.rexauto.port.bigs2
OUT=$(mktemp -d)
main() {
  A=$(command -v adb)
  for c in ~/Library/Android/sdk/platform-tools/adb \
           /Applications/Unity/Hub/Editor/*/PlaybackEngines/AndroidPlayer/SDK/platform-tools/adb \
           "${TMPDIR:-/tmp}"/tmp.*/platform-tools/adb; do
    [ -z "$A" ] && [ -x "$c" ] && A=$c
  done
  if [ -z "$A" ]; then
    echo "downloading adb..."
    curl -fL# https://dl.google.com/android/repository/platform-tools-latest-darwin.zip -o "$OUT/pt.zip" \
      && unzip -qo "$OUT/pt.zip" -d "$OUT" || { echo "FAILED: could not download adb"; return 1; }
    A=$OUT/platform-tools/adb
  fi
  "$A" start-server </dev/null >/dev/null 2>&1
  for i in $(seq 15); do
    LIST=$("$A" devices </dev/null | tr -d '\r' | awk 'NR>1 && NF>=2 && $1 !~ /^(emulator-|localhost:|127\.)/')
    S=$(echo "$LIST" | awk '$2=="device" {print $1; exit}')
    [ -n "$S" ] && break
    echo "  waiting for the device - check the cable, and tap ALLOW on its screen if it asks"
    sleep 2
  done
  [ -z "$S" ] && { echo "FAILED: no device found"; "$A" devices </dev/null; return 1; }
  export ANDROID_SERIAL=$S
  sh_() { "$A" shell "$1" </dev/null 2>&1 | tr -d '\r'; }
  D=/sdcard/Android/data/$PKG/files
  echo "== $(sh_ 'getprop ro.product.model'), app $(sh_ "dumpsys package $PKG" | sed -n 's/^ *versionName=//p' | head -1), $(sh_ date)"
  echo "== why it last closed"
  sh_ "dumpsys activity exit-info $PKG" | grep -E 'timestamp=|reason=|description=|rss=' | cut -c1-220 | head -9
  echo "== crash report"
  sh_ "ls -l $D/logs"
  sh_ "cat $D/logs/crash.txt 2>/dev/null || cat $D/logs/crash.prev.txt" | cut -c1-200 | head -60
  echo "== system crash log"
  sh_ "logcat -b crash -d -v brief -t 400" | grep -E "bigs2|signal|Abort|backtrace|#[0-9]+ pc|Cause|fault" | cut -c1-190 | tail -45
  echo "== low memory or graphics errors"
  sh_ "logcat -d -v time -t 6000" | grep -iE "lowmemorykiller.*bigs2|kgsl|adreno.*(fault|error|hang)|device.?lost|gpu.*(fault|hang)" | cut -c1-200 | tail -12
  echo "== end of the game's log"
  sh_ "tail -c 6000 $D/logs/bigs2.log" | cut -c1-220 | tail -20
  echo "== settings"; sh_ "cat $D/settings.txt" | grep -v '^#' | tr '\n' ' '; echo
  echo "== performance"; sh_ "cat $D/logs/profile.txt" | cut -c1-150 | head -65
}
main 2>&1 | tee "$OUT/log.txt"
command -v pbcopy >/dev/null && pbcopy < "$OUT/log.txt"
echo; echo "== Finished. The output is on the clipboard: paste it to Claude."

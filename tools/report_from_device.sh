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
  echo "== graphics time in one frame - keep playing"
  # The game measures only while asked to.
  sh_ "setprop debug.rex.gpu_frame_log 1"; sleep 10
  sh_ "cat $D/logs/gpu_frame.txt" | cut -c1-150 | head -52
  echo "== the same, in order"
  sh_ "cat $D/logs/gpu_frame.txt.all" | tr -s " " | cut -c1-90 | head -230
  sh_ "setprop debug.rex.gpu_frame_log 0"
  echo "== driver"; sh_ "run-as $PKG cat files/gpu_driver/driver.txt 2>&1" | cut -c1-100 | head -2
  sh_ "tail -c 40000 $D/logs/bigs2.log" | grep -E "Turnip|Adreno" | tail -1 | cut -c1-160
  echo "== system crash log"
  sh_ "logcat -b crash -d -v brief -t 400" | grep -A40 "rexauto.port.bigs2" | grep -E "bigs2|signal|Abort|#[0-9]+ pc" | cut -c1-170 | tail -25
  echo "== low memory or graphics errors"
  sh_ "logcat -d -v time -t 6000" | grep -iE "lowmemorykiller.*bigs2|kgsl|adreno.*(fault|error|hang)|device.?lost|gpu.*(fault|hang)" | grep -v "avc:" | cut -c1-200 | tail -12
  echo "== frame timing"; sh_ "logcat -d -v time -s pacing:I" | grep -v "^-" | cut -c7-160 | tail -8
  echo "== vibrator"; sh_ "dumpsys vibrator_manager" | grep -iE "capabilit|resonant|mVibratorInfo|VibratorInfo\{" | cut -c1-240 | head -8
  echo "== rumble (heavy motor, light motor)"
  sh_ "logcat -d -v time -s rumble:I" | grep -v "^-" | cut -c7-80 | tail -30
  echo "== end of the game's log"
  sh_ "tail -c 6000 $D/logs/bigs2.log" | cut -c1-220 | tail -20
  echo "== settings"; sh_ "cat $D/settings.txt" | grep -v '^#' | tr '\n' ' '; echo
  PID=$(sh_ "pidof $PKG" | awk '{print $1}')
  if [ -n "$PID" ]; then
    echo "== live, about 20 seconds - keep playing"
    for i in 1 2 3 4 5 6; do
      sh_ 'echo "cpu MHz $(for f in /sys/devices/system/cpu/cpu*/cpufreq/scaling_cur_freq; do printf "%s " $(($(cat $f)/1000)); done)| gpu busy $(cat /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage 2>&1 | tail -c 40) MHz $(cat /sys/class/kgsl/kgsl-3d0/gpuclk 2>&1 | tail -c 40)"'
      sleep 1
    done
    sh_ "cat /sys/class/kgsl/kgsl-3d0/max_gpuclk" | sed 's/^/gpu max /' | cut -c1-80
    sh_ "top -H -b -n 2 -d 5 -m 16 -p $PID -o TID,%CPU,S,CMD | tail -17"
    sh_ "dumpsys thermalservice | grep -iE 'Thermal Status|mName=(CPU|GPU|skin)' | head -6"
  else
    echo "== the game is not running: no live numbers"
  fi
  echo "== performance"; sh_ "cat $D/logs/profile.txt" | cut -c1-150 | head -65
}
main 2>&1 | tee "$OUT/log.txt"
command -v pbcopy >/dev/null && pbcopy < "$OUT/log.txt"
echo; echo "== Finished. The output is on the clipboard: paste it to Claude."

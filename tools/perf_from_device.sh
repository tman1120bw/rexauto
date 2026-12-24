#!/bin/bash
# Read performance data from the running game on a USB-connected device (macOS).
# Changes nothing on the device. The output is left on the clipboard.
PKG=com.rexauto.port.bigs2
OUT=$(mktemp -d)
main() {
  A=$(command -v adb)
  # The installer's download, if this Mac has no adb of its own.
  [ -z "$A" ] && A=$(ls -t "${TMPDIR:-/tmp}"/tmp.*/platform-tools/adb 2>/dev/null | head -1)
  if [ -z "$A" ]; then
    echo "downloading adb..."
    curl -fL# https://dl.google.com/android/repository/platform-tools-latest-darwin.zip -o "$OUT/pt.zip" \
      && unzip -qo "$OUT/pt.zip" -d "$OUT" || { echo "FAILED: could not download adb"; return 1; }
    A=$OUT/platform-tools/adb
  fi
  "$A" start-server </dev/null
  S=$("$A" devices </dev/null | tr -d '\r' | awk 'NR>1 && $2=="device" && $1 !~ /^(emulator-|localhost:|127\.)/ {print $1; exit}')
  [ -z "$S" ] && { echo "FAILED: no device"; "$A" devices </dev/null; return 1; }
  export ANDROID_SERIAL=$S
  sh_() { "$A" shell "$1" </dev/null 2>&1 | tr -d '\r'; }
  PID=$(sh_ "pidof $PKG" | awk '{print $1}')
  [ -z "$PID" ] && { echo "FAILED: the game is not running - start it, get into a match, run this again"; return 1; }
  echo "reading the running game for about 30 seconds - keep playing"
  D=/sdcard/Android/data/$PKG/files
  echo "== device"; sh_ "getprop ro.product.model; getprop ro.board.platform; getprop ro.build.version.release"
  echo "== settings"; sh_ "cat $D/settings.txt"
  echo "== load"
  for i in 1 2 3 4; do
    sh_ 'echo "cpu MHz $(cat /sys/devices/system/cpu/cpu*/cpufreq/scaling_cur_freq 2>/dev/null | while read f; do printf "%s " $((f/1000)); done)| gpu busy $(cat /sys/class/kgsl/kgsl-3d0/gpu_busy_percentage 2>/dev/null) clk $(cat /sys/class/kgsl/kgsl-3d0/gpuclk 2>/dev/null)"'
    sleep 2
  done
  echo "cpu max $(sh_ 'cat /sys/devices/system/cpu/cpu*/cpufreq/scaling_max_freq 2>/dev/null' | tr '\n' ' ')"
  sh_ "dumpsys thermalservice | grep -iE 'Thermal Status|mName=(CPU|GPU|skin)' | head -8"
  echo "== threads"; sh_ "top -H -b -n 2 -d 4 -m 14 -p $PID -o TID,%CPU,S,CMD | tail -16"
  sleep 12
  echo "== profile"; sh_ "cat $D/logs/profile.txt | head -90"
  echo "== log (repeated lines counted)"
  sh_ "tail -c 200000 $D/logs/bigs2.log" | sed -E 's/^\[[^]]*\] *//; s/0x[0-9A-Fa-f]+/0x#/g; s/[0-9]{2,}/#/g' | cut -c1-200 | sort | uniq -c | sort -rn | head -25
  echo "== driver"; sh_ "head -c 60000 $D/logs/bigs2.log" | grep -iE 'vulkan device|driver|edram|render target path|gpu:' | cut -c1-200 | head -12
}
main 2>&1 | tee "$OUT/log.txt"
command -v pbcopy >/dev/null && pbcopy < "$OUT/log.txt"
echo; echo "== Finished. This output is on the clipboard."

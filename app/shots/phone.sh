#!/usr/bin/env bash
# On the GitHub machine: takes the app exactly as it was built, gives it a throwaway signature, starts an emulator with the size of an open Fold, without a network, and hands over to drive.py.
set -euo pipefail
stage() { echo "== $(date +%T) $*"; }
cd "$(dirname "$0")/../.."
W="$RUNNER_TEMP/shots"; O="$GITHUB_WORKSPACE/out"; IMAGE="system-images;android-37.2;default;x86_64"; OLDER="system-images;android-36;default;x86_64"
mkdir -p "$W" "$O"
export ANDROID_AVD_HOME="$W/avd"; mkdir -p "$ANDROID_AVD_HOME"

# the app: the unsigned APK of app.yml, and only the one built from this very source
stage "the app"
for i in $(seq 1 60); do
  git fetch -q --depth 1 origin app-build
  BUILT="$(git show FETCH_HEAD:commit.txt 2> /dev/null || true)"
  if [[ "$BUILT" =~ ^[0-9a-f]{40}$ ]] && git cat-file -e "$BUILT^{commit}" 2> /dev/null && git diff --quiet "$BUILT" HEAD -- app/android; then break; fi
  BUILT=""; echo "the app of this source is not built yet ($i)"; sleep 20
done
[ -n "$BUILT" ] || { echo "no app built from this source on app-build"; exit 1; }
SUMS="$(git show FETCH_HEAD:SHA256SUMS)"
F="$(awk '{print $2}' <<< "$SUMS" | grep -E '^axiom-[0-9]+-unsigned\.apk$' | tail -1)"
git show "FETCH_HEAD:$F" > "$W/$F"
(cd "$W" && grep " $F\$" <<< "$SUMS" | sha256sum -c -)
echo "$BUILT $F $(sha256sum < "$W/$F" | cut -d' ' -f1)" | tee "$O/app.txt"

S="$ANDROID_HOME/cmdline-tools/latest/bin"
if [ "$1" = 17 ]; then GET="$IMAGE"; else GET="$OLDER"; fi
stage "Google's emulator; free: $(df -h --output=avail "$RUNNER_TEMP" | tail -1), $(nproc) cores, $(free -g | awk '/Mem/ {print $2}') GB"
(yes || true) | "$S/sdkmanager" --licenses > /dev/null || true
get() { "$S/sdkmanager" "$@" 2>&1 | tr '\r' '\n' | grep -v "^\[" | sort -u | tail -20 || true; local l="${*: -1}"; ls "$ANDROID_HOME/${l//;//}/package.xml"; }
get "emulator" "platform-tools" "build-tools;36.0.0" "$GET"
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/build-tools/36.0.0:$PATH"

keytool -genkeypair -keystore "$W/throwaway.jks" -storepass throwaway -keypass throwaway -alias a -keyalg RSA -keysize 2048 -validity 2 -dname "CN=throwaway" 2> /dev/null
zipalign -f -P 16 4 "$W/$F" "$W/a.apk"
apksigner sign --ks "$W/throwaway.jks" --ks-pass pass:throwaway --out "$W/app.apk" "$W/a.apk"

WIDE=1812; HIGH=2176      # the open Fold; a run that stays folded gets an emulator that is folded by nature (else Android draws its bar for large screens into it)
case " $* " in *" life "*) ;; *" --size closed "*|*" trial "*) WIDE=904; HIGH=2316 ;; esac
avd() {      # an emulator of that size
  echo no | "$S/avdmanager" create avd -n "$1" -k "$2" --force > /dev/null
  sed -i -E '/^(hw\.lcd\.(width|height|density)|hw\.ramSize|hw\.cpu\.ncore|hw\.keyboard|hw\.gpu\.enabled|disk\.dataPartition\.size)[ =]/d' "$ANDROID_AVD_HOME/$1.avd/config.ini"
  printf '%s\n' "hw.lcd.width=$WIDE" "hw.lcd.height=$HIGH" hw.lcd.density=420 hw.ramSize=4096 hw.cpu.ncore=4 hw.keyboard=yes hw.gpu.enabled=yes disk.dataPartition.size=4G >> "$ANDROID_AVD_HOME/$1.avd/config.ini"
}
ls -l /dev/kvm
emulator -accel-check || true
trap 'c=$?; [ $c = 0 ] || { echo "--- stopped with $c; the emulator said last"; tail -12 "$W/emulator.log"; adb devices; free -m | head -2; }' EXIT
up() { [ "$(timeout 20 adb shell getprop sys.boot_completed 2> /dev/null | tr -d '\r')" = 1 ]; }
png() { [ "$(head -c 4 "$1" 2> /dev/null | tail -c 3)" = PNG ]; }
boot() {      # starts the emulator; false: it did not come up
  emulator -avd "$1" -no-window -no-audio -no-boot-anim -no-snapshot -no-metrics "${@:2}" > "$W/emulator.log" 2>&1 < /dev/null &
  E=$!
  for i in $(seq 1 60); do
    sleep 4
    if up; then sleep 10; return 0; fi
    kill -0 $E 2> /dev/null || { echo "it ended by itself: $(grep -E 'FATAL|ERROR|unknown|invalid' "$W/emulator.log" | head -3)"; return 1; }
  done
  echo "not up after 4 minutes"; return 1
}
down() { adb emu kill > /dev/null 2>&1 || true; for i in $(seq 1 15); do kill -0 $E 2> /dev/null || break; sleep 1; done; kill -9 $E 2> /dev/null || true; sleep 2; }
# Whenever Android 17 reads a screen (a picture, and the small picture it keeps of an app that goes away), its driver wants the emulator to write straight into its memory, and stops the
# whole system when it cannot: "Assertion failed: !rcEnc->featureInfo()->hasReadColorBufferDma" says that this is MISSING (LOG_ALWAYS_FATAL_IF in goldfish's mapper.cpp). The emulator offers
# it only with these two switched on (host/RenderControl.cpp in gfxstream), and GLDirectMem is off by default. A name it does not know only makes it warn.
DIRECT="GLDirectMem,HasSharedSlotsHostMemoryAllocator"
steady() {      # it gives a picture, and Android itself is still the same after apps went away in both ways, three times
  local s n
  s="$(adb shell pidof system_server 2> /dev/null | tr -d '\r')"
  for i in 1 2 3; do
    timeout 60 adb exec-out screencap -p > "$W/try.png" 2> /dev/null || true
    png "$W/try.png" || { echo "no picture: $(head -c 200 "$W/try.png" | tr -c '[:print:]' ' ')"; return 1; }
    timeout 60 adb shell "am start -W -a android.settings.SETTINGS > /dev/null; sleep 2; input keyevent 3; sleep 2; am start -W -a android.settings.SETTINGS > /dev/null; sleep 1; am force-stop com.android.settings; sleep 2" || true
  done
  n="$(adb shell pidof system_server 2> /dev/null | tr -d '\r')"
  [ -n "$s" ] && [ "$s" = "$n" ] && return 0
  echo "Android began anew ($s, then $n): $(timeout 30 adb logcat -d -b all 2> /dev/null | grep -m2 'Assertion failed' | cut -c1-200)"; return 1
}
FOUND=""
if [ "$1" = 17 ]; then
  shift
  N=0
  for way in "$IMAGE" "system-images;android-37.0;default;x86_64" "system-images;android-37.0;google_apis;x86_64"; do
    N=$((N + 1))
    stage "Android 17, way $N: $way"
    get "$way" || { echo "it cannot be had"; continue; }
    avd "fold17$N" "$way"
    if boot "fold17$N" -gpu swiftshader_indirect -feature "$DIRECT"; then
      grep -iE "bad feature|GLDirectMem" "$W/emulator.log" | head -3 || true
      if steady; then FOUND="$way, with $DIRECT"; break; fi
    fi
    down
  done
else
  stage "Android 16"
  avd fold36 "$OLDER"
  for i in 1 2; do
    if boot fold36 -gpu swiftshader_indirect; then
      timeout 60 adb exec-out screencap -p > "$W/try.png" 2> /dev/null || true
      if png "$W/try.png"; then FOUND="$OLDER"; break; fi
      stage "no picture: $(head -c 200 "$W/try.png" | tr -c '[:print:]' ' ')"
    fi
    down
  done
fi
[ -n "$FOUND" ] || { echo "no emulator that can be photographed and stands"; exit 1; }
stage "installing"
for i in 1 2 3; do adb install "$W/app.apk" && break; [ $i = 3 ] && exit 1; sleep 10; done
stage "no network"
adb shell cmd connectivity airplane-mode enable || true
adb shell svc wifi disable || true
adb shell svc data disable || true
sleep 3
adb get-state
up || { echo "it is gone since the network is off"; exit 1; }
adb shell input keyevent 82 || true
echo "$FOUND" >> "$O/app.txt"
stage "drive.py $*"
python3 -u app/shots/drive.py "$@"
stage "end"

#!/usr/bin/env bash
# On the GitHub machine: takes the app exactly as it was built, gives it a throwaway signature, starts an emulator with the size of an open Fold, without a network, and hands over to drive.py.
set -euo pipefail
cd "$(dirname "$0")/../.."
W="$RUNNER_TEMP/shots"; O="$GITHUB_WORKSPACE/out"; IMAGE="system-images;android-37.2;default;x86_64"
mkdir -p "$W" "$O"
export ANDROID_AVD_HOME="$W/avd"; mkdir -p "$ANDROID_AVD_HOME"

# the app: the unsigned APK of app.yml, and only the one built from this very source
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
(yes || true) | "$S/sdkmanager" --licenses > /dev/null || true
"$S/sdkmanager" "emulator" "platform-tools" "build-tools;36.0.0" "$IMAGE" > /dev/null
export PATH="$ANDROID_HOME/platform-tools:$ANDROID_HOME/emulator:$ANDROID_HOME/build-tools/36.0.0:$PATH"

keytool -genkeypair -keystore "$W/throwaway.jks" -storepass throwaway -keypass throwaway -alias a -keyalg RSA -keysize 2048 -validity 2 -dname "CN=throwaway" 2> /dev/null
zipalign -f -P 16 4 "$W/$F" "$W/a.apk"
apksigner sign --ks "$W/throwaway.jks" --ks-pass pass:throwaway --out "$W/app.apk" "$W/a.apk"

echo no | "$S/avdmanager" create avd -n fold -k "$IMAGE" --force > /dev/null
cat >> "$ANDROID_AVD_HOME/fold.avd/config.ini" << 'C'
hw.lcd.width=1812
hw.lcd.height=2176
hw.lcd.density=420
hw.ramSize=4096
hw.cpu.ncore=4
hw.keyboard=yes
hw.gpu.enabled=yes
disk.dataPartition.size=4G
C
emulator -avd fold -no-window -no-audio -no-boot-anim -no-snapshot -no-metrics -gpu swiftshader_indirect > "$W/emulator.log" 2>&1 &
timeout 600 adb wait-for-device || { tail -50 "$W/emulator.log"; exit 1; }
for i in $(seq 1 120); do [ "$(adb shell getprop sys.boot_completed 2> /dev/null | tr -d '\r')" = 1 ] && break; sleep 3; done
[ "$(adb shell getprop sys.boot_completed | tr -d '\r')" = 1 ] || { tail -50 "$W/emulator.log"; exit 1; }
sleep 10
adb shell cmd connectivity airplane-mode enable || true
adb shell svc wifi disable || true; adb shell svc data disable || true
adb install "$W/app.apk"
adb shell input keyevent 82 || true
python3 app/shots/drive.py "$@"

#!/bin/bash
# Installs the release APK, runs the sound tests and takes screenshots.
mkdir -p out
PKG=com.sajeesh.puretone
adb shell settings put global hide_error_dialogs 1   # the emulator's own launcher sometimes freezes
adb install -r PureTone.apk
adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS; adb shell pm grant $PKG android.permission.READ_MEDIA_AUDIO
adb shell am start -W -n $PKG/.MainActivity --es open car_sound; sleep 5
adb exec-out screencap -p > out/1-waiting.png
adb shell pm grant $PKG android.permission.DUMP
adb shell dumpsys deviceidle whitelist +$PKG
# Android wants the microphone permission for measuring its own output, too
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb install -r app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
adb shell pm grant $PKG android.permission.RECORD_AUDIO
adb logcat -c
adb shell am instrument -w $PKG.test/androidx.test.runner.AndroidJUnitRunner | tee out/tests.txt
adb root >/dev/null; sleep 3; adb wait-for-device
adb pull /sdcard/Android/data/$PKG/files out/screens && mv out/screens/*.png out/
# On a test branch, small copies of the new screens go in the build log
[ "$GITHUB_REF_NAME" != main ] && python3 -m pip -q install pillow --break-system-packages && python3 -c "
from PIL import Image; import io, base64, os
for n in ('drive-1-on', 'drive-2-trying'):
    if os.path.exists(f'out/{n}.png'):
        b = io.BytesIO(); Image.open(f'out/{n}.png').convert('RGB').resize((540, 1200)).save(b, 'JPEG', quality=70)
        print('SHOT', n, base64.b64encode(b.getvalue()).decode())"
adb logcat -d -s EQTEST CarSound AndroidRuntime > out/log.txt; cat out/log.txt
if ! grep -q "^OK (" out/tests.txt; then
  # A small picture in the build log, for finding out what went wrong
  [ -f out/failed.png ] && python3 -m pip -q install pillow --break-system-packages; python3 -c "
from PIL import Image; import io, base64
b = io.BytesIO(); Image.open('out/failed.png').convert('RGB').resize((360, 800)).save(b, 'JPEG', quality=60)
print('FAILSHOT ' + base64.b64encode(b.getvalue()).decode())"
  exit 1
fi

# The real-life case: phone restarted, app never opened, then the car connects.
AA=content://androidx.car.app.connection
adb root; sleep 3; adb wait-for-device
adb shell input keyevent HOME
adb shell content call --uri $AA --method set --arg 0
# Drive Mode on, so this also shows it works with the app closed
for p in ACCESS_COARSE_LOCATION ACCESS_FINE_LOCATION ACCESS_BACKGROUND_LOCATION; do adb shell pm grant $PKG android.permission.$p; done
adb shell settings put secure location_mode 3
adb shell 'kill $(pidof com.sajeesh.puretone)'; sleep 1
adb shell "sed -i -e '/name=\"drive\"/d' -e 's#</map>#<boolean name=\"drive\" value=\"true\" /></map>#' /data/data/$PKG/shared_prefs/equalizer.xml"
adb shell cat /data/data/$PKG/shared_prefs/equalizer.xml | grep '"drive"'
sleep 1
adb shell am broadcast -a android.intent.action.BOOT_COMPLETED -n $PKG/.carsound.StartReceiver; sleep 4
status() { adb shell dumpsys notification --noredact | grep -A40 "pkg=$PKG" | grep -m1 "android.title="; }
echo "after restart: $(status)" | tee out/auto.txt
adb shell content call --uri $AA --method set --arg 2
adb shell am broadcast -a androidx.car.app.connection.action.CAR_CONNECTION_UPDATED; sleep 3
echo "car connected: $(status)" | tee -a out/auto.txt
# 120 km/h (65 knots) heading north, one GPS fix a second
for i in $(seq 1 25); do adb emu geo fix 49.6 $(python3 -c "print(27 + $i * .0003)") 10 10 65 >/dev/null; sleep 1; done
echo "app closed, 120 km/h: $(adb shell dumpsys notification --noredact | grep -A40 "pkg=$PKG" | grep -m1 'android.text=')" | tee -a out/auto.txt
adb shell dumpsys activity services $PKG | grep -iE 'isForeground|types=' | tee -a out/auto.txt
adb shell pm clear $PKG; adb shell pm grant $PKG android.permission.POST_NOTIFICATIONS; adb shell pm grant $PKG android.permission.READ_MEDIA_AUDIO
SID=$(adb shell content call --uri $AA --method play --arg 250 | grep -o 'session=[0-9]*' | cut -d= -f2); echo "session $SID"
adb shell am start -W -n $PKG/.MainActivity --es open car_sound; sleep 2
adb shell am broadcast -a android.media.action.OPEN_AUDIO_EFFECT_CONTROL_SESSION --ei android.media.extra.AUDIO_SESSION $SID --es android.media.extra.PACKAGE_NAME $PKG.test; sleep 2
adb shell am start -W -n $PKG/.MainActivity --es open car_sound; sleep 3
adb exec-out screencap -p > out/2-car.png
for n in 3; do adb shell input swipe 1040 1900 1040 500 600; sleep 2; adb exec-out screencap -p > out/$n-scrolled.png; done
adb shell content call --uri $AA --method set --arg 0
adb shell am broadcast -a androidx.car.app.connection.action.CAR_CONNECTION_UPDATED; sleep 3
echo "car gone: $(status)" | tee -a out/auto.txt
grep -q "120 km/h.*Open highway" out/auto.txt && grep -q "after restart.*Waiting" out/auto.txt && grep -q "car connected.*on in the car" out/auto.txt && grep -q "car gone.*Waiting" out/auto.txt

#!/bin/bash
# Smoke test on an emulator: the phone screen, desktop access and a fake car (debug build).
# Prints crashes of app.driveauth and the car screen as base64 PNGs between SHOT markers.
set -x
car() { adb shell am broadcast -a app.driveauth.debug.FAKE_CAR -n app.driveauth/.debug.FakeCarReceiver "$@" > /dev/null; }
shot() {
  car --es cmd shot; sleep 2
  adb exec-out run-as app.driveauth cat files/fake-car.png > "shot-$1.png"
  set +x; echo "SHOT-BEGIN $1"; base64 -w 3000 "shot-$1.png"; echo "SHOT-END $1"; set -x
}
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb logcat -c
echo "== phone screen"
adb shell am start -W -n app.driveauth/.MainActivity
sleep 5
adb shell cmd notification allow_listener app.driveauth/app.driveauth.notify.CarNotificationListener
echo "== desktop access"
adb shell "/system/bin/setsid /system/bin/nohup /system/bin/sh -c 'exec am instrument -w app.driveauth/app.driveauth.desktop.DesktopInstrumentation' </dev/null >/data/local/tmp/driveauth-desktop.log 2>&1 &"
sleep 15
echo "== fake car 1280x720"
car --es cmd start --ei w 1280 --ei h 720
sleep 12
echo "== crash so far"
adb logcat -d -b crash | head -60
adb logcat -d | grep -E "DriveAuth|AndroidRuntime" | tail -40
shot home
echo "== tap All apps in the dock"
car --es cmd tap --ei x 57 --ei y 138
sleep 4
shot apps
echo "== Home key, then second window"
car --es cmd key --ei code 1
sleep 3
car --es cmd tap --ei x 57 --ei y 228
sleep 6
shot window2
echo "== tap inside window 1"
car --es cmd tap --ei x 400 --ei y 400
sleep 3
car --es cmd stop
sleep 2
echo "== crash buffer"
adb logcat -d -b crash
echo "== crash file"
adb shell run-as app.driveauth cat files/last-crash.txt
echo "== app log"
adb logcat -d | grep -E "DriveAuth|AndroidRuntime|FATAL" | tail -80
adb shell pidof app.driveauth || echo "app process not running"
exit 0

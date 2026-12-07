#!/bin/bash
# Smoke test on an emulator: prints crashes of app.driveauth.
set -x
adb install -r app/build/outputs/apk/debug/app-debug.apk
adb logcat -c
echo "== phone screen"
adb shell am start -W -n app.driveauth/.MainActivity
sleep 8
echo "== notification access"
adb shell cmd notification allow_listener app.driveauth/app.driveauth.notify.CarNotificationListener
sleep 3
adb shell am start -W -n app.driveauth/.MainActivity
sleep 5
echo "== car launcher on the phone display (root)"
adb root; sleep 5
adb shell am start -W -n app.driveauth/.car.CarLauncherActivity
sleep 10
adb shell input tap 400 400
sleep 3
echo "== desktop access"
adb shell "/system/bin/setsid /system/bin/nohup /system/bin/sh -c 'exec am instrument -w app.driveauth/app.driveauth.desktop.DesktopInstrumentation' </dev/null >/data/local/tmp/driveauth-desktop.log 2>&1 &"
sleep 15
adb shell am force-stop com.android.settings
adb shell am start -W -n app.driveauth/.car.CarLauncherActivity
sleep 10
adb shell cat /data/local/tmp/driveauth-desktop.log
echo "== crash buffer"
adb logcat -d -b crash
echo "== app log"
adb logcat -d | grep -iE "driveauth|AndroidRuntime|FATAL" | tail -200
adb shell pidof app.driveauth || echo "app process not running"
exit 0

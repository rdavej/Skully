set -x
P=com.devx.skully; B="adb shell am broadcast -n $P/.Demo --es m"
mkdir -p shots
adb shell wm size 1080x2520; adb shell wm density 420
adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb shell cmd uimode night yes; adb logcat -c
adb shell am start -W -n $P/.MainActivity; sleep 12
s(){ adb exec-out screencap -p > shots/$1.png; }
s 0app
$B own --es f main; sleep 5; s 1app; adb shell input keyevent HOME; sleep 1; adb shell cmd statusbar expand-notifications; sleep 3; s 2own; sleep 1; s 2ownb
t(){ adb shell input tap $1 1078; }
t 269; sleep 1; t 587; sleep 3; s 3ownpaused; t 587; sleep 2; t 743; sleep 2; s 3resumed
adb shell cmd statusbar collapse; adb shell am start -n $P/.MainActivity; sleep 3
$B sp --es f beast; sleep 4; adb shell input keyevent HOME; adb shell cmd statusbar expand-notifications; sleep 3; s 4sp
adb shell am broadcast -a x >/dev/null; adb shell cmd statusbar collapse; adb shell input keyevent APP_SWITCH; sleep 2; adb shell input swipe 540 1300 540 200 200; sleep 3; adb shell cmd statusbar expand-notifications; sleep 3; s 5swiped
$B sppause --es f beast; sleep 3; s 6sppaused
t 905; sleep 3; s 7closed
adb shell cmd statusbar collapse; adb shell am start -n $P/.MainActivity; sleep 6; $B own --es f love; sleep 4; adb shell cmd statusbar expand-notifications; sleep 3; s 8love; adb shell input swipe 540 1000 540 640 400; adb shell input tap 940 640; sleep 2; s 9small
adb shell dumpsys notification --noredact | grep -A12 "pkg=$P" | head -60 > shots/notif.txt
adb logcat -d | grep -E 'AndroidRuntime|DEMO|RemoteViews|skully|InflationExc' | tail -150 > shots/log.txt
true

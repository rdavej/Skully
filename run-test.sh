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
adb shell uiautomator dump /sdcard/u.xml; adb shell cat /sdcard/u.xml > shots/own.xml
tap(){ python3 - "$1" "$2" <<'P' > /tmp/xy
import re,sys;t=open(sys.argv[1]).read();m=re.search(r'content-desc="%s"[^>]*bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"'%sys.argv[2],t);print((int(m[1])+int(m[3]))//2,(int(m[2])+int(m[4]))//2) if m else print("1 1")
P
echo "tap $2 $(cat /tmp/xy)"; adb shell input tap $(cat /tmp/xy); }
tap shots/own.xml Shuffle; sleep 1; tap shots/own.xml Pause; sleep 3; s 3ownpaused
adb shell cmd statusbar collapse; adb shell am start -n $P/.MainActivity; sleep 3
$B sp --es f beast; sleep 4; adb shell input keyevent HOME; adb shell cmd statusbar expand-notifications; sleep 3; s 4sp
adb shell am broadcast -a x >/dev/null; adb shell cmd statusbar collapse; adb shell input keyevent APP_SWITCH; sleep 2; adb shell input swipe 540 1300 540 200 200; sleep 3; adb shell cmd statusbar expand-notifications; sleep 3; s 5swiped
$B sppause --es f beast; sleep 3; s 6sppaused
adb shell uiautomator dump /sdcard/u.xml; adb shell cat /sdcard/u.xml > shots/sp.xml; tap shots/sp.xml Close; sleep 3; s 7closed
adb shell cmd statusbar collapse; adb shell am start -n $P/.MainActivity; sleep 6; $B own --es f love; sleep 4; adb shell cmd statusbar expand-notifications; sleep 3; s 8love
adb shell dumpsys notification --noredact | grep -A12 "pkg=$P" | head -60 > shots/notif.txt
adb logcat -d | grep -E 'AndroidRuntime|DEMO|RemoteViews|skully|InflationExc' | tail -150 > shots/log.txt
true

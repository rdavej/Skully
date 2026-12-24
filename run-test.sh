set -x
P=com.devx.skully; mkdir -p shots; python3 mock.py > shots/server.txt 2>&1 &
adb shell wm size 1080x2520; adb shell wm density 420
adb install -r -g app/build/outputs/apk/debug/app-debug.apk; adb logcat -c
s(){ adb exec-out screencap -p > shots/$1.png; }
adb shell am start -W -n $P/.MainActivity; sleep 14
adb shell am broadcast -n $P/.Demo --es m own; sleep 6; adb shell am force-stop $P; adb shell am start -W -n $P/.MainActivity; sleep 16
adb shell am start -a android.intent.action.VIEW -d "'skully://atlas?code=bad'" $P; sleep 3; s 1bad
adb shell am start -a android.intent.action.VIEW -d "'skully://atlas?code=good'" $P; sleep 4; s 2linked
adb shell input tap 300 2204; sleep 7; s 3chip
adb shell input tap 300 1925; sleep 5; s 3play
adb shell input tap 400 2350; sleep 2; adb shell input text "hello"; adb shell input keyevent 66; sleep 5; s 4said
adb logcat -d | grep -E 'AndroidRuntime|DEMO|chromium|FATAL' | tail -60 > shots/log.txt; adb shell dumpsys notification >/dev/null
echo x > shots/notif.txt; true

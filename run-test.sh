P=com.devx.skully; mkdir -p shots; O=shots/server.txt; echo x > shots/notif.txt; : > $O
adb shell wm size 1080x2520; adb shell wm density 420
adb install -r -g app/build/outputs/apk/debug/app-debug.apk; adb logcat -c
B="adb shell am broadcast -n $P/.Demo --es m"
c(){ n=$(adb shell dumpsys notification --noredact | grep -c "NotificationRecord.*pkg=$P"); echo "$1: cards=$n (want $2)" | tee -a $O; }
open(){ adb shell am start -W -n $P/.MainActivity >/dev/null; sleep ${1:-5}; }
k=0
task(){ adb shell dumpsys activity recents | grep -oE "\* Recent #[0-9]+: Task\{[^ ]+ #[0-9]+ [^}]*$P" | grep -oE " #[0-9]+ " | tail -1 | tr -d ' #'; }
swipe(){ for a in 1 2 3 4 5 6; do adb shell input keyevent HOME; sleep 2; adb shell input keyevent APP_SWITCH; sleep 3; adb shell input swipe 540 1500 540 300 $((a*60+60)); sleep 3; [ -z "$(task)" ] && break; done; echo "  task after $a tries: [$(task)]" >> $O; adb shell input keyevent HOME; sleep 1; }
svc(){ adb shell "su 0 am startservice -n $P/.LocalPlayer -a $1" >/dev/null 2>&1; sleep 2; }
s(){ adb exec-out screencap -p > shots/$1.png; }
open 14; $B own; sleep 10; c "own playing, app open" 1
swipe; c "own playing, app closed" 1
svc pause; c "own just paused, app closed" 1; sleep 24; c "own paused a while, app closed" 0
open 10; $B own; sleep 5; svc pause; c "own just paused, app open" 1; swipe; c "own paused then app closed" 0
open 10; $B own; sleep 5; svc pause; sleep 24; c "own paused a while, app open" 0; svc resume; c "own resumed" 1; adb shell dumpsys media_session | grep -A12 "Skully" | grep state= | head -1 >> $O; svc stop; c "own X" 0
open; $B sp; sleep 5; c "spotify playing" 1; swipe; c "spotify playing, app closed" 1
$B sppause; sleep 2; c "spotify just paused" 1; $B sppause; sleep 23; c "spotify paused a while (2 updates)" 0
open 8; $B sp; sleep 4; $B sppause; sleep 2; swipe; c "spotify paused then app closed" 0
open 8; $B sp; sleep 4; $B sppause; sleep 2; adb shell cmd statusbar expand-notifications; sleep 3; s 1paused; adb shell dumpsys notification --noredact | grep -A6 "pkg=$P" | grep -oE "flags=[^ ]+" | head -2 >> $O; for a in 1 2 3; do adb shell input swipe 200 641 1050 641 $((a*120)); sleep 3; s 2swiped$a; done; c "spotify paused, card swiped" 0
adb logcat -d | grep -A12 -E 'FATAL|DEMO' | tail -40 > shots/log.txt; true

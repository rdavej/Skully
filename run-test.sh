P=com.devx.skully; mkdir -p shots; O=shots/server.txt; echo x > shots/notif.txt; : > $O
adb shell wm size 1080x2520; adb shell wm density 420
adb install -r -g app/build/outputs/apk/debug/app-debug.apk; adb logcat -c
B="adb shell am broadcast -n $P/.Demo --es m"
c(){ n=$(adb shell dumpsys notification --noredact | grep -c "NotificationRecord.*pkg=$P"); echo "$1: cards=$n (want $2)" | tee -a $O; }
open(){ adb shell am start -W -n $P/.MainActivity >/dev/null; sleep ${1:-5}; }
k=0
task(){ adb shell dumpsys activity recents | grep -oE "\* Recent #[0-9]+: Task\{[^ ]+ #[0-9]+ [^}]*$P" | grep -oE " #[0-9]+ " | tail -1 | tr -d ' #'; }
swipe(){ adb shell input keyevent HOME; sleep 2; x=$(task); adb shell am stack remove $x >> $O 2>&1; sleep 4; echo "  task $x -> [$(task)]" >> $O; }
svc(){ adb shell "su 0 am startservice -n $P/.LocalPlayer -a $1" >/dev/null 2>&1; sleep 2; }
s(){ adb exec-out screencap -p > shots/$1.png; }
ids(){ adb shell dumpsys notification --noredact | grep "NotificationRecord.*pkg=$P" | grep -oE "id=[0-9]+" | tr '\n' ' ' >> $O; echo >> $O; }
open 14; $B own; sleep 10; c "own playing, app open" 1; swipe; c "own playing, app closed" 1; svc pause; c "own paused from the card" 1; svc stop; c "own X" 0
open 10; $B own; sleep 6; svc pause; c "own paused, app open" 1; swipe; c "own paused then app closed" 0
open 10; $B sp; sleep 5; c "spotify playing" 1; swipe; sleep 3; c "spotify playing, app closed" 1; ids; $B sppause; sleep 3; c "spotify paused from the card" 1; ids
open 10; $B sp; sleep 4; $B sppause; sleep 2; c "spotify paused, app open" 1; swipe; c "spotify paused then app closed" 0; s 1end
adb logcat -d | grep -A12 -E 'FATAL|DEMO' | tail -40 > shots/log.txt; true

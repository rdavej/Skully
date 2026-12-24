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
st(){ adb shell dumpsys media_session | grep -A12 "Skully" | grep -oE "state=[A-Z]+\([0-9]\), position=[0-9]+" | head -1 >> $O; }
open 14; $B own; sleep 10; c "before" 1; st; swipe; for a in 1 2 3 4 5 6 7 8; do c "own playing, closed, sample $a" 1; ids; st; sleep 1; done
adb shell cmd statusbar expand-notifications; sleep 3; s 1own; svc pause; for a in 1 2 3; do c "paused, sample $a" 1; sleep 1; done; st
open 8; $B sp; sleep 5; for a in 1 2 3 4 5; do c "spotify, sample $a" 1; ids; sleep 1; done
adb logcat -d | grep -A12 -E 'FATAL|DEMO' | tail -40 > shots/log.txt; true

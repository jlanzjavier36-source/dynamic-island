set -x
P=com.example.island
mkdir -p shots
shot() { sleep 4; adb exec-out screencap -p > shots/$1.png; }
adb install app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n $P/.MainActivity; shot 01-setup
adb shell cmd notification allow_listener $P/$P.NotifService
adb shell settings put secure enabled_accessibility_services $P/$P.IslandService
adb shell settings put secure accessibility_enabled 1
sleep 5
adb shell am force-stop com.android.settings
adb shell am start -W -n $P/.MainActivity; shot 02-setup-on
for d in music player timer split message charging; do
  adb shell am start -n $P/.MainActivity --es demo $d; shot demo-$d
done
adb shell am start -n $P/.MainActivity --es demo charging
sleep 1.5; adb exec-out screencap -p > shots/event-charging.png
adb shell input keyevent KEYCODE_HOME
sleep 12
adb shell "cmd notification post -S bigtext -t 'Real message' tag 'Posted by the system shell'"
sleep 1; adb exec-out screencap -p > shots/real-notification.png
adb shell cmd uimode night yes
adb shell am start -W -n $P/.MainActivity; shot 03-setup-dark
adb logcat -d | grep -E -A15 'FATAL EXCEPTION|ANR in com.example' > shots/crashes.txt || true

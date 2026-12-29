set -x
P=com.example.island
mkdir -p shots
curl -sSL -o old.apk https://github.com/jlanzjavier36-source/dynamic-island/releases/download/v1.0-7/DynamicIsland.apk
for v in old new; do
  APK=old.apk; [ $v = new ] && APK=app/build/outputs/apk/debug/app-debug.apk
  adb uninstall $P
  adb install $APK
  adb shell "echo '<map><int name=\"style\" value=\"1\" /><int name=\"glowOn\" value=\"1\" /><int name=\"glow\" value=\"80\" /><int name=\"glowColor\" value=\"-65281\" /></map>' | run-as $P sh -c 'mkdir -p shared_prefs; cat > shared_prefs/island.xml'"
  adb shell cmd notification allow_listener $P/$P.NotifService
  adb shell settings put secure enabled_accessibility_services $P/$P.IslandService
  adb shell settings put secure accessibility_enabled 1
  sleep 6
  adb shell am force-stop com.android.settings
  adb shell am start -W -n $P/.MainActivity; sleep 4
  adb shell screenrecord --time-limit 14 /sdcard/$v.mp4 &
  sleep 2
  adb shell am start -n $P/.MainActivity --es demo player
  sleep 4
  # scroll to the settings and drag a slider while the glow is showing
  adb shell input swipe 500 1900 500 500 250; sleep 1
  adb shell input swipe 500 1900 500 900 250; sleep 2
  adb shell input swipe 300 1500 800 1500 900
  wait
  adb pull /sdcard/$v.mp4 shots/$v.mp4
  adb exec-out screencap -p > shots/$v-after.png
done
# reply from the island: open the sample message, tap Reply, type, send
adb shell am force-stop $P; sleep 3
adb shell settings put secure enabled_accessibility_services $P/$P.IslandService; sleep 5
adb shell am start -W -n $P/.MainActivity; sleep 2
adb shell am start -n $P/.MainActivity --es demo message; sleep 2
D=$(adb shell wm density | grep -oE '[0-9]+' | tail -1); W=$(adb shell wm size | grep -oE '[0-9]+x' | head -1 | tr -d x)
adb exec-out screencap -p > shots/reply-1.png
adb shell input tap $((W/2)) $((108*D/160)); sleep 3
adb exec-out screencap -p > shots/reply-2.png
adb shell input text "Yes%ssee%syou%sat%s8"; sleep 2
adb exec-out screencap -p > shots/reply-3.png
adb shell input keyevent KEYCODE_ENTER; sleep 1
adb exec-out screencap -p > shots/reply-4.png
adb logcat -d | grep -E -A15 'FATAL EXCEPTION|ANR in com.example' > shots/crashes.txt || true

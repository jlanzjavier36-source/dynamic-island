set -x
P=com.example.island
mkdir -p shots
shot() { sleep 4; adb exec-out screencap -p > shots/$1.png; }
adb install app/build/outputs/apk/debug/app-debug.apk
adb shell am start -W -n $P/.MainActivity; shot 01-setup
adb shell "settings put secure theme_customization_overlay_packages '{\"android.theme.customization.system_palette\":\"34A853\",\"android.theme.customization.accent_color\":\"34A853\",\"android.theme.customization.color_source\":\"preset\",\"android.theme.customization.theme_style\":\"TONAL_SPOT\"}'"
sleep 8
adb shell cmd notification allow_listener $P/$P.NotifService
adb shell settings put secure enabled_accessibility_services $P/$P.IslandService
adb shell settings put secure accessibility_enabled 1
sleep 5
adb shell cmd overlay enable com.android.internal.display.cutout.emulation.hole
sleep 4
adb shell am force-stop com.android.settings
adb shell am start -W -n $P/.MainActivity; shot 02-setup-on
for d in music player timer split message tools; do
  adb shell am start -n $P/.MainActivity --es demo $d; shot demo-$d
done
adb shell am start -n $P/.MainActivity --es demo charging
sleep 1.5; adb exec-out screencap -p > shots/event-charging.png
adb shell input keyevent KEYCODE_HOME
sleep 13
shot idle-home
# hold the camera hole, then start the stopwatch
read CX CY < <(adb shell dumpsys display | grep -o 'boundingRect={Bounds=\[[^]]*' | head -1 | grep -oE 'Rect\([0-9]+, [0-9]+ - [0-9]+, [0-9]+\)' | sed -n 2p | tr -dc '0-9 ' | awk '{print int(($1+$3)/2), int($4-($3-$1)/2)}')
CX=${CX:-540}; CY=${CY:-66}
adb shell input swipe $CX $CY $CX $CY 900; shot hold-tools
W=$(adb shell wm size | grep -oE '[0-9]+x' | head -1 | tr -d x)
adb shell input tap $((W*37/100)) 130; shot stopwatch
# swipe between stopwatch and flashlight, then tap to open
adb shell am start -n $P/.MainActivity --es demo split; sleep 2
adb shell input swipe $((W*62/100)) 70 $((W*35/100)) 70 200; shot swiped
adb shell input tap $CX 70; shot tapped-open
adb shell am force-stop $P; sleep 3
adb shell settings put secure enabled_accessibility_services $P/$P.IslandService
sleep 5
adb shell "cmd notification post -S bigtext -t 'Real message' tag 'Posted by the system shell'"
sleep 1; adb exec-out screencap -p > shots/real-notification.png
adb shell cmd uimode night yes
adb shell am start -W -n $P/.MainActivity; shot 03-setup-dark
adb shell am force-stop $P; sleep 3
adb shell settings put secure enabled_accessibility_services $P/$P.IslandService; sleep 5
for d in player tools; do adb shell am start -n $P/.MainActivity --es demo $d; shot dark-$d; done
adb shell cmd uimode night no
adb shell am force-stop $P
# custom style with shadow and glow, written straight into the app's settings
adb shell "echo '<map><int name=\"style\" value=\"1\" /><int name=\"glowOn\" value=\"1\" /><int name=\"glow\" value=\"80\" /><int name=\"glowColor\" value=\"-65281\" /><int name=\"shadow\" value=\"100\" /><int name=\"op\" value=\"100\" /></map>' | run-as $P sh -c 'mkdir -p shared_prefs; cat > shared_prefs/island.xml'"
adb shell settings put secure enabled_accessibility_services $P/$P.IslandService; sleep 5
for d in player split; do adb shell am start -n $P/.MainActivity --es demo $d; shot glow-$d; done
adb shell am start -W -n $P/.MainActivity; sleep 2
for i in 1 2 3 4 5 6; do adb shell input swipe 500 1900 500 500 250; sleep 1; shot settings-$i; done
# reply from the island
adb shell am force-stop $P; sleep 3
adb shell settings put secure enabled_accessibility_services $P/$P.IslandService; sleep 5
adb shell am start -W -n $P/.MainActivity; sleep 2
adb shell am start -n $P/.MainActivity --es demo message; sleep 2
D=$(adb shell wm density | grep -oE '[0-9]+' | tail -1)
adb shell input tap 540 $((108*D/160)); sleep 3
adb shell input text "Hello"; sleep 1; adb exec-out screencap -p > shots/reply.png
adb shell input keyevent KEYCODE_ENTER; sleep 1; adb exec-out screencap -p > shots/reply-sent.png
adb shell dumpsys vibrator_manager | grep -m8 $P > shots/vibrations.txt
adb logcat -d | grep -E -A15 'FATAL EXCEPTION|ANR in com.example' > shots/crashes.txt || true

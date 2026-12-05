#!/usr/bin/env bash
# Emulator walk-through of the whole app: permissions, rotation, backgrounding, Create (every type), result card, dark mode, back key.
set -ux
export ANDROID_HOME="${ANDROID_HOME:-/usr/local/lib/android/sdk}"
PKG=app.combcode.scanner
echo "sdk.dir=$ANDROID_HOME" > local.properties
gradle :app:installDebug --no-daemon || exit 1
mkdir -p out
log() { echo "$(date +%T) $*" | tee -a out/play.txt; }
shot() { adb exec-out screencap -p > "out/$1.png"; adb shell uiautomator dump /sdcard/u.xml >/dev/null 2>&1; adb pull /sdcard/u.xml "out/$1.xml" >/dev/null 2>&1; }
alive() { P=$(adb shell pidof $PKG | tr -d '\r'); T=$(adb shell dumpsys activity activities | grep -m1 topResumedActivity | tr -d '\r'); log "$1 pid=[$P] top=[${T:-none}]"; }
tap_text() { python3 - "$1" <<'PY'
import re,subprocess,sys
import xml.etree.ElementTree as ET
pat=sys.argv[1]
subprocess.run(["adb","shell","uiautomator","dump","/sdcard/t.xml"],capture_output=True)
subprocess.run(["adb","pull","/sdcard/t.xml","/tmp/t.xml"],capture_output=True)
try: root=ET.parse("/tmp/t.xml").getroot()
except Exception as e: print("noparse"); sys.exit(1)
for n in root.iter("node"):
    t=(n.get("text") or "")+"|"+(n.get("content-desc") or "")
    if re.search(pat,t):
        m=re.findall(r"\d+",n.get("bounds"))
        x=(int(m[0])+int(m[2]))//2; y=(int(m[1])+int(m[3]))//2
        subprocess.run(["adb","shell","input","tap",str(x),str(y)]); print("tapped",pat,x,y); sys.exit(0)
print("notfound",pat); sys.exit(1)
PY
}
adb shell wm size 1080x2400; adb shell wm density 420; adb shell settings put global window_animation_scale 1; adb shell settings put global animator_duration_scale 1
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 0
adb logcat -c
# A: camera permission denied
adb shell pm revoke $PKG android.permission.CAMERA
adb shell am force-stop $PKG; adb shell am start -n $PKG/app.combcode.MainActivity; sleep 6; shot A_noperm; alive A_noperm
grep -c "Camera permission needed" out/A_noperm.xml | sed 's/^/A permission text count: /' | tee -a out/play.txt
# B: granted, scan screen
adb shell pm grant $PKG android.permission.CAMERA
adb shell am force-stop $PKG; adb shell am start -n $PKG/app.combcode.MainActivity; sleep 14; shot B_scan; alive B_scan
# C: rotation
adb shell cmd window user-rotation lock 1; sleep 5; shot C_land; alive C_land; adb shell wm size | tee -a out/play.txt
adb shell cmd window user-rotation lock 0; sleep 5; shot C_port; alive C_port
# D: background and resume
P0=$(adb shell pidof $PKG | tr -d '\r')
adb shell input keyevent KEYCODE_HOME; sleep 5; alive D_home
adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 5; shot D_resume; alive D_resume
P1=$(adb shell pidof $PKG | tr -d '\r'); log "D same process: [$P0] -> [$P1]"
# E: Create tab, typing, counter
W=$(adb shell wm size | grep -o '[0-9]*x[0-9]*' | tail -1); X=$(( ${W%x*} * 62 / 100 )); Y=$(( ${W#*x} * 93 / 100 )); XS=$(( ${W%x*} * 38 / 100 ))
adb shell input tap $X $Y; sleep 3; shot E_create; alive E_create
tap_text "Text or link" | tee -a out/play.txt; sleep 1
adb shell input text "hello%scomb%scode"; sleep 2; shot E_typed; alive E_typed
grep -o '[0-9]* characters[^"]*' out/E_typed.xml | head -2 | sed 's/^/E counter: /' | tee -a out/play.txt
# E2: rotation keeps the typed text?
adb shell cmd window user-rotation lock 1; sleep 5; shot E_land_typed; alive E_land_typed
grep -c "hello comb code" out/E_land_typed.xml | sed 's/^/E typed text present in landscape: /' | tee -a out/play.txt
adb shell cmd window user-rotation lock 0; sleep 5; shot E_port_again; grep -c "hello comb code" out/E_port_again.xml | sed 's/^/E typed text present after return to portrait: /' | tee -a out/play.txt
# F: every payload type
for lbl in "Wi-Fi" "Contact" "Phone" "SMS" "Email" "Location" "Event" "Text or link"; do
  case "$lbl" in SMS|Email|Location|Event) adb shell input swipe 900 400 150 400 200; sleep 1;; "Text or link") adb shell input swipe 150 400 950 400 200; adb shell input swipe 150 400 950 400 200; sleep 1;; esac
  tap_text "^$lbl" | tee -a out/play.txt; sleep 2; n=$(echo "$lbl" | tr -cd 'A-Za-z'); shot F_$n; alive F_$n
done
# G: result card from a demo read; Copy; Rescan
adb shell am force-stop $PKG; adb shell am start -n $PKG/app.combcode.MainActivity --es demo_result "https://getcombcode.github.io/"; sleep 9; shot G_result; alive G_result
tap_text "^Copy" | tee -a out/play.txt; sleep 2; shot G_copy; alive G_copy
tap_text "Rescan" | tee -a out/play.txt; sleep 3; shot G_rescan; alive G_rescan
# H: dark mode
adb shell cmd uimode night yes; sleep 3
adb shell am force-stop $PKG; adb shell am start -n $PKG/app.combcode.MainActivity; sleep 12; shot H_scan_dark; alive H_scan_dark
adb shell input tap $X $Y; sleep 3; shot H_create_dark; alive H_create_dark
adb shell am force-stop $PKG; adb shell am start -n $PKG/app.combcode.MainActivity --es demo_result "https://getcombcode.github.io/"; sleep 9; shot H_result_dark
adb shell cmd uimode night no
# I: back key from Create
adb shell am force-stop $PKG; adb shell am start -n $PKG/app.combcode.MainActivity; sleep 8; adb shell input tap $X $Y; sleep 2
adb shell input keyevent KEYCODE_BACK; sleep 3; shot I_back1; alive I_back1
adb shell input keyevent KEYCODE_BACK; sleep 3; alive I_back2
# J: errors
adb logcat -d -s AndroidRuntime:E ActivityManager:E > out/crash.log
grep -c "FATAL EXCEPTION\|ANR in" out/crash.log | sed 's/^/crash+ANR count: /' | tee -a out/play.txt
adb logcat -d | grep -i "StrictMode\|Skipped [0-9]* frames" | head -20 > out/frames.log
exit 0

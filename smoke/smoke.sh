#!/usr/bin/env bash
# Starts the app on an emulator with two paired commutes and prints screenshots into the log.
set -u
APP=fi.commuther

adb shell su 0 setprop persist.sys.timezone Europe/Helsinki || adb root
adb install -r app/build/outputs/apk/debug/app-debug.apk

cat > commutes.json <<'EOF'
[{"id":"a","name":"Morning commute","points":[[60.1841,24.8301],[60.1790,24.8700],[60.1900,24.9100],[60.1980,24.9400],[60.2046,24.9621]],"duration":40,"recurring":true,"days":[1,2,3,4,5,6,7],"start":0,"end":1439,"dates":[],"paired":"b"},
 {"id":"b","name":"Afternoon commute","points":[[60.2046,24.9621],[60.1980,24.9400],[60.1900,24.9100],[60.1790,24.8700],[60.1841,24.8301]],"duration":40,"recurring":true,"days":[1,2,3,4,5,6,7],"start":960,"end":1080,"dates":[],"paired":"a"}]
EOF
adb push commutes.json /data/local/tmp/commutes.json
adb shell run-as $APP mkdir -p files
adb shell run-as $APP cp /data/local/tmp/commutes.json files/commutes.json

shot() {
  sleep "${2:-4}"
  adb exec-out screencap -p > "$1.png"
  convert "$1.png" -resize 360x -quality 55 "$1.jpg"
  echo "SHOT-BEGIN $1"
  base64 -w 3000 "$1.jpg"
  echo "SHOT-END $1"
}

# Taps the middle of the first element showing exactly this text.
tap() {
  adb shell uiautomator dump /sdcard/ui.xml > /dev/null
  adb pull /sdcard/ui.xml ui.xml > /dev/null
  xy=$(python3 -I -c '
import re, sys, xml.etree.ElementTree as E
for n in E.parse("ui.xml").iter("node"):
    if n.get("text") == sys.argv[1]:
        a, b, c, d = map(int, re.findall(r"\d+", n.get("bounds")))
        print((a + c) // 2, (b + d) // 2)
        break
' "$1")
  if [ -z "$xy" ]; then echo "MISSING $1"; else adb shell input tap $xy; fi
}

adb logcat -c
adb shell am start -n $APP/.MainActivity
shot main 25
tap "📈"; shot graphs
tap "Return"
tap "›"; shot paired 8
tap "Route options"; shot options
tap "Return"
tap "My routes"; shot routes
tap "Add new commute  +"; shot add
tap "Choose start and finish"; sleep 6
adb shell input tap 300 800; sleep 2
adb shell input tap 750 1300; shot picked 12

echo "CRASHES:"
adb logcat -d -b crash

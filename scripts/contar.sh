#!/usr/bin/env bash
P=com.reiniertutoriales.vireobrowsertv
adb root; sleep 5; adb wait-for-device; adb install -g app.apk; adb logcat -G 8M
adb shell am start -W -n $P/.activity.main.MainActivity; sleep 60
for round in 1 2; do while read -r url; do
  adb shell am start -a android.intent.action.VIEW -d "$url" $P </dev/null >/dev/null; sleep 14
  for i in 1 2 3; do adb shell input swipe 960 900 960 200 300 </dev/null; sleep 1; done; sleep 3
  echo "@@ $round $url $(adb logcat -d -s Contadores:W </dev/null | grep hits= | tail -1 | sed 's/.*: //')"
done < scripts/sitios.txt; done
adb logcat -d -s Contadores:W | grep sinsitio | sed 's/.*sinsitio/@@ sinsitio/' | cut -c1-260 | sort | uniq -c | sort -rn | head -60

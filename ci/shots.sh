#!/bin/bash
# Runs on the CI host inside the emulator step. $1 = phone|tablet, $2 = ar|en
set -ex
DEV=$1; LANG_=$2; PKG=com.temzit.journal
mkdir -p shots
# Start at rotation 0, then ask for rotation 1. The phone (portrait at 0) must stay portrait; the tablet (Nexus 9, landscape at 0) must follow into portrait.
R0=0; R1=1
shot() { adb exec-out screencap -p > "shots/$1.png"; }
tap() { python3 ci/tap.py "$@"; }

adb install -r app-debug.apk
# screenshots are blocked by FLAG_SECURE unless the app's own option is on: set it for the test only
cat > prefs.xml <<XML
<?xml version='1.0' encoding='utf-8' standalone='yes' ?>
<map>
    <boolean name="allow_shots" value="true" />
    <string name="lang">${LANG_}</string>
</map>
XML
adb push prefs.xml /data/local/tmp/settings.xml
adb shell run-as $PKG mkdir -p shared_prefs
adb shell run-as $PKG cp /data/local/tmp/settings.xml shared_prefs/settings.xml
adb shell settings put system accelerometer_rotation 0
rotate() { adb shell settings put system accelerometer_rotation 0; adb shell wm user-rotation lock $1 || true; adb shell settings put system user_rotation $1; sleep 4; adb shell dumpsys window displays | grep -m2 -iE 'mCurrentRotation|rotation=' || true; }
rotate $R0

adb shell monkey -p $PKG -c android.intent.category.LAUNCHER 1
sleep 8
shot 01_intro_p1
tap btnNext; shot 02_intro_p2
tap btnNext; shot 03_intro_p3
tap btnNext; shot 04_intro_setup
tap btnNext; sleep 3
shot 05_home_empty

tap fab; sleep 2
shot 06_editor
tap editTitle
adb shell input text 'Morning%swalk'
sleep 1
adb shell input keyevent KEYCODE_BACK
sleep 1
shot 07_editor_typed
tap btnDone || adb shell input keyevent KEYCODE_BACK
sleep 3
shot 08_after_save

tap tabCalendar; shot 09_calendar
tap tabSettings; shot 11_settings
tap tabHome; shot 12_home

# rotation: phones must stay portrait, tablets may rotate
rotate $R1
shot 13_rotated_home
tap tabCalendar; shot 14_rotated_calendar
tap tabSettings; shot 15_rotated_settings

if [ "$DEV" = phone ]; then
  python3 ci/dims.py shots/01_intro_p1.png portrait
  python3 ci/dims.py shots/13_rotated_home.png portrait
  python3 ci/dims.py shots/14_rotated_calendar.png portrait
else
  # Nexus 9 is landscape at rotation 0: the tablet must follow the rotation request to portrait
  python3 ci/dims.py shots/12_home.png landscape
  python3 ci/dims.py shots/13_rotated_home.png portrait
  python3 ci/dims.py shots/14_rotated_calendar.png portrait
fi
rotate $R0

if [ "$DEV" = phone ] && [ "$LANG_" = ar ]; then
  # About shows the installed version, not a placeholder (the row is last, so scroll to it)
  tap tabSettings; sleep 1
  adb shell input swipe 540 1900 540 700 300; sleep 1
  adb shell input swipe 540 1900 540 700 300; sleep 1
  python3 ci/tap.py --text 'حول التطبيق' || true
  sleep 2
  shot 16_about_version
  adb shell input keyevent KEYCODE_BACK; sleep 1
  # an emoji picked from the full picker: the entry keeps it and the card shows it
  tap tabHome; sleep 1
  tap fab; sleep 2
  tap titleMood; sleep 3
  python3 ci/tap.py --text '😀' || true
  sleep 2
  shot 17_editor_custom_mood
  tap btnDone || adb shell input keyevent KEYCODE_BACK
  sleep 3
  shot 18_home_custom_mood
fi

tap tabSearch; sleep 1; shot 10_search

#!/bin/bash
# CI only: installs the built APK on an emulator, drives every screen through every screen
# and saves screenshots plus diagnostics into ./shots.
set -u
PKG=io.github.esesemdi.allquiz
OUT=shots
mkdir -p "$OUT"
N=0

shot() { N=$((N + 1)); adb exec-out screencap -p > "$OUT/$(printf '%02d' $N)-$1.png"; echo "shot $N $1"; }
dump() {
  local try
  for try in 1 2 3 4; do
    adb shell uiautomator dump /sdcard/ui.xml > /dev/null 2>&1
    adb exec-out cat /sdcard/ui.xml > ui.xml
    # A slow emulator sometimes shows "<some system app> isn't responding" on top of everything.
    # That dialog is a window of its own, so the dump of the app's window does not show it.
    if adb shell dumpsys window windows 2> /dev/null | grep -q "Application Not Responding"; then
      echo "dismissing a system not-responding dialog (Wait)" | tee -a "$OUT/notes.txt"
      adb shell input tap 400 1360
      sleep 3
      continue
    fi
    if grep -q "isn&apos;t responding\|isn't responding" ui.xml; then
      local xy
      if xy=$(python3 tools/ui_find.py ui.xml text Wait); then
        echo "dismissing a system not-responding dialog"
        adb shell input tap $xy
        sleep 3
        continue
      fi
    fi
    return 0
  done
}
# tap ATTR VALUE [CLASS] [INDEX]
tap() {
  dump
  local xy
  if xy=$(python3 tools/ui_find.py ui.xml "$@"); then
    adb shell input tap $xy
    echo "tap $* -> $xy"
    return 0
  fi
  echo "NOT FOUND: $*" | tee -a "$OUT/problems.txt"
  cp ui.xml "$OUT/notfound-$N.xml"
  return 1
}
find_xy() { dump; python3 tools/ui_find.py ui.xml "$@"; }
tap_if() {
  local xy
  if xy=$(find_xy "$@"); then adb shell input tap $xy; echo "tap $* -> $xy"; return 0; fi
  return 1
}
enter() { adb shell input keyevent 66; }
type_text() { adb shell input text "$1"; sleep 0.6; }
# answer_for: prints the answer to whichever known question is on screen ("" when none is)
answer_for() {
  dump
  python3 - <<'PY'
import re
xml = open("ui.xml", encoding="utf-8", errors="replace").read()
cards = {"Seven times seven": "49", "Half of three": "1.5", "Capital of France": "Paris", "Capital of Canada": "Ottawa", "Two plus two": "4",
         "Emergency squawk": "7700", "Radio failure squawk": "7600", "Colour of the sky": "blue"}
texts = re.findall(r'text="([^"]*)"', xml)
for q, a in cards.items():
    if q in texts:
        print(a)
        break
PY
}
on_screen() { dump; grep -q "text=\"$1\"" ui.xml; }

adb install -r allquiz.apk || exit 1
adb shell pm grant $PKG android.permission.RECORD_AUDIO
adb shell settings put global hide_error_dialogs 1
adb logcat -c
adb shell am start -W -n $PKG/.MainActivity
sleep 3
shot empty-list

# --- make a quiz by hand
tap text "New quiz"
sleep 2
type_text "Capitals"
shot new-quiz-dialog
tap text "Create"
sleep 3
shot new-card-empty
type_text "Capital%sof%sFrance"
tap class android.widget.EditText - 1
sleep 1
type_text "Paris"
tap text "+ Another accepted answer"
sleep 1
type_text "Paname"
shot new-card-filled
tap text "Save & next"
sleep 2
shot after-save-next
type_text "Capital%sof%sCanada"
tap class android.widget.EditText - 1
sleep 1
type_text "Ottawa"
tap text "Save"
sleep 3
shot quiz-two-cards

# --- add more by pasting
tap content-desc "More"
sleep 1
shot quiz-menu
tap text "Import cards"
sleep 1
tap text "Paste text"
sleep 2
type_text "Two%splus%stwo,4"; enter
type_text "Emergency%ssquawk,7700"; enter
type_text "Radio%sfailure%ssquawk,7600"; enter
type_text 'Colour%sof%sthe%ssky,blue\|azure'
sleep 1
shot paste-dialog
tap text "Next" || tap text "NEXT"
sleep 2
shot paste-confirm
tap text "Add" || tap text "ADD"
sleep 2
shot quiz-six-cards

# --- edit a card
tap text "Capital of Canada"
sleep 2
shot edit-card
tap content-desc "Back"
sleep 2

# --- play until done
tap text "Play"
sleep 3
shot play-first
i=0
wrong_done=0
override_done=0
while [ $i -lt 260 ]; do
  i=$((i + 1))
  if on_screen "Quiz complete"; then break; fi
  ans=$(answer_for)
  if [ -z "$ans" ]; then
    echo "no known question on screen at step $i" | tee -a "$OUT/problems.txt"
    cp ui.xml "$OUT/unknown-$i.xml"
    shot unknown
    break
  fi
  if [ $i -eq 3 ] && [ $wrong_done = 0 ]; then
    type_text "wrong"; enter; sleep 1
    shot wrong-answer
    wrong_done=1
    enter; sleep 1
    continue
  fi
  # the typo needs a text card: the number pad would refuse the extra letter
  if [ $i -ge 6 ] && [ $override_done = 0 ] && ! [[ "$ans" =~ ^[0-9]+$ ]]; then
    type_text "${ans}x"; enter; sleep 1
    shot typo-before-override
    tap text "I was right"
    sleep 1
    shot typo-overridden
    override_done=1
    enter; sleep 1
    continue
  fi
  type_text "$ans"; enter; sleep 0.8
  if [ $i -eq 2 ] || [ $i -eq 40 ]; then shot "correct-$i"; fi
  enter; sleep 0.8
  if [ $i -eq 20 ]; then
    # leave and come back mid-run: the run should continue where it was
    tap content-desc "Back"; sleep 2
    shot quiz-mid-run
    tap text "Continue"; sleep 2
  fi
done
echo "answered $i questions" | tee -a "$OUT/notes.txt"
shot done
tap text "Back to quiz"
sleep 2
shot quiz-after-done
tap content-desc "Back"
sleep 2
shot list-after-done

# --- import a pack of two quizzes, then the number pad and the mic
tap text "Import"
sleep 1
tap text "Paste text"
sleep 2
type_text "\\#\\#%sNumbers"; enter
type_text "Seven%stimes%sseven,49"; enter
type_text "Half%sof%sthree,1.5"; enter
type_text "\\#\\#%sWords"; enter
type_text "Opposite%sof%shot,cold"
sleep 1
tap text "Next" || tap text "NEXT"
sleep 2
shot pack-confirm
tap text "Import" || tap text "IMPORT"
sleep 3
shot list-after-pack
tap text "~Numb"
sleep 2
tap text "Play"
sleep 3
shot numbers-play
if ! adb shell dumpsys input_method | grep -q "mInputShown=true\|isInputViewShown=true"; then
  echo "KEYBOARD NOT SHOWN ON A NEW QUESTION" | tee -a "$OUT/problems.txt"
fi
ime=$(adb shell dumpsys input_method | grep -o "inputType=0x[0-9a-f]*" | tail -1)
echo "keyboard on a number card: $ime" | tee -a "$OUT/notes.txt"
case "$ime" in
  *0x2|*0x3002|*0x1002|*0x3) ;;
  *) echo "NUMBER PAD NOT SHOWN ($ime)" | tee -a "$OUT/problems.txt" ;;
esac
ans=$(answer_for)
type_text "$ans"; enter; sleep 1
shot numbers-answered
enter; sleep 1
tap content-desc "Answer by voice"
sleep 3
shot mic-tapped
dump; cp ui.xml "$OUT/mic.xml"
tap_if content-desc "Stop listening"
sleep 1
tap content-desc "Back"
sleep 2
tap content-desc "Back"
sleep 2
shot list-end

# --- flow mode: a quiz with two short checklists, timed because its name starts with "Red"
paste_red() {
  tap text "Import"; sleep 1
  tap text "Paste text"; sleep 2
  type_text "\\#\\#%sRed%stest"; enter
  type_text "Spin%s1,Power%sidle"; enter
  type_text "Spin%s2,Rudder%sopposite"; enter
  type_text "Fire%s1,Mixture%srich"; enter
  type_text "Fire%s2,Master%soff"; enter
  type_text "\\#\\#%sOther"; enter
  type_text "Opposite%sof%sup,down"
  sleep 1
  tap text "Next"; sleep 2
}
paste_red
tap text "Import" || true
sleep 3
tap text "~Red"
sleep 2
shot flow-quiz
tap text "Spin"
sleep 2
shot flow-first-step
enter; sleep 1
type_text "power%sidle"; enter; sleep 1
shot flow-new-step
enter; sleep 1
type_text "power%sidle"; enter; sleep 1
shot flow-after-step
type_text "wrong"; enter; sleep 1
shot flow-miss
enter; sleep 1
for s in "power%sidle" "rudder%sopposite" "power%sidle" "rudder%sopposite"; do type_text "$s"; enter; sleep 1; done
shot flow-full-run
type_text "power%sidle"; enter; sleep 1
type_text "rudder%sopposite"; enter; sleep 1
shot flow-clean
tap text "Again"
sleep 1
shot flow-timed
sleep 8
shot flow-too-slow
enter; sleep 0.3
adb shell input text "power%sidle"; enter; sleep 0.3
adb shell input text "rudder%sopposite"; enter; sleep 1
shot flow-timed-result
tap text "Done"
sleep 2
tap text "Fire"
sleep 2
tap text "I know this one"
sleep 1
type_text "mixture%srich"; enter; sleep 1
type_text "master%soff"; enter; sleep 1
tap text "Done"
sleep 2
shot flow-quiz-after
tap content-desc "Back"
sleep 2
shot list-with-drill
tap text "~drill"
sleep 1
shot drill
tap content-desc "Back"
sleep 2
paste_red
shot replace-dialog
tap text "Replace" || tap text "REPLACE"
sleep 3
shot list-after-replace

# --- diagnostics
adb logcat -d > logcat-all.txt 2>&1
grep -E "FATAL EXCEPTION|AndroidRuntime|$PKG" logcat-all.txt | grep -v AccessibilityNodeInfoDumper | cut -c1-400 | tail -300 > "$OUT/logcat.txt"
if grep -A12 "FATAL EXCEPTION" logcat-all.txt | grep -q "$PKG"; then
  echo "CRASH" | tee -a "$OUT/problems.txt"
  grep -B2 -A40 "FATAL EXCEPTION" logcat-all.txt | head -200 > "$OUT/crash.txt"
fi
ls -la "$OUT"
exit 0

adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
P=com.youssefsolh.personalwallet
adb logcat -c
adb shell am instrument -w -e class $(sed -n 3p .github/emulator.arguments | tr ' ' '\n' | sed "s/^/$P./" | paste -sd,) $P.test/$P.HiltTestRunner | tee /tmp/instrument.txt
grep -q "^OK (" /tmp/instrument.txt && exit 0
adb logcat -d | grep -E "AndroidRuntime|TestRunner|StrictMode|$P" | tail -150 | cut -c1-300
exit 1

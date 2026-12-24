app=app/build/outputs/apk/benchmarkRelease/app-benchmarkRelease.apk
benchmarks=baselineprofile/build/outputs/apk/benchmarkRelease/baselineprofile-benchmarkRelease.apk
what=$(sed -n 1p .github/emulator.arguments)
traces() {
  mkdir -p /tmp/traces/$1; folder=/sdcard/Android/media/com.youssefsolh.personalwallet.baselineprofile
  for name in $(adb shell ls $folder | tr -d '\r' | grep perfetto-trace | grep -E 'iter00[56]' | grep -E 'cold|warm'); do adb pull $folder/$name /tmp/traces/$1/ > /dev/null; done
}
if [ -d ../before ]; then
  echo "===== BEFORE ====="
  python3 scripts/measure.py ../before/$app $benchmarks $what
  traces before
  echo "===== AFTER ====="
fi
python3 scripts/measure.py $app $benchmarks $what; result=$?
traces after
if [ $result -ne 0 ]; then
  adb root; sleep 4
  pid=$(adb shell pidof com.youssefsolh.personalwallet)
  echo "== what the app is doing now"; adb shell top -H -b -n 1 -p $pid | head -25
  adb shell kill -3 $pid; sleep 4
  adb shell "cat /data/anr/\$(ls -t /data/anr | head -1)" | grep -vE "^  \| " | sed -n '/^"main"/,/^$/p' | head -70
fi
exit $result

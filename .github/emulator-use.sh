app=app/build/outputs/apk/benchmarkRelease/app-benchmarkRelease.apk
benchmarks=baselineprofile/build/outputs/apk/benchmarkRelease/baselineprofile-benchmarkRelease.apk
what=$(sed -n 1p .github/emulator.arguments)
traces() {
  mkdir -p /tmp/traces/$1; folder=/sdcard/Android/media/com.youssefsolh.personalwallet.baselineprofile
  for name in $(adb shell ls $folder | tr -d '\r' | grep perfetto-trace | grep -E 'iter00[56]' | grep -E 'cold|warm'); do adb pull $folder/$name /tmp/traces/$1/ > /dev/null; done
}
result=0
measure() {
  echo "===== $1: $3 ====="
  python3 scripts/measure.py $2 $benchmarks $3 || result=1
}
# A phone that has just been switched on is busy with itself. And who comes first should not matter, so they take turns
sleep 60
for word in places starts; do
  case "$what" in *$word*) ;; *) continue ;; esac
  for round in 1 2; do
    if [ -d ../before ]; then measure "BEFORE $round" ../before/$app $word; [ $word = starts ] && traces before; fi
    measure "AFTER $round" $app $word; [ $word = starts ] && traces after
    if [ $result -ne 0 ]; then
      adb root; sleep 4
      pid=$(adb shell pidof com.youssefsolh.personalwallet)
      echo "== what the app is doing now"; adb shell top -H -b -n 1 -p $pid | head -25
      adb shell kill -3 $pid; sleep 4
      adb shell "cat /data/anr/\$(ls -t /data/anr | head -1)" | grep -vE "^  \| " | sed -n '/^"main"/,/^$/p' | head -70
      exit 1
    fi
  done
done

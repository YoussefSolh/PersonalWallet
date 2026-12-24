app=app/build/outputs/apk/benchmarkRelease/app-benchmarkRelease.apk
benchmarks=baselineprofile/build/outputs/apk/benchmarkRelease/baselineprofile-benchmarkRelease.apk
what=$(sed -n 1p .github/emulator.arguments)
if [ -d ../before ]; then
  echo "===== BEFORE ====="
  python3 scripts/measure.py ../before/$app $benchmarks $what
  echo "===== AFTER ====="
fi
python3 scripts/measure.py $app $benchmarks $what

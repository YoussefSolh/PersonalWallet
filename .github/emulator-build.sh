set -e
sh gradlew :app:assembleBenchmarkRelease :baselineprofile:assembleBenchmarkRelease --console=plain
before=$(sed -n 2p .github/emulator.arguments)
if [ -n "$before" ]; then
  git worktree add ../before "$before"
  (cd ../before && sh gradlew :app:assembleBenchmarkRelease --console=plain)
fi

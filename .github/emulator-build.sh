set -e
sh gradlew :app:assembleBenchmarkRelease :baselineprofile:assembleBenchmarkRelease --console=plain
before=$(sed -n 2p .github/emulator.arguments)
if [ -n "$before" ]; then
  git worktree add ../before "$before"
  # The app as it was, measured with the tools of today
  for part in app/src/measured app/src/testShared baselineprofile app/build.gradle.kts build.gradle.kts settings.gradle.kts gradle/libs.versions.toml; do
    rm -rf ../before/$part && cp -r $part ../before/$part
  done
  (cd ../before && sh gradlew :app:assembleBenchmarkRelease --console=plain)
fi

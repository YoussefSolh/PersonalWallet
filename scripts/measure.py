#!/usr/bin/env python3
"""Measures the app on a connected emulator or phone, with the data of ten years in it, and prints tables.

  places   how long every place of the app takes that reads or writes much, in the app itself, and
           how long the screen stood still meanwhile (the main thread was busy)
  starts   from the tap on the icon until Home is there, and how smoothly a long list scrolls,
           without a baseline profile and with the one in the app

Numbers of an emulator say nothing about a phone. They are for comparing two builds on the same
one, right after each other. The app on the device is replaced and its data deleted.

Usage: python3 scripts/measure.py APP.apk BENCHMARKS.apk [places] [starts]
       after ./gradlew :app:assembleBenchmarkRelease :baselineprofile:assembleBenchmarkRelease
"""
import json
import statistics
import subprocess
import sys
import time

from emulator import CODE, PACKAGE, adb, install, prepare, print_log

BENCHMARKS = f"{CODE}.baselineprofile"
ROUNDS = 5
METRICS = {
    "timeToInitialDisplayMs": "until Home is there",
    "frameDurationCpuMs": "work for one frame",
    "frameOverrunMs": "frame too late by (below 0: in time)",
}


def places():
    """The activity that measures is only in this build. It writes one line for each place to the log."""
    # As on a phone that has had the app for a while: the code is compiled
    adb("shell", "cmd", "package", "compile", "-m", "speed", "-f", PACKAGE)
    adb("logcat", "-c")
    adb("shell", "am", "start", "-W", "-n", f"{PACKAGE}/{CODE}.measured.MeasureActivity", "--ei", "rounds", str(ROUNDS))
    deadline = time.time() + 20 * 60
    while time.time() < deadline:
        lines = [line.split("Measured: ", 1)[1].strip() for line in adb("logcat", "-d", "-v", "tag", "-s", "Measured").splitlines()
                 if "Measured: " in line]
        if any(line.startswith("failed") for line in lines):
            raise RuntimeError("\n".join(lines))
        if "done" in lines:
            return [line.split("|")[1:] for line in lines if line.startswith("place|")]
        time.sleep(3)
    raise RuntimeError("\n".join(lines + ["Measuring the places took too long"]))


def starts():
    """Runs the benchmarks of the module baselineprofile, and reads the file they leave."""
    output = adb(
        "shell", "am", "instrument", "-w",
        "-e", "androidx.benchmark.suppressErrors", "EMULATOR,UNLOCKED",
        "-e", "androidx.benchmark.enabledRules", "macrobenchmark",
        f"{BENCHMARKS}/androidx.test.runner.AndroidJUnitRunner", check=False, timeout=45 * 60)
    print("\n".join(line for line in output.splitlines() if line.strip())[-3000:], flush=True)
    if "OK (" not in output:
        raise RuntimeError("The benchmarks failed")
    folder = f"/sdcard/Android/media/{BENCHMARKS}"
    name = next(name for name in adb("shell", "ls", folder).split() if name.endswith("benchmarkData.json"))
    results = []
    for benchmark in json.loads(adb("shell", "cat", f"{folder}/{name}"))["benchmarks"]:
        profile = "with the profile" if benchmark["params"].get("withProfile", "true" in benchmark["name"]) in (True, "true") else "without"
        what = benchmark["name"].split("[")[0]
        for metric, meaning in METRICS.items():
            if metric in benchmark["metrics"]:
                runs = benchmark["metrics"][metric]["runs"]
                results.append([f"{what}, {profile}: {meaning}", statistics.median(runs), min(runs), max(runs)])
            elif metric in benchmark.get("sampledMetrics", {}):
                found = benchmark["sampledMetrics"][metric]
                results.append([f"{what}, {profile}: {meaning}", found["P50"], found["P90"], found["P99"]])
    return results


def table(heading, columns, rows):
    print(f"\n### {heading}\n\n| {' | '.join(columns)} |\n|{'---|' * len(columns)}")
    for row in rows:
        print("| " + " | ".join(f"{cell:.0f}" if isinstance(cell, float) else str(cell) for cell in row) + " |")
    print(flush=True)


def main(app, benchmarks, wanted):
    try:
        prepare()
        adb("uninstall", BENCHMARKS, check=False)
        install(app)
        if "places" in wanted:
            table("Places, in ms", ["Place", "Median", "Shortest", "Longest", "Screen stood still for"], places())
        if "starts" in wanted:
            install(benchmarks)
            table("Starts and scrolling, in ms", ["What", "Median", "Shortest (scrolling: 90 % below)", "Longest (scrolling: 99 % below)"], starts())
        return 0
    except (RuntimeError, subprocess.TimeoutExpired, StopIteration) as error:
        print(f"::error::Measuring failed: {error}")
        print_log()
        return 1


if __name__ == "__main__":
    if len(sys.argv) < 3:
        sys.exit(__doc__)
    sys.exit(main(sys.argv[1], sys.argv[2], sys.argv[3:] or ["places", "starts"]))

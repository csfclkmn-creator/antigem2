"""Measure one manual chat interaction without clearing phone stats or saving chat data."""

import argparse
import json
import math
import re
import subprocess
import time
from pathlib import Path


def shell(*args):
    return subprocess.check_output(["adb", "shell", *args], text=True, timeout=15)


def histogram(line):
    return {int(ms): int(n) for ms, n in re.findall(r"(\d+)ms=(\d+)", line)}


def snapshot(package):
    stats = shell("dumpsys", "gfxinfo", package)
    memory = shell("dumpsys", "meminfo", package)
    start = re.search(r"^Stats since: (\d+)", stats, re.M)
    jank = re.search(r"^Janky frames: (\d+)", stats, re.M)
    hist = re.search(r"^HISTOGRAM: (.+)", stats, re.M)
    if not (start and jank and hist):
        raise SystemExit(f"No frame data for {package}. Open its chat on the phone first.")
    gpu = re.search(r"^GPU HISTOGRAM: (.+)", stats, re.M)
    usage = {}
    for label in ("Java Heap", "Native Heap", "TOTAL PSS"):
        value = re.search(label + r":\s+(\d+)", memory)
        if value:
            usage[label] = int(value[1])
            print(f"{label}: {usage[label] / 1024:.1f} MiB")
    return start[1], int(jank[1]), histogram(hist[1]), histogram(gpu[1]) if gpu else {}, usage


def percentile(counts, fraction):
    target = math.ceil(sum(counts.values()) * fraction)
    for ms, n in sorted(counts.items()):
        target -= n
        if target <= 0:
            return ms


def interval(before, after):
    if before.keys() != after.keys():
        return None
    delta = {ms: after[ms] - n for ms, n in before.items()}
    total = sum(delta.values())
    if total == 0 or min(delta.values()) < 0:
        return None
    return {"samples": total, "median_ms": percentile(delta, .5), "p95_ms": percentile(delta, .95)}


def chat_metrics(since, until):
    # Never persist log lines. CHAT_PERF can include agent names, session IDs and URLs.
    for line in shell("logcat", "-d", "-v", "epoch", "-s", "CHAT_PERF").splitlines():
        if not re.match(r"^\s*\d+\.", line) or not since <= float(line.split()[0]) <= until:
            continue
        metric = re.search(r"\+(\d+)ms (FIRST FRAME|rows built)\b", line)
        stream = re.search(r"\bstream \d+s: emits=", line)
        if metric:
            event = {"stage": metric[2], "elapsed_ms": int(metric[1])}
            fields = line[metric.end():]
        elif stream:
            event = {"stage": "stream"}
            fields = line[stream.start():]
        else:
            continue
        for key, value, unit in re.findall(
            r"\b(msgs|rows|parses|builds|emits|heap|build|convert)=(\d+(?:[.,]\d+)?)(ms|MB)?", fields
        ):
            suffix = {"ms": "_ms", "MB": "_mib", "": ""}[unit]
            event[key + suffix] = int(value) if value.isdecimal() else float(value.replace(",", "."))
        yield event


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("package", choices=["ai.antidev", "ai.antigem", "ai.antigem.uiprobe", "io.github.mangi.eta"])
    parser.add_argument("--seconds", type=int, default=30)
    parser.add_argument("--record", type=Path, help="Save one numeric run as a new JSON file")
    parser.add_argument("--mode", choices=["baseline", "basic", "glass"])
    parser.add_argument("--workload", choices=["cold", "warm", "paging", "stream", "flings", "drawer", "menu"])
    parser.add_argument("--hz", type=float, help="Observed refresh rate for this interval")
    args = parser.parse_args()
    if args.seconds < 1:
        parser.error("Use a positive measurement interval")
    if args.hz is not None and (not math.isfinite(args.hz) or args.hz <= 0):
        parser.error("Use a positive refresh rate")
    if args.record:
        if not (args.mode and args.workload and args.hz):
            parser.error("--record needs --mode, --workload and --hz")
        if args.record.exists() or not args.record.parent.is_dir():
            parser.error("Choose a new file in an existing directory")
    start, old_jank, before, old_gpu, old_memory = snapshot(args.package)
    since = float(shell("date", "+%s.%N")) if args.package == "ai.antidev" else None
    print(f"Perform the test on {args.package} for {args.seconds} seconds now.", flush=True)
    time.sleep(args.seconds)
    until = float(shell("date", "+%s.%N")) if since is not None else None
    end, jank, after, new_gpu, new_memory = snapshot(args.package)
    if start != end or jank < old_jank:
        raise SystemExit("Frame counters restarted. Repeat the run.")
    frames = interval(before, after)
    if not frames:
        raise SystemExit("No valid new frame sample. Keep the chat visible and scroll during the run.")
    gpu = interval(old_gpu, new_gpu)
    print(f"{frames['samples']} frames, {jank - old_jank} janky, histogram median {frames['median_ms']} ms, "
          f"p95 {frames['p95_ms']} ms")
    if gpu:
        print(f"GPU histogram median {gpu['median_ms']} ms, p95 {gpu['p95_ms']} ms")
    events = list(chat_metrics(since, until)) if since is not None else []
    for event in events:
        print(event["stage"], *(f"{k}={v}" for k, v in event.items() if k != "stage"))
    if args.record:
        report = {
            "package": args.package, "mode": args.mode, "workload": args.workload,
            "requested_seconds": args.seconds, "refresh_hz": args.hz, "deadline_ms": 1000 / args.hz,
            "frame_histogram": frames, "janky_frames": jank - old_jank, "gpu_histogram": gpu,
            "before_kib": old_memory, "after_kib": new_memory, "chat_perf": events,
        }
        with args.record.open("x", encoding="utf-8") as output:
            json.dump(report, output, indent=2)
            output.write("\n")


if __name__ == "__main__":
    main()

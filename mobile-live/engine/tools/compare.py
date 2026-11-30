#!/usr/bin/env python3
"""Old engine (cv_service/src/cv_core.py) against the live engine, on the repo's labelled clips.

Both run single-threaded on the same decoded frames, already in memory, so neither is charged for
decoding. Rounds are interleaved and the median round is reported, because laptop clocks drift.

    pip install opencv-python-headless numpy
    cmake -S mobile-live/engine -B build -DCMAKE_BUILD_TYPE=Release && cmake --build build
    python mobile-live/engine/tools/compare.py build/nbn_run
"""
import json
import os
import statistics
import subprocess
import sys
import tempfile
import time

HERE = os.path.dirname(os.path.abspath(__file__))
REPO = os.path.abspath(os.path.join(HERE, "../../.."))
sys.path.insert(0, os.path.join(REPO, "cv_service", "src"))

import cv2  # noqa: E402
from cv_core import BasketballTracker  # noqa: E402

ROUNDS = 5
cv2.setNumThreads(1)


def old_engine(frames, rim, skip):
    """The same loop as server.py analyze_video. Returns shots, analysed frames, resize s, detect s."""
    scale = 640.0 / frames[0].shape[1]
    size = (640, int(frames[0].shape[0] * scale))
    tracker = BasketballTracker(tuple(int(v * scale) for v in rim[:2]), tuple(int(v * scale) for v in rim[2:]))
    target, skipped, n, resize, detect = skip, 0, 0, 0.0, 0.0
    for frame in frames:
        if skipped < target - 1:
            skipped += 1
            continue
        a = time.perf_counter()
        small = cv2.resize(frame, size)
        b = time.perf_counter()
        tracker.process_frame(small)
        c = time.perf_counter()
        resize += b - a
        detect += c - b
        n += 1
        target = skip if tracker.center is not None or skip == 1 else min(30, target + 2)
        skipped = 0
    return tracker.shots, n, resize, detect


def main():
    runner = os.path.abspath(sys.argv[1])
    testdata = os.path.join(HERE, "..", "testdata")
    spec = json.load(open(os.path.join(testdata, "clips.json")))
    clips = []
    with tempfile.TemporaryDirectory() as tmp:
        for name, clip in spec["clips"].items():
            path = os.path.join(testdata, spec["root"], name)
            cap = cv2.VideoCapture(path)
            fps, frames = cap.get(cv2.CAP_PROP_FPS), []
            while True:
                ok, frame = cap.read()
                if not ok:
                    break
                frames.append(frame)
            yuv = os.path.join(tmp, f"{len(clips)}.yuv")
            subprocess.run(["ffmpeg", "-v", "error", "-y", "-i", path, "-pix_fmt", "yuv420p", "-f", "rawvideo", yuv],
                           check=True)
            clips.append((name, clip, fps, frames, yuv))

        right = {}
        detect_us, total_us, new_us, p99 = [], [], [], []
        for _ in range(ROUNDS):
            n = sum_resize = sum_detect = 0
            new_sum = new_n = 0
            for name, clip, fps, frames, yuv in clips:
                for skip, label in ((6, "old, server default (1 in 6)"), (2, "old, showAngle (1 in 2)"),
                                    (1, "old, every frame")):
                    shots, k, resize, detect = old_engine(frames, clip["rim"], skip)
                    right.setdefault(label, {})[name] = shots == clip["shots"]
                    if skip == 1:
                        n, sum_resize, sum_detect = n + k, sum_resize + resize, sum_detect + detect
                h, w = frames[0].shape[:2]
                out = json.loads(subprocess.run(
                    [runner, yuv, str(w), str(h), str(fps), *map(str, clip["rim"]), "--repeat", "10"],
                    check=True, capture_output=True, text=True).stdout)
                right.setdefault("new, every frame", {})[name] = [s["made"] for s in out["shots"]] == clip["shots"]
                new_sum += out["mean_us"] * out["frames"]
                new_n += out["frames"]
                p99.append(out["p99_us"])
            detect_us.append(sum_detect / n * 1e6)
            total_us.append((sum_detect + sum_resize) / n * 1e6)
            new_us.append(new_sum / new_n)

    for label, results in right.items():
        print(f"{label:32s} {sum(results.values())}/{len(results)} clips right")
    old_detect, old_total, new = map(statistics.median, (detect_us, total_us, new_us))
    print(f"\nper frame, one thread, median of {ROUNDS} rounds")
    print(f"  old, detect only      {old_detect:8.1f} us   (range {min(detect_us):.0f}-{max(detect_us):.0f})")
    print(f"  old, resize + detect  {old_total:8.1f} us   (range {min(total_us):.0f}-{max(total_us):.0f})")
    print(f"  new, everything       {new:8.1f} us   (range {min(new_us):.1f}-{max(new_us):.1f}, p99 {max(p99):.1f})")
    print(f"  speed-up              {old_detect / new:8.0f}x detect only, {old_total / new:.0f}x like for like")


if __name__ == "__main__":
    main()

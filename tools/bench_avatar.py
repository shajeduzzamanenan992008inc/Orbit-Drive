"""Qt-free benchmark of the ultra avatar renderer.

    python tools/bench_avatar.py                 # a few head sizes, 1 thread vs auto threads
    python tools/bench_avatar.py --r 140 --frames 60 --threads 4

Prints the cost of one animated frame (pose + raster + per-pixel shading + composite) with the
cached static layer already built, which is what the HUD pays 30 times a second.
"""
from __future__ import annotations
import argparse, math, os, sys, time
from pathlib import Path
import numpy as np

sys.path.insert(0, str(Path(__file__).resolve().parents[1] / "core"))
from avatar_render import Renderer, FrameState, Look  # noqa: E402


def run(r, frames, threads):
    W, H = int(math.ceil(4.5 * r / 4)) * 4, int(math.ceil(3.55 * r / 4)) * 4
    rnd = Renderer(threads=threads)
    look = Look((0.0, 0.88, 1.0))
    rnd.render(FrameState(), W, H, W / 2, 1.2 * r, r, look)               # builds the static layer once
    rows = []
    for i in range(frames):
        fr = FrameState(yaw=0.22 * math.sin(i * 0.2), pitch=0.05 * math.sin(i * 0.13), mouth=0.5 + 0.5 * math.sin(i * 0.9),
                        wide=0.4 * math.sin(i * 0.3), brow=0.3, blink=1.0 if i % 40 == 0 else 0.0,
                        gaze=(0.4 * math.sin(i * 0.1), 0.0), amp=0.4 + 0.3 * math.sin(i * 0.5), scan=-1.0 + (i % 50) * 0.05, t=i / 30.0)
        rnd.render(fr, W, H, W / 2, 1.2 * r, r, look)
        rows.append(rnd.last_ms)
    m = {k: float(np.mean([x[k] for x in rows])) for k in rows[0]}
    return W, H, m


if __name__ == "__main__":
    ap = argparse.ArgumentParser()
    ap.add_argument("--r", type=float, nargs="*", default=[80, 120, 160, 200], help="head half-height(s) in pixels")
    ap.add_argument("--frames", type=int, default=30)
    ap.add_argument("--threads", type=int, default=None, help="shading threads (default: min(4, cpu count))")
    a = ap.parse_args()
    nt = a.threads if a.threads is not None else min(4, os.cpu_count() or 1)
    print(f"cpu cores: {os.cpu_count()}   shading threads: {nt}   (30 fps budget = 33 ms per frame)")
    print(f"{'r px':>5} {'canvas':>10} {'shaded px':>10} {'raster':>8} {'shade':>8} {'composite':>10} {'TOTAL ms':>9}")
    for r in a.r:
        W, H, m = run(r, a.frames, nt)
        print(f"{r:5.0f} {W:5d}x{H:<4d} {int(m['px']):10d} {m['raster']:8.1f} {m['shade']:8.1f} {m['composite']:10.1f} {m['total']:9.1f}")

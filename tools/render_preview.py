"""Render the avatar to PNG with the same code path the HUD uses (no Qt needed)."""
from __future__ import annotations
import sys, time
from pathlib import Path
import numpy as np
from PIL import Image

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "core"))
from avatar_render import Renderer, Frame, Look, Result, flatten  # noqa: E402


def studio_bg(W, H, cx=None, cy=None, rad=None):
    """Blue-grey studio backdrop like the reference: bright behind the head, dark corners."""
    cx = W * 0.5 if cx is None else cx
    cy = H * 0.40 if cy is None else cy
    rad = (max(W, H) * 0.80) if rad is None else rad
    y, x = np.mgrid[0:H, 0:W].astype(np.float32)
    d = np.sqrt((x - cx) ** 2 + ((y - cy) * 1.1) ** 2) / rad
    t = np.clip(1.0 - d, 0.0, 1.0) ** 1.25
    light = np.array([150, 170, 188], np.float32)
    dark = np.array([58, 70, 84], np.float32)
    return (dark + (light - dark) * t[..., None]) / 255.0


def over(rgba, bg):
    if isinstance(rgba, Result):
        return flatten(rgba, bg)
    a = rgba[..., 3:4].astype(np.float32) / 255.0
    rgb = rgba[..., :3].astype(np.float32) / 255.0
    return np.clip(rgb + bg * (1.0 - a), 0, 1)


def render_png(path, fr: Frame | None = None, W=709, H=534, cx=368, cy=193, r=153, look=None, bust=True,
               rnd: Renderer | None = None, with_bg=True, ss=1):
    rnd = rnd or Renderer(bust=bust)
    fr = fr or Frame()
    res = rnd.render(fr, W, H, cx, cy, r, look or Look((0.0, 0.88, 1.0)))
    img = flatten(res, studio_bg(W, H, cx, cy + 40) if with_bg else np.zeros((H, W, 3), np.float32))
    Image.fromarray((img * 255 + 0.5).astype(np.uint8)).save(path)
    return rnd, rnd.last_ms


if __name__ == "__main__":
    out = ROOT / "out"
    rnd, ms = render_png(out / "ultra_front.png")
    print({k: round(v, 1) if isinstance(v, float) else v for k, v in ms.items()})

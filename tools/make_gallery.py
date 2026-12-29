"""Render the preview gallery (stills) with the Qt-free renderer.  python tools/make_gallery.py [outdir]"""
from __future__ import annotations
import sys
from pathlib import Path
import numpy as np
from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parents[1]
sys.path.insert(0, str(ROOT / "core")); sys.path.insert(0, str(ROOT / "tools"))
from render_preview import Renderer, Frame, Look, flatten, studio_bg  # noqa: E402

OUT = Path(sys.argv[1]) if len(sys.argv) > 1 else ROOT / "out" / "gallery"
OUT.mkdir(parents=True, exist_ok=True)
REF = Path(sys.argv[2]) if len(sys.argv) > 2 else None      # optional: a reference image to compare against


def to_img(res, bg):
    return Image.fromarray((flatten(res, bg) * 255 + 0.5).astype(np.uint8))


def label(im, text):
    d = ImageDraw.Draw(im)
    d.rectangle((0, 0, im.width, 22), fill=(10, 16, 24))
    d.text((8, 5), text, fill=(190, 225, 240))
    return im


def main():
    rnd = Renderer(threads=1)
    look = Look((0.0, 0.88, 1.0))

    # 1. hero (2x the reference's size)
    W, H, r, cx, cy = 1418, 1068, 306, 736, 386
    res = rnd.render(Frame(amp=0.25), W, H, cx, cy, r, look)
    hero = to_img(res, studio_bg(W, H, cx, cy + 80)); hero.save(OUT / "01_hero_2x.png")

    # 2. side by side with the reference, same framing
    W2, H2, r2, cx2, cy2 = 709, 534, 153, 368, 193
    res2 = Renderer(threads=1).render(Frame(amp=0.25), W2, H2, cx2, cy2, r2, look)
    mine = to_img(res2, studio_bg(W2, H2, cx2, cy2 + 40))
    if REF is not None and REF.exists():
        ref = Image.open(REF).convert("RGB")
        s = Image.new("RGB", (W2 * 2, H2 + 22))
        s.paste(label(ref.copy().crop((0, 0, W2, H2)).resize((W2, H2)), "reference (uploaded)").crop((0, 0, W2, 22)), (0, 0)) if False else None
        s.paste(ref, (0, 22)); s.paste(mine, (W2, 22))
        d = ImageDraw.Draw(s); d.rectangle((0, 0, W2 * 2, 22), fill=(10, 16, 24))
        d.text((8, 5), "reference (uploaded)", fill=(190, 225, 240)); d.text((W2 + 8, 5), "ultra avatar (this renderer)", fill=(190, 225, 240))
        s.save(OUT / "02_compare_reference.png")
    mine.save(OUT / "02b_ultra_reference_size.png")

    # 3. face close-ups: neutral / open / wide / round / yaw
    Wc, Hc, rc, cxc, cyc = 900, 900, 520, 450, 330
    tiles = []
    for name, fr in (("neutral", Frame()), ("mouth open", Frame(mouth=0.9)), ("wide /i/", Frame(mouth=0.6, wide=0.9)),
                     ("round /u/", Frame(mouth=0.7, wide=-0.9)), ("turned 0.35", Frame(yaw=0.35)), ("blink", Frame(blink=1.0))):
        t = to_img(rnd.render(fr, Wc, Hc, cxc, cyc, rc, look), studio_bg(Wc, Hc, cxc, cyc)).crop((160, 120, 740, 760))
        tiles.append(label(t, name))
    sheet = Image.new("RGB", (580 * 3, 640 * 2))
    for i, t in enumerate(tiles):
        sheet.paste(t, ((i % 3) * 580, (i // 3) * 640))
    sheet.save(OUT / "03_face_closeups.png")

    # 4. full-figure animation poses
    Wa, Ha, ra, cxa, cya = 709, 534, 153, 368, 193
    tiles = []
    for name, fr in (("neutral", Frame()), ("speaking", Frame(mouth=0.8, wide=0.3, brow=0.5, amp=0.7)),
                     ("looking right", Frame(yaw=-0.3, gaze=(0.8, 0.0))), ("looking left, brow up", Frame(yaw=0.3, brow=1.0, gaze=(-0.8, 0.0))),
                     ("thinking (gaze aside)", Frame(pitch=-0.12, brow=-0.3, gaze=(0.7, 0.4))), ("blink", Frame(blink=1.0)),
                     ("sleepy lids", Frame(lids=0.25, pitch=0.12)), ("energised + scan", Frame(amp=1.0, scan=-0.5))):
        t = to_img(rnd.render(fr, Wa, Ha, cxa, cya, ra, look), studio_bg(Wa, Ha, cxa, cya + 40)).crop((120, 10, 620, 534))
        tiles.append(label(t, name))
    sheet = Image.new("RGB", (500 * 4, 524 * 2))
    for i, t in enumerate(tiles):
        sheet.paste(t, ((i % 4) * 500, (i // 4) * 524))
    sheet.save(OUT / "04_animation_poses.png")

    # 5. theme colours (what the HueWheel does)
    tiles = []
    for name, col in (("cyan", (0.0, 0.88, 1.0)), ("magenta", (1.0, 0.18, 0.78)), ("amber", (1.0, 0.62, 0.08)), ("green", (0.2, 1.0, 0.45))):
        rr = Renderer(threads=1)
        t = to_img(rr.render(Frame(amp=0.3), 709, 534, 368, 193, 153, Look(col)), studio_bg(709, 534, 368, 233)).crop((90, 10, 650, 534))
        tiles.append(label(t, "theme: " + name))
    sheet = Image.new("RGB", (560 * 4, 524))
    for i, t in enumerate(tiles):
        sheet.paste(t, (i * 560, 0))
    sheet.save(OUT / "05_theme_colours.png")
    print("gallery written to", OUT)


if __name__ == "__main__":
    main()

#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
OMEGA NEXUS PRIME - animated SVG asset generator  (v2 "Arc Core")
=================================================================
Pure Python 3 (standard library only).

    python tools/generate_assets.py          # default theme "arc": plasma cyan + solar gold on black
    python tools/generate_assets.py neon     # cyan / violet / magenta
    python tools/generate_assets.py gold     # black + gold

Writes self-contained animated SVGs into ../assets/.
Every file uses SMIL animation only: no JavaScript, no external fonts and no
external images. That is what keeps them animating when they are embedded with
<img> or Markdown on GitHub, GitLab, Gitea and most docs sites.
Edit the BRANDING block below and re-run to restyle the whole pack.
"""
from __future__ import annotations

import math
import random
import sys
from pathlib import Path
from xml.etree import ElementTree as ET

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "assets"

# ───────────────────────────── BRANDING (edit me) ─────────────────────────────
LINE_1 = "OMEGA NEXUS"
LINE_2 = "PRIME"
FULL_NAME = "OMEGA NEXUS PRIME"
SUBTITLE = "A self-evolving AI core that thinks, learns and connects."
TAGLINES = [
    "One core. Infinite evolution.",
    "Self-evolving neural intelligence.",
    "Built in Python, powered by Omega.",
    "AI core online. Nexus synced.",
]
MODULES = ["Sense", "Memory", "Reason", "Learn", "Create", "Act"]
BRAIN_TAGS = ["Reasoning", "Memory", "Perception"]
STAGES = [  # (number, title, verb)
    ("01", "SPARK", "Awaken"),
    ("02", "NEURAL", "Learn"),
    ("03", "NEXUS", "Connect"),
    ("04", "PRIME", "Optimize"),
    ("05", "OMEGA", "Transcend"),
]

# ───────────────────────────── themes ─────────────────────────────
# E1/E2/E3 = main energy colours, ACC = accent (the "prime" colour), BG* = background depth.
THEMES = {
    "arc": dict(E1="#2be8ff", E2="#3b82ff", E3="#1b4fe0", ACC="#ffc54d", ACC_L="#fff0c2", ACC_D="#e8892a",
                ICE="#cdf8ff", BG0="#010208", BG1="#040a1c", BG2="#07142f", BG3="#0b1d4a"),
    "neon": dict(E1="#22e6ff", E2="#8b5cf6", E3="#ff3df2", ACC="#ffd36b", ACC_L="#fff1c2", ACC_D="#f0a030",
                 ICE="#d6f6ff", BG0="#02030a", BG1="#050816", BG2="#0a1030", BG3="#160b3a"),
    "gold": dict(E1="#ffc54d", E2="#ff9a2e", E3="#d9661a", ACC="#4fe6ff", ACC_L="#d7fbff", ACC_D="#1fb7d6",
                 ICE="#fff1d0", BG0="#050301", BG1="#0d0804", BG2="#1a1007", BG3="#2c1908"),
}
E1 = E2 = E3 = ACC = ACC_L = ACC_D = ICE = BG0 = BG1 = BG2 = BG3 = ""
WHITE = "#ffffff"
BRAND_STOPS = []


def apply_theme(name):
    global E1, E2, E3, ACC, ACC_L, ACC_D, ICE, BG0, BG1, BG2, BG3, BRAND_STOPS
    t = THEMES[name]
    E1, E2, E3, ACC, ACC_L, ACC_D = t["E1"], t["E2"], t["E3"], t["ACC"], t["ACC_L"], t["ACC_D"]
    ICE, BG0, BG1, BG2, BG3 = t["ICE"], t["BG0"], t["BG1"], t["BG2"], t["BG3"]
    BRAND_STOPS = [(0, E1), (0.5, E2), (1, E3)]


apply_theme("arc")
SANS = "'Segoe UI','Helvetica Neue',Helvetica,Arial,'Noto Sans','DejaVu Sans',sans-serif"
MONO = "'SFMono-Regular',Consolas,'Liberation Mono',Menlo,'DejaVu Sans Mono',monospace"


# ───────────────────────────── tiny SVG toolkit ─────────────────────────────
def n(x, d=2):
    s = f"{x:.{d}f}"
    if "." in s:
        s = s.rstrip("0").rstrip(".")
    return "0" if s in ("-0", "") else s


def esc(s):
    return s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")


def tag(name, children="", **kw):
    a = []
    for k, v in kw.items():
        if v is None:
            continue
        k = k.rstrip("_").replace("_", "-")
        if isinstance(v, float):
            v = n(v, 3)
        a.append(f'{k}="{v}"')
    attrs = (" " + " ".join(a)) if a else ""
    return f"<{name}{attrs}>{children}</{name}>" if children else f"<{name}{attrs}/>"


def g(children, **kw):
    return tag("g", children, **kw)


EASE = "0.42 0 0.58 1"


def _kt(k):
    return ";".join(n(x, 4) for x in k)


def _vals(values):
    return ";".join(n(v, 3) if isinstance(v, (int, float)) else str(v) for v in values)


def anim(attr, values, dur, begin=0, ease=False, kt=None, repeat="indefinite", fill=None, mode=None):
    k = len(values)
    if ease and kt is None:
        kt = [i / (k - 1) for i in range(k)]
    a = f'<animate attributeName="{attr}" values="{_vals(values)}" dur="{n(dur)}s" begin="{n(begin)}s"'
    if kt is not None:
        a += f' keyTimes="{_kt(kt)}"'
    if ease:
        sp = ease if isinstance(ease, str) else EASE
        a += ' calcMode="spline" keySplines="' + ";".join([sp] * (k - 1)) + '"'
    if mode:
        a += f' calcMode="{mode}"'
    if repeat:
        a += f' repeatCount="{repeat}"'
    if fill:
        a += f' fill="{fill}"'
    return a + "/>"


def anim_t(typ, values, dur, begin=0, ease=False, kt=None, repeat="indefinite", fill=None):
    k = len(values)
    if ease and kt is None:
        kt = [i / (k - 1) for i in range(k)]
    joined = ";".join(values)
    a = (f'<animateTransform attributeName="transform" type="{typ}" values="{joined}" '
         f'dur="{n(dur)}s" begin="{n(begin)}s"')
    if kt is not None:
        a += f' keyTimes="{_kt(kt)}"'
    if ease:
        sp = ease if isinstance(ease, str) else EASE
        a += ' calcMode="spline" keySplines="' + ";".join([sp] * (k - 1)) + '"'
    if repeat:
        a += f' repeatCount="{repeat}"'
    if fill:
        a += f' fill="{fill}"'
    return a + "/>"


def rot(dur, cx=0, cy=0, rev=False, begin=0):
    a, b = (360, 0) if rev else (0, 360)
    return (f'<animateTransform attributeName="transform" type="rotate" from="{a} {n(cx)} {n(cy)}" '
            f'to="{b} {n(cx)} {n(cy)}" dur="{n(dur)}s" begin="{n(begin)}s" repeatCount="indefinite"/>')


def motion(path, dur, begin=0):
    return f'<animateMotion path="{path}" dur="{n(dur)}s" begin="{n(begin)}s" repeatCount="indefinite"/>'


def doc(p, W, H, title, desc, defs, body):
    return (
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        f'<svg xmlns="http://www.w3.org/2000/svg" width="{W}" height="{H}" viewBox="0 0 {W} {H}" '
        f'role="img" aria-labelledby="{p}t {p}d">\n'
        f'<title id="{p}t">{esc(title)}</title>\n<desc id="{p}d">{esc(desc)}</desc>\n'
        f'<defs>{defs}</defs>\n{body}\n</svg>\n'
    )


# ───────────────────── stroke font (chamfered, geometric, vector) ─────────────────────
# Letters are drawn as paths, so the wordmark looks identical on every OS and can
# "draw itself" with stroke-dashoffset. Cap height = 14 units.
_G = {}


def _gl(ch, w, *strokes):
    _G[ch] = (w, [list(s) for s in strokes])


_gl("A", 10, [(0, 14), (0, 3), (3, 0), (7, 0), (10, 3), (10, 14)], [(0, 8), (10, 8)])
_gl("B", 10, [(0, 0), (7, 0), (10, 3), (10, 5), (8, 7), (10, 9), (10, 11), (7, 14), (0, 14), (0, 0)], [(0, 7), (8, 7)])
_gl("C", 10, [(10, 3), (7, 0), (3, 0), (0, 3), (0, 11), (3, 14), (7, 14), (10, 11)])
_gl("D", 10, [(0, 0), (7, 0), (10, 3), (10, 11), (7, 14), (0, 14), (0, 0)])
_gl("E", 10, [(10, 0), (0, 0), (0, 14), (10, 14)], [(0, 7), (8, 7)])
_gl("F", 10, [(10, 0), (0, 0), (0, 14)], [(0, 7), (8, 7)])
_gl("G", 10, [(10, 3), (7, 0), (3, 0), (0, 3), (0, 11), (3, 14), (7, 14), (10, 11), (10, 8), (5, 8)])
_gl("H", 10, [(0, 0), (0, 14)], [(10, 0), (10, 14)], [(0, 7), (10, 7)])
_gl("I", 0, [(0, 0), (0, 14)])
_gl("J", 10, [(10, 0), (10, 11), (7, 14), (3, 14), (0, 11)])
_gl("K", 10, [(0, 0), (0, 14)], [(10, 0), (1, 7.4)], [(3.2, 5.8), (10, 14)])
_gl("L", 10, [(0, 0), (0, 14), (10, 14)])
_gl("M", 12, [(0, 14), (0, 0), (6, 8), (12, 0), (12, 14)])
_gl("N", 10, [(0, 14), (0, 0), (10, 14), (10, 0)])
_gl("O", 10, [(0, 3), (3, 0), (7, 0), (10, 3), (10, 11), (7, 14), (3, 14), (0, 11), (0, 3)])
_gl("P", 10, [(0, 14), (0, 0), (7, 0), (10, 3), (10, 6), (7, 9), (0, 9)])
_gl("Q", 10, [(0, 3), (3, 0), (7, 0), (10, 3), (10, 11), (7, 14), (3, 14), (0, 11), (0, 3)], [(6, 10), (10.5, 14.5)])
_gl("R", 10, [(0, 14), (0, 0), (7, 0), (10, 3), (10, 6), (7, 9), (0, 9)], [(5, 9), (10, 14)])
_gl("S", 10, [(10, 3), (7, 0), (3, 0), (0, 3), (0, 5), (3, 7), (7, 7), (10, 9), (10, 11), (7, 14), (3, 14), (0, 11)])
_gl("T", 10, [(0, 0), (10, 0)], [(5, 0), (5, 14)])
_gl("U", 10, [(0, 0), (0, 11), (3, 14), (7, 14), (10, 11), (10, 0)])
_gl("V", 10, [(0, 0), (5, 14), (10, 0)])
_gl("W", 14, [(0, 0), (3.5, 14), (7, 6), (10.5, 14), (14, 0)])
_gl("X", 10, [(0, 0), (10, 14)], [(10, 0), (0, 14)])
_gl("Y", 10, [(0, 0), (5, 7), (10, 0)], [(5, 7), (5, 14)])
_gl("Z", 10, [(0, 0), (10, 0), (0, 14), (10, 14)])
_gl("0", 10, [(0, 3), (3, 0), (7, 0), (10, 3), (10, 11), (7, 14), (3, 14), (0, 11), (0, 3)])
_gl("1", 6, [(0, 4), (3, 0), (3, 14)], [(0, 14), (6, 14)])
_gl("2", 10, [(0, 3), (3, 0), (7, 0), (10, 3), (10, 5), (0, 14), (10, 14)])
_gl("3", 10, [(0, 0), (10, 0), (5, 6.5), (7, 6.5), (10, 9), (10, 11), (7, 14), (3, 14), (0, 11)])
_gl("4", 10, [(8, 14), (8, 0), (0, 9), (10, 9)])
_gl("5", 10, [(10, 0), (0, 0), (0, 6), (7, 6), (10, 9), (10, 11), (7, 14), (3, 14), (0, 11)])
_gl("6", 10, [(9, 0), (3, 0), (0, 3), (0, 11), (3, 14), (7, 14), (10, 11), (10, 9), (7, 6.5), (0, 6.5)])
_gl("7", 10, [(0, 0), (10, 0), (4, 14)])
_gl("8", 10, [(3, 0), (7, 0), (10, 2), (10, 5), (7, 7), (3, 7), (0, 5), (0, 2), (3, 0)],
            [(3, 7), (7, 7), (10, 9), (10, 12), (7, 14), (3, 14), (0, 12), (0, 9), (3, 7)])
_gl("9", 10, [(1, 14), (7, 14), (10, 11), (10, 3), (7, 0), (3, 0), (0, 3), (0, 5), (3, 7.5), (10, 7.5)])
_gl(" ", 6)
_gl("-", 8, [(0, 7), (8, 7)])


def layout(text, track):
    x, out = 0.0, []
    for i, ch in enumerate(text.upper()):
        w, strokes = _G.get(ch, _G[" "])
        for st in strokes:
            out.append((i, [(px + x, py) for px, py in st]))
        x += w + track
    return out, max(x - track, 0.0)


def text_units(text, track):
    return layout(text, track)[1]


def _d(pts):
    closed = len(pts) > 3 and pts[0] == pts[-1]
    use = pts[:-1] if closed else pts
    return "M" + "L".join(f"{n(x)} {n(y)}" for x, y in use) + ("Z" if closed else "")



# ───────────────────────────── shared geometry ─────────────────────────────
OMEGA_D = "M-31 21.7H-11A27 27 0 1 1 11 21.7H31"


def _arc(r, a0, a1):
    x0, y0 = r * math.cos(math.radians(a0)), r * math.sin(math.radians(a0))
    x1, y1 = r * math.cos(math.radians(a1)), r * math.sin(math.radians(a1))
    large = 1 if (a1 - a0) % 360 > 180 else 0
    return f"M{n(x0)} {n(y0)}A{n(r)} {n(r)} 0 {large} 1 {n(x1)} {n(y1)}"


def _hex(r):
    return " ".join(
        f"{n(r * math.cos(math.radians(-90 + 60 * i)))},{n(r * math.sin(math.radians(-90 + 60 * i)))}"
        for i in range(6))


def glyphs(text, x, y, scale, track, sw_px, color, anchor="start", opacity=None):
    """Plain-colour stroke text. (x, y) = top of the cap box."""
    strokes, total = layout(text, track)
    w = total * scale
    x0 = x - (w / 2 if anchor == "middle" else w if anchor == "end" else 0)
    body = "".join(tag("path", d=_d(pts)) for _, pts in strokes)
    return g(body, transform=f"translate({n(x0)} {n(y)}) scale({n(scale, 4)})", fill="none", stroke=color,
             stroke_width=n(sw_px / scale, 3), stroke_linecap="round", stroke_linejoin="round", opacity=opacity), w


def common_defs(p):
    return (
        f'<linearGradient id="{p}brand" x1="0" y1="0" x2="1" y2="1">'
        f'<stop offset="0" stop-color="{E1}"/><stop offset=".55" stop-color="{E2}"/>'
        f'<stop offset="1" stop-color="{E3}"/></linearGradient>'
        f'<linearGradient id="{p}goldg" x1="0" y1="0" x2="0" y2="1">'
        f'<stop offset="0" stop-color="{ACC_L}"/><stop offset=".5" stop-color="{ACC}"/>'
        f'<stop offset="1" stop-color="{ACC_D}"/></linearGradient>'
        f'<radialGradient id="{p}core"><stop offset="0" stop-color="#ffffff"/>'
        f'<stop offset=".12" stop-color="{ACC_L}" stop-opacity=".96"/>'
        f'<stop offset=".3" stop-color="{ACC}" stop-opacity=".6"/>'
        f'<stop offset=".58" stop-color="{E1}" stop-opacity=".22"/>'
        f'<stop offset="1" stop-color="{E1}" stop-opacity="0"/></radialGradient>'
        f'<radialGradient id="{p}bloom"><stop offset="0" stop-color="{E1}" stop-opacity=".45"/>'
        f'<stop offset=".35" stop-color="{E2}" stop-opacity=".2"/>'
        f'<stop offset="1" stop-color="{E3}" stop-opacity="0"/></radialGradient>'
        f'<linearGradient id="{p}ray" gradientUnits="userSpaceOnUse" x1="40" y1="0" x2="150" y2="0">'
        f'<stop offset="0" stop-color="{E1}" stop-opacity=".5"/><stop offset="1" stop-color="{E1}" stop-opacity="0"/></linearGradient>'
        f'<radialGradient id="{p}h1"><stop offset="0" stop-color="{E1}" stop-opacity=".7"/><stop offset="1" stop-color="{E1}" stop-opacity="0"/></radialGradient>'
        f'<radialGradient id="{p}h2"><stop offset="0" stop-color="{ACC}" stop-opacity=".75"/><stop offset="1" stop-color="{ACC}" stop-opacity="0"/></radialGradient>'
        f'<radialGradient id="{p}glass" cx=".5" cy=".38" r=".75"><stop offset="0" stop-color="#0b1c40"/>'
        f'<stop offset="1" stop-color="#01040f"/></radialGradient>'
        f'<linearGradient id="{p}flare" gradientUnits="userSpaceOnUse" x1="-30" y1="0" x2="30" y2="0">'
        f'<stop offset="0" stop-color="{ACC_L}" stop-opacity="0"/><stop offset=".5" stop-color="#ffffff"/>'
        f'<stop offset="1" stop-color="{ACC_L}" stop-opacity="0"/></linearGradient>'
    )


# ───────────────────────────── emblem ─────────────────────────────
def _satellite(p, r, dur, rev, col, size):
    tails = ""
    for a0, a1, op, w in ((14, 0, 0.9, size), (28, 14, 0.5, size * 0.75), (44, 28, 0.22, size * 0.55)):
        path = _arc(r, a1, a0) if rev else _arc(r, -a0, -a1)
        tails += tag("path", d=path, fill="none", stroke=col, stroke_opacity=op, stroke_width=w,
                     stroke_linecap="round")
    halo = "h2" if col == ACC else "h1"
    head = (tag("circle", cx=r, cy=0, r=size * 3.2, fill=f"url(#{p}{halo})")
            + tag("circle", cx=r, cy=0, r=size, fill=col))
    return g(tails + head + rot(dur, rev=rev))


def _flare(p, size, dur=14):
    """Two crossed light streaks that slowly turn - the 'sun' in the core."""
    l1 = tag("line", x1=-30, y1=0, x2=30, y2=0, stroke=f"url(#{p}flare)", stroke_width=1.7, stroke_linecap="round")
    l2 = tag("line", x1=-30, y1=0, x2=30, y2=0, stroke=f"url(#{p}flare)", stroke_width=1.7, stroke_linecap="round",
             transform="rotate(90)")
    return g(g(l1 + l2 + rot(dur)), transform=f"scale({n(size / 30, 3)})")


def _zap(r0, r1, a0, a1, rnd):
    pts = []
    steps = 7
    for k in range(steps + 1):
        t = k / steps
        rr = r0 + (r1 - r0) * t
        a = math.radians(a0 + (a1 - a0) * t)
        j = 0 if k in (0, steps) else rnd.uniform(-3.4, 3.4)
        pts.append((rr * math.cos(a) - j * math.sin(a), rr * math.sin(a) + j * math.cos(a)))
    return "M" + "L".join(f"{n(x)} {n(y)}" for x, y in pts)


def emblem(p, detail=5, omega=None):
    """Arc-reactor Omega emblem centred on (0,0): body radius ~100, bloom and rays reach ~170.
    detail 1..5 adds layers: sun, glass dome + rings, bezel + arcs, rays/orbits/lightning, omega glyph."""
    show_omega = (detail >= 5) if omega is None else omega
    rnd = random.Random(7)
    o = [tag("circle", anim("opacity", [0.7, 1, 0.7], 4, ease=True), r=165, fill=f"url(#{p}bloom)")]
    if detail >= 4:
        rays = ""
        for i in range(24):
            ln, w = (150, 2.2) if i % 2 == 0 else (116, 1.6)
            rays += tag("path", d=f"M40 0L{ln} {-w}L{ln} {w}Z", transform=f"rotate({i * 15})")
        o.append(g(g(rays, fill=f"url(#{p}ray)") + rot(90)))
    if detail >= 3:
        o.append(tag("circle", r=98, fill="none", stroke=E1, stroke_opacity=0.5, stroke_width=1.4))
        o.append(g(tag("circle", r=92, pathLength=360, fill="none", stroke=f"url(#{p}brand)", stroke_width=4,
                       stroke_dasharray="16 2") + rot(50, rev=True)))
    if detail >= 4:
        d = ""
        for i in range(90):
            a = math.radians(i * 4)
            r0 = 79 if i % 5 == 0 else 83
            d += f"M{n(r0 * math.cos(a))} {n(r0 * math.sin(a))}L{n(87 * math.cos(a))} {n(87 * math.sin(a))}"
        o.append(g(tag("path", d=d, fill="none", stroke=ICE, stroke_opacity=0.45, stroke_width=1) + rot(140)))
    if detail >= 3:
        arcs = "".join(tag("path", d=_arc(74, a, a + 38)) for a in range(0, 360, 60))
        o.append(g(g(arcs, fill="none", stroke=E1, stroke_opacity=0.16, stroke_width=16, stroke_linecap="round")
                   + g(arcs, fill="none", stroke=f"url(#{p}brand)", stroke_width=7, stroke_linecap="round")
                   + rot(16)))
    if detail >= 2:
        o.append(g(tag("circle", r=62, fill="none", stroke=E1, stroke_opacity=0.5, stroke_width=1,
                       stroke_dasharray="1.5 4.5", stroke_linecap="round") + rot(30, rev=True)))
    if detail >= 4:
        o.append(_satellite(p, 58, 5, False, ACC, 3.4))
        o.append(_satellite(p, 84, 9, True, E1, 2.4))
        for i in range(3):
            o.append(tag("circle",
                         anim("r", [48, 104], 4.5, begin=-i * 1.5)
                         + anim("opacity", [0, 0.55, 0], 4.5, begin=-i * 1.5, kt=[0, 0.12, 1]),
                         r=48, fill="none", stroke=E1, stroke_width=1.3, opacity=0))
        for k in range(6):
            a0 = rnd.uniform(0, 360)
            zap = _zap(49, 72, a0, a0 + rnd.uniform(-40, 40), rnd)
            dur = rnd.uniform(2.4, 5.0)
            b = -rnd.uniform(0, dur)
            fl = anim("opacity", [0, 0, 1, 0, 0.7, 0, 0], dur, begin=b, kt=[0, 0.45, 0.48, 0.52, 0.56, 0.62, 1])
            o.append(tag("path", fl, d=zap, fill="none", stroke=E1, stroke_width=4, stroke_opacity=0.35,
                         stroke_linejoin="round", opacity=0))
            o.append(tag("path", fl, d=zap, fill="none", stroke="#ffffff", stroke_width=1.3,
                         stroke_linejoin="round", opacity=0))
        for k in range(16):
            rr, dur = rnd.uniform(52, 94), rnd.uniform(5, 16)
            o.append(g(tag("circle", cx=rr, cy=0, r=rnd.uniform(0.8, 2.0), fill=rnd.choice([E1, ICE, ACC, WHITE]))
                       + rot(dur, rev=rnd.random() < 0.5, begin=-rnd.uniform(0, dur))))
    o.append(g(tag("circle", r=52, fill=f"url(#{p}core)") + anim_t("scale", ["0.9", "1.12", "0.9"], 3.2, ease=True)))
    if detail >= 2:
        o.append(tag("circle", r=46, fill=f"url(#{p}glass)", fill_opacity=0.9, stroke=f"url(#{p}brand)", stroke_width=2))
        o.append(tag("circle", r=42, fill="none", stroke=ACC, stroke_opacity=0.45, stroke_width=0.8))
        o.append(tag("path", d=_arc(38, 205, 300), fill="none", stroke="#ffffff", stroke_opacity=0.22,
                     stroke_width=2, stroke_linecap="round"))
        o.append(tag("circle", r=40, fill=f"url(#{p}core)", fill_opacity=0.55))
    if show_omega:
        draw = anim("stroke-dashoffset", [1.05, 1.05, 0], 2.6, kt=[0, 0.4, 1], repeat=None, fill="freeze")
        omega_svg = (
            tag("path", anim("opacity", [0.25, 0.55, 0.25], 3.2, ease=True), d=OMEGA_D, fill="none", stroke=ACC,
                stroke_width=13, stroke_linecap="round", stroke_linejoin="round")
            + tag("path", draw, d=OMEGA_D, pathLength=1, stroke_dasharray="1 2", stroke_dashoffset=0, fill="none",
                  stroke=f"url(#{p}goldg)", stroke_width=6.6, stroke_linecap="round", stroke_linejoin="round")
            + tag("path", draw, d=OMEGA_D, pathLength=1, stroke_dasharray="1 2", stroke_dashoffset=0, fill="none",
                  stroke="#ffffff", stroke_opacity=0.9, stroke_width=1.8, stroke_linecap="round",
                  stroke_linejoin="round")
            + tag("circle", anim("r", [16, 24, 16], 2.2, ease=True), cx=0, cy=-3, r=18, fill=ACC, fill_opacity=0.3)
            + tag("circle", cx=0, cy=-3, r=6, fill=ACC_L)
            + tag("circle", cx=0, cy=-3, r=3, fill="#ffffff")
            + g(_flare(p, 26), transform="translate(0 -3)")
            + g(tag("circle", cx=14, cy=-3, r=1.8, fill="#ffffff") + tag("circle", cx=-14, cy=-3, r=1.4, fill=E1)
                + rot(2.8, 0, -3))
        )
        o.append(g(omega_svg, transform="translate(0 3) scale(0.95)"))
    else:
        o.append(tag("circle", anim("r", [10, 14, 10], 2.2, ease=True), r=11, fill=ACC, fill_opacity=0.35))
        o.append(tag("circle", r=6, fill=ACC_L))
        o.append(tag("circle", r=3, fill="#ffffff"))
        o.append(_flare(p, 42))
    return g("".join(o))


# ───────────────────────────── backdrop ─────────────────────────────
def _stars(W, H, count, r, golden=True):
    cols = [WHITE, ICE, E1, ACC_L] if golden else [WHITE, ICE, E1]
    out = []
    for _ in range(count):
        x, y = r.uniform(0, W), r.uniform(0, H)
        d = r.uniform(2.5, 7)
        o = r.uniform(0.35, 0.95)
        out.append(tag("circle", anim("opacity", [n(o), 0.08, n(o)], d, begin=-r.uniform(0, d)),
                       cx=x, cy=y, r=r.uniform(0.4, 1.5), fill=r.choice(cols)))
    return "".join(out)


def _motes(W, H, count, r, top=None):
    cols = [E1, ICE, ACC, ACC_L]
    out = []
    top = H * 0.35 if top is None else top
    for _ in range(count):
        x, y = r.uniform(0, W), r.uniform(top, H)
        dur = r.uniform(6, 12)
        b = -r.uniform(0, dur)
        dx, dist = r.uniform(-24, 24), r.uniform(70, 190)
        out.append(tag("circle",
                       anim_t("translate", ["0 0", f"{n(dx)} {n(-dist)}"], dur, begin=b)
                       + anim("opacity", [0, 0.9, 0], dur, begin=b, kt=[0, 0.2, 1]),
                       cx=x, cy=y, r=r.uniform(0.8, 2.2), fill=r.choice(cols), opacity=0))
    return "".join(out)


def _grid(W, H, step=40, dur=16):
    d = "".join(f"M{x} {-step}V{H + step}" for x in range(-step, W + step + 1, step))
    d += "".join(f"M{-step} {y}H{W + step}" for y in range(-step, H + step + 1, step))
    return g(tag("path", d=d, fill="none", stroke=E1, stroke_width=1, stroke_opacity=0.35)
             + anim_t("translate", ["0 0", f"{step} {step}"], dur))


def _floor(p, W, H, hy, vx=None):
    """Tron-style perspective floor: converging lines plus rows rushing towards the viewer."""
    vx = W / 2 if vx is None else vx
    defs = (
        f'<linearGradient id="{p}ff" gradientUnits="userSpaceOnUse" x1="0" y1="{hy}" x2="0" y2="{H}">'
        f'<stop offset="0" stop-color="#000"/><stop offset=".3" stop-color="#fff"/><stop offset="1" stop-color="#fff"/></linearGradient>'
        f'<mask id="{p}fm" maskUnits="userSpaceOnUse" x="0" y="{hy}" width="{W}" height="{H - hy}">'
        f'<rect x="0" y="{hy}" width="{W}" height="{H - hy}" fill="url(#{p}ff)"/></mask>'
        f'<linearGradient id="{p}hz" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="{W}" y2="0">'
        f'<stop offset="0" stop-color="{E1}" stop-opacity="0"/><stop offset=".5" stop-color="{E1}"/>'
        f'<stop offset="1" stop-color="{E1}" stop-opacity="0"/></linearGradient>'
        f'<linearGradient id="{p}hg" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{E1}" stop-opacity="0"/>'
        f'<stop offset=".62" stop-color="{E1}" stop-opacity=".3"/><stop offset="1" stop-color="{E1}" stop-opacity="0"/></linearGradient>'
    )
    vd = "".join(f"M{n(vx)} {n(hy)}L{n(vx + k * 170)} {H}" for k in range(-16, 17))
    rows, cnt, per = "", 9, 4.5
    for j in range(cnt):
        b = -j * per / cnt
        rows += tag("path",
                    anim_t("translate", ["0 0", f"0 {H - hy}"], per, begin=b, ease="0.6 0.05 1 0.55")
                    + anim("stroke-opacity", [0, 0.9, 0.9], per, begin=b, kt=[0, 0.12, 1])
                    + anim("stroke-width", [0.6, 2.6], per, begin=b, ease="0.6 0.05 1 0.55"),
                    d=f"M0 {hy}H{W}", fill="none", stroke=E1, stroke_opacity=0.9, stroke_width=1)
    body = (
        tag("rect", x=0, y=hy - 70, width=W, height=100, fill=f"url(#{p}hg)")
        + g(tag("path", d=vd, fill="none", stroke=E1, stroke_opacity=0.4, stroke_width=1) + rows,
            mask=f"url(#{p}fm)")
        + tag("path", d=f"M0 {hy}H{W}", stroke=f"url(#{p}hz)", stroke_width=8, stroke_opacity=0.2, fill="none")
        + tag("path", d=f"M0 {hy}H{W}", stroke=f"url(#{p}hz)", stroke_width=1.6, fill="none")
    )
    return defs, body


def scene(p, W, H, rx, seed, content, stars_n=70, motes_n=10, grid=True, glow=None, floor=None, scan=True,
          brackets=False, star_h=None):
    """Dark plate + glows + (floor | grid) + stars + motes + scanline + vignette + border.
    Returns (defs, body)."""
    r = random.Random(seed)
    defs = (
        f'<clipPath id="{p}clip"><rect width="{W}" height="{H}" rx="{rx}"/></clipPath>'
        f'<linearGradient id="{p}bg" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{BG0}"/>'
        f'<stop offset=".6" stop-color="{BG1}"/><stop offset="1" stop-color="{BG2}"/></linearGradient>'
        f'<linearGradient id="{p}bd" x1="0" y1="0" x2="1" y2="1"><stop offset="0" stop-color="{E1}" stop-opacity=".85"/>'
        f'<stop offset=".5" stop-color="{ACC}" stop-opacity=".6"/><stop offset="1" stop-color="{E2}" stop-opacity=".85"/></linearGradient>'
        f'<linearGradient id="{p}scan" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{E1}" stop-opacity="0"/>'
        f'<stop offset=".5" stop-color="{E1}" stop-opacity=".13"/><stop offset="1" stop-color="{E1}" stop-opacity="0"/></linearGradient>'
        f'<radialGradient id="{p}vg" cx=".5" cy=".5" r=".78"><stop offset=".6" stop-color="#000" stop-opacity="0"/>'
        f'<stop offset="1" stop-color="#000" stop-opacity=".65"/></radialGradient>'
        f'<radialGradient id="{p}gf" cx=".5" cy=".5" r=".75"><stop offset="0" stop-color="#fff"/>'
        f'<stop offset="1" stop-color="#000"/></radialGradient>'
        f'<mask id="{p}gm"><rect width="{W}" height="{H}" fill="url(#{p}gf)"/></mask>'
    )
    bg = tag("rect", width=W, height=H, fill=f"url(#{p}bg)")
    for i, (gx, gy, grx, gry, col, op) in enumerate(glow or []):
        defs += (f'<radialGradient id="{p}gl{i}"><stop offset="0" stop-color="{col}" stop-opacity="{op}"/>'
                 f'<stop offset="1" stop-color="{col}" stop-opacity="0"/></radialGradient>')
        bg += tag("ellipse", anim("opacity", [0.75, 1, 0.75], r.uniform(5, 8), ease=True), cx=gx, cy=gy, rx=grx, ry=gry,
                  fill=f"url(#{p}gl{i})")
    if floor is not None:
        fdefs, fbody = _floor(p, W, H, floor)
        defs += fdefs
        bg += fbody
    elif grid:
        bg += g(_grid(W, H), mask=f"url(#{p}gm)", opacity=0.5)
    bg += _stars(W, star_h or H, stars_n, r)
    bg += _motes(W, H, motes_n, r, top=(floor or H * 0.35) - 120 if floor else None)
    fx = ""
    if scan:
        fx += tag("rect", anim("y", [-90, H], 7.5), x=0, y=-90, width=W, height=90, fill=f"url(#{p}scan)", opacity=0.8)
    fx += tag("rect", width=W, height=H, fill=f"url(#{p}vg)")
    border = tag("rect", x=0.75, y=0.75, width=W - 1.5, height=H - 1.5, rx=rx, fill="none", stroke=f"url(#{p}bd)",
                 stroke_width=1.5)
    if brackets:
        m, ln = 16, 26
        for sx, sy, cx_, cy_ in ((1, 1, m, m), (-1, 1, W - m, m), (1, -1, m, H - m), (-1, -1, W - m, H - m)):
            border += tag("path", d=f"M{cx_} {cy_ + sy * ln}V{cy_}H{cx_ + sx * ln}", fill="none", stroke=ACC,
                          stroke_opacity=0.8, stroke_width=2.2, stroke_linecap="round", stroke_linejoin="round")
    return defs, g(bg + content + fx, clip_path=f"url(#{p}clip)") + border


def _orbit(p, cx, cy, rx, ry, tilt, dur, col, begin=0.0):
    d = f"M{n(cx - rx)} {n(cy)}A{n(rx)} {n(ry)} 0 0 1 {n(cx + rx)} {n(cy)}A{n(rx)} {n(ry)} 0 0 1 {n(cx - rx)} {n(cy)}"
    ring = tag("path", d=d, fill="none", stroke=col, stroke_opacity=0.3, stroke_width=1.2, stroke_dasharray="2 7",
               stroke_linecap="round")
    dots = ""
    for k in (0, 0.5):
        dots += g(tag("circle", r=16, fill=f"url(#{p}{'h2' if col == ACC else 'h1'})") + tag("circle", r=3.4, fill="#ffffff")
                  + motion(d, dur, begin - k * dur) + anim("opacity", [1, 1], 1), opacity=0)
    return g(ring + dots, transform=f"rotate({tilt} {n(cx)} {n(cy)})")


# ───────────────────────────── neon-tube wordmark ─────────────────────────────
def neon_text(text, x, y, *, width, track, p, split=None, sw=6.0, delay=0.4, stagger=0.07, draw=0.8,
              flow=10.0, blur=5.0):
    """Vector neon tube lettering: soft glow + coloured tube + white-hot core, drawn on stroke by stroke.
    Letters with index >= split use the accent (gold) tube. (x, y) = top-left of the cap box.
    Returns (svg, defs, width_px, cap_height_px)."""
    strokes, total = layout(text, track)
    s = width / total
    split_x = total
    if split is not None:
        xs_ = [px for i, pts in strokes if i >= split for px, _ in pts]
        split_x = min(xs_) if xs_ else total
    flow_a = (anim("x1", [0, 2 * split_x], flow) + anim("x2", [split_x, 3 * split_x], flow)) if flow else ""
    defs = (
        f'<linearGradient id="{p}na" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="{n(split_x)}" y2="0" spreadMethod="reflect">'
        f'<stop offset="0" stop-color="{E1}"/><stop offset=".55" stop-color="{E2}"/><stop offset="1" stop-color="{E1}"/>'
        f'{flow_a}</linearGradient>'
        f'<linearGradient id="{p}nb" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="0" y2="14">'
        f'<stop offset="0" stop-color="{ACC_L}"/><stop offset=".5" stop-color="{ACC}"/>'
        f'<stop offset="1" stop-color="{ACC_D}"/></linearGradient>'
        f'<filter id="{p}nf" x="-6%" y="-70%" width="112%" height="240%"><feGaussianBlur stdDeviation="{n(blur)}"/></filter>'
    )

    def paths(sel):
        out = []
        for i, pts in strokes:
            if not sel(i):
                continue
            t0 = delay + i * stagger
            tot = t0 + draw
            a = anim("stroke-dashoffset", [1.05, 1.05, 0], tot, kt=[0, t0 / tot, 1], repeat=None, fill="freeze")
            out.append(tag("path", a, d=_d(pts), pathLength=1, stroke_dasharray="1 2", stroke_dashoffset=0))
        return "".join(out)

    pa = paths(lambda i: split is None or i < split)
    pb = paths(lambda i: split is not None and i >= split)

    def layer(col_a, col_b, wpx, op=None):
        inner = (g(pa, stroke=col_a) if pa else "") + (g(pb, stroke=col_b) if pb else "")
        return g(inner, fill="none", stroke_width=n(wpx / s, 3), stroke_linecap="round", stroke_linejoin="round",
                 opacity=op)

    def wrap(inner):
        return g(inner, transform=f"translate({n(x)} {n(y)}) scale({n(s, 4)})")

    glow = g(wrap(layer(f"url(#{p}na)", f"url(#{p}nb)", sw + 7, 0.65)) + anim("opacity", [0.55, 0.9, 0.55], 3.8, ease=True),
             filter=f"url(#{p}nf)")
    body = wrap(layer(f"url(#{p}na)", f"url(#{p}nb)", sw))
    core = wrap(layer("#ffffff", "#ffffff", max(sw * 0.3, 1.3), 0.9))
    return glow + body + core, defs, width, 14 * s


# ───────────────────────────── banner ─────────────────────────────
def _conduit(p, x, y0, y1, i):
    d = f"M{x} {y0}V{y1}"
    return (
        f'<linearGradient id="{p}cd{i}" gradientUnits="userSpaceOnUse" x1="0" y1="{y0}" x2="0" y2="{y1}">'
        f'<stop offset="0" stop-color="{E1}" stop-opacity="0"/><stop offset=".5" stop-color="{E1}" stop-opacity=".8"/>'
        f'<stop offset="1" stop-color="{ACC}" stop-opacity=".9"/></linearGradient>',
        tag("path", d=d, fill="none", stroke=f"url(#{p}cd{i})", stroke_width=1.4)
        + tag("path", d=d, fill="none", stroke=f"url(#{p}cd{i})", stroke_width=7, stroke_opacity=0.14)
        + g(tag("circle", r=11, fill=f"url(#{p}h1)") + tag("circle", r=2.6, fill="#ffffff") + motion(d, 3.4, -i * 1.2)
            + anim("opacity", [0, 1, 1, 0], 3.4, begin=-i * 1.2, kt=[0, 0.12, 0.88, 1]), opacity=0)
        + tag("polygon", points=f"{x},{y1 - 7} {x + 5},{y1} {x},{y1 + 7} {x - 5},{y1}", fill=ACC),
    )


def banner():
    p, W, H = "bn-", 1280, 480
    hy, tw = 316, 1060
    title, td, _, cap = neon_text(FULL_NAME, (W - tw) / 2, 356, width=tw, track=5, p=p + "t",
                                  split=len(LINE_1) + 1, sw=8.2, delay=0.7)
    cd0, cs0 = _conduit(p, 88, 70, hy, 0)
    cd1, cs1 = _conduit(p, 1192, 70, hy, 1)
    defs = (common_defs(p) + td + cd0 + cd1
            + f'<radialGradient id="{p}pool"><stop offset="0" stop-color="{E1}" stop-opacity=".5"/>'
              f'<stop offset="1" stop-color="{E1}" stop-opacity="0"/></radialGradient>'
            + f'<linearGradient id="{p}sc" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{BG0}" stop-opacity="0"/>'
              f'<stop offset=".5" stop-color="{BG0}" stop-opacity=".78"/><stop offset="1" stop-color="{BG0}" stop-opacity="0"/></linearGradient>')
    pool = tag("ellipse", anim("opacity", [0.6, 1, 0.6], 3.6, ease=True), cx=640, cy=hy + 8, rx=330, ry=36,
               fill=f"url(#{p}pool)")
    orbits = _orbit(p, 640, 196, 590, 90, -5, 14, E1) + _orbit(p, 640, 196, 480, 64, 7, 11, ACC, begin=-3)
    core = g(emblem(p, 5), transform="translate(640 176) scale(1.5)")
    labels = (
        tag("circle", anim("opacity", [1, 0.2, 1], 1.8), cx=48, cy=48, r=3.6, fill="#5dffb0")
        + tag("text", "Core online", x=62, y=53, font_family=SANS, font_size=14, font_weight=600, fill=WHITE,
              fill_opacity=0.9)
        + tag("text", "Python", x=1236, y=53, font_family=SANS, font_size=14, font_weight=600, fill=ACC_L,
              text_anchor="end")
        + tag("circle", cx=1170, cy=48, r=3.6, fill=ACC)
    )
    sub = tag("text", esc(SUBTITLE), x=640, y=452, font_family=SANS, font_size=17, fill=ICE, fill_opacity=0.82,
              text_anchor="middle", letter_spacing=0.6)
    content = (pool + orbits + cs0 + cs1 + core
               + tag("rect", x=0, y=338, width=W, height=96, fill=f"url(#{p}sc)") + title + sub + labels)
    sd, body = scene(p, W, H, 26, 3, content, stars_n=75, motes_n=16, floor=hy, brackets=True, star_h=hy - 10,
                     glow=[(640, 190, 640, 300, E2, 0.28), (640, 176, 240, 200, ACC, 0.10)])
    return doc(p, W, H, f"{FULL_NAME} banner", SUBTITLE, defs + sd, body)


# ───────────────────────────── logo (horizontal lock-up) ─────────────────────────────
def logo():
    p, W, H = "lg-", 1040, 280
    s1 = 640 / text_units(LINE_1, 5)
    t1, d1, _, cap = neon_text(LINE_1, 336, 66, width=640, track=5, p=p + "a", sw=6.8, delay=0.6)
    t2, d2, _, _ = neon_text(LINE_2, 336, 66 + cap + 24, width=text_units(LINE_2, 9) * s1, track=9, p=p + "b", split=0,
                             sw=6.8, delay=1.5)
    emb = g(emblem(p, 5), transform="translate(160 140)")
    sep = (f'<linearGradient id="{p}sp" gradientUnits="userSpaceOnUse" x1="0" y1="52" x2="0" y2="228">'
           f'<stop offset="0" stop-color="{E1}" stop-opacity="0"/><stop offset=".5" stop-color="{E1}" stop-opacity=".8"/>'
           f'<stop offset="1" stop-color="{ACC}" stop-opacity="0"/></linearGradient>')
    content = emb + tag("line", x1=296, y1=52, x2=296, y2=228, stroke=f"url(#{p}sp)", stroke_width=1.4) + t1 + t2
    sd, body = scene(p, W, H, 34, 5, content, stars_n=40, motes_n=8, grid=True,
                     glow=[(160, 140, 300, 240, E2, 0.3), (160, 140, 120, 120, ACC, 0.1)])
    return doc(p, W, H, f"{FULL_NAME} logo", SUBTITLE, common_defs(p) + d1 + d2 + sep + sd, body)


# ───────────────────────────── logo mark (square) ─────────────────────────────
def logo_mark():
    p, W, H = "lm-", 512, 512
    emb = g(emblem(p, 5), transform="translate(256 256) scale(2.18)")
    sd, body = scene(p, W, H, 112, 9, emb, stars_n=40, motes_n=8, glow=[(256, 256, 300, 300, E2, 0.3)])
    return doc(p, W, H, f"{FULL_NAME} emblem", "Animated AI-core Omega emblem", common_defs(p) + sd, body)


# ───────────────────────────── icon (favicon-size) ─────────────────────────────
def icon():
    p, W, H = "ic-", 128, 128
    emb = g(emblem(p, 3, omega=True), transform="translate(64 64) scale(0.58)")
    sd, body = scene(p, W, H, 30, 4, emb, stars_n=6, motes_n=0, grid=False, scan=False,
                     glow=[(64, 64, 80, 80, E2, 0.3)])
    return doc(p, W, H, f"{FULL_NAME} icon", "Animated Omega icon", common_defs(p) + sd, body)
# ───────────────────────────── AI brain ─────────────────────────────
# Side-profile brain outline (frontal lobe on the left), drawn in a ~540 x 360 box.
BRAIN_SEGS = [
    ("M", (30, 188)),
    ("C", (22, 120), (84, 38), (200, 28)),
    ("C", (262, 14), (350, 12), (412, 46)),
    ("C", (466, 76), (514, 124), (512, 178)),
    ("C", (511, 214), (494, 236), (466, 243)),
    ("C", (488, 272), (468, 312), (420, 315)),
    ("C", (386, 317), (358, 296), (352, 270)),
    ("C", (350, 296), (346, 318), (341, 338)),
    ("L", (305, 340)),
    ("C", (302, 322), (298, 296), (296, 274)),
    ("C", (262, 280), (216, 282), (180, 264)),
    ("C", (152, 250), (142, 232), (118, 226)),
    ("C", (78, 220), (36, 224), (30, 188)),
]
SULCI = [
    "M150 238C205 226 262 212 334 172",
    "M298 20C288 62 270 98 248 140",
    "M432 52C420 96 428 134 452 170",
    "M206 252C250 244 300 240 342 246",
    "M52 152C100 130 150 118 214 112",
    "M70 98C122 82 172 76 228 72",
    "M120 200C160 180 200 170 238 168",
    "M360 100C380 130 380 160 372 196",
    "M300 120C330 104 372 100 404 112",
    "M396 296C420 302 448 292 470 268",
    "M378 280C408 288 436 278 456 258",
]


def _brain_d():
    out = ""
    for seg in BRAIN_SEGS:
        if seg[0] in ("M", "L"):
            out += f"{seg[0]}{seg[1][0]} {seg[1][1]}"
        else:
            out += "C" + " ".join(f"{a} {b}" for a, b in seg[1:])
    return out + "Z"


def _brain_poly():
    pts, cur = [], None
    for seg in BRAIN_SEGS:
        if seg[0] in ("M", "L"):
            cur = seg[1]
            pts.append(cur)
        else:
            _, c1, c2, e = seg
            for k in range(1, 25):
                t = k / 24
                a, b, c, d = (1 - t) ** 3, 3 * (1 - t) ** 2 * t, 3 * (1 - t) * t ** 2, t ** 3
                pts.append((a * cur[0] + b * c1[0] + c * c2[0] + d * e[0], a * cur[1] + b * c1[1] + c * c2[1] + d * e[1]))
            cur = e
    return pts


def _inside(pt, poly):
    x, y, c = pt[0], pt[1], False
    for i in range(len(poly)):
        x1, y1 = poly[i]
        x2, y2 = poly[(i + 1) % len(poly)]
        if (y1 > y) != (y2 > y) and x < (x2 - x1) * (y - y1) / (y2 - y1) + x1:
            c = not c
    return c


def _edge_dist(pt, poly):
    best = 1e9
    for i in range(len(poly)):
        ax, ay = poly[i]
        bx, by = poly[(i + 1) % len(poly)]
        dx, dy = bx - ax, by - ay
        t = max(0.0, min(1.0, ((pt[0] - ax) * dx + (pt[1] - ay) * dy) / ((dx * dx + dy * dy) or 1)))
        best = min(best, math.hypot(pt[0] - (ax + t * dx), pt[1] - (ay + t * dy)))
    return best


def _hex2rgb(h):
    return tuple(int(h[i:i + 2], 16) for i in (1, 3, 5))


def _mix(stops, t):
    for (p0, c0), (p1, c1) in zip(stops, stops[1:]):
        if t <= p1:
            u = (t - p0) / (p1 - p0) if p1 > p0 else 0
            a, b = _hex2rgb(c0), _hex2rgb(c1)
            return "#%02x%02x%02x" % tuple(round(a[k] + (b[k] - a[k]) * u) for k in range(3))
    return stops[-1][1]




# ───────────────────────────── AI core (hub & modules) ─────────────────────────────
def ai_core():
    p, W, H = "ac-", 800, 800
    c0, R = 400, 292
    sweep = ""
    for a0, op in ((-44, 0.05), (-24, 0.08), (-10, 0.12)):
        x0, y0 = 190 * math.cos(math.radians(a0)), 190 * math.sin(math.radians(a0))
        sweep += tag("path", d=f"M0 0L{n(x0)} {n(y0)}A190 190 0 0 1 190 0Z", fill=E1, fill_opacity=op)
    sweep += tag("line", x1=50, y1=0, x2=190, y2=0, stroke=E1, stroke_opacity=0.75, stroke_width=1.6, stroke_linecap="round")
    sweep = g(g(sweep + rot(8)), transform=f"translate({c0} {c0})")
    ticks = ""
    for i in range(120):
        a = math.radians(i * 3)
        r0 = 348 if i % 5 == 0 else 353
        ticks += (f"M{n(c0 + r0 * math.cos(a))} {n(c0 + r0 * math.sin(a))}"
                  f"L{n(c0 + 360 * math.cos(a))} {n(c0 + 360 * math.sin(a))}")
    rings = (
        tag("circle", cx=c0, cy=c0, r=R, fill="none", stroke=f"url(#{p}brand)", stroke_width=1.2, stroke_opacity=0.5)
        + g(g(tag("circle", r=R, fill="none", stroke=E1, stroke_opacity=0.6, stroke_width=2, stroke_dasharray="1.5 11",
                  stroke_linecap="round") + rot(60)), transform=f"translate({c0} {c0})")
        + g(tag("path", d=ticks, fill="none", stroke=ICE, stroke_opacity=0.3, stroke_width=1) + rot(140, c0, c0, rev=True))
    )
    links, nodes = "", ""
    for i in range(6):
        a = math.radians(-90 + 60 * i)
        ca, sa = math.cos(a), math.sin(a)
        nx, ny = c0 + R * ca, c0 + R * sa
        x1, y1 = c0 + 200 * ca, c0 + 200 * sa
        x2, y2 = c0 + (R - 36) * ca, c0 + (R - 36) * sa
        inward = i % 2 == 1
        pth = f"M{n(x2)} {n(y2)}L{n(x1)} {n(y1)}" if inward else f"M{n(x1)} {n(y1)}L{n(x2)} {n(y2)}"
        links += tag("path", d=pth, fill="none", stroke=E1, stroke_opacity=0.2, stroke_width=1.5)
        links += tag("path", anim("stroke-dashoffset", [0, -10], 0.9), d=pth, fill="none", stroke=E1,
                     stroke_opacity=0.8, stroke_width=1.6, stroke_dasharray="3 7")
        dur = 2.6 + 0.3 * i
        links += g(tag("circle", r=9, fill=f"url(#{p}h1)") + tag("circle", r=2.8, fill="#ffffff") + motion(pth, dur, -i * 0.4)
                   + anim("opacity", [0, 1, 1, 0], dur, begin=-i * 0.4, kt=[0, 0.1, 0.9, 1]), opacity=0)
        num, _ = glyphs(f"0{i + 1}", 0, -6.3, 0.9, 2.5, 1.7, ACC_L, anchor="middle")
        nodes += g(
            tag("polygon", points=_hex(34), fill=BG1, fill_opacity=0.95, stroke=ACC, stroke_width=2, stroke_linejoin="round")
            + tag("polygon", anim("opacity", [0.2, 0.7, 0.2], 3, begin=-i * 0.5, ease=True), points=_hex(27), fill="none",
                  stroke=E1, stroke_width=1)
            + num, transform=f"translate({n(nx)} {n(ny)})")
        if i == 0:
            lx, ly, anc = nx, ny - 52, "middle"
        elif i == 3:
            lx, ly, anc = nx, ny + 66, "middle"
        elif i in (1, 2):
            lx, ly, anc = nx + 50, ny + 6, "start"
        else:
            lx, ly, anc = nx - 50, ny + 6, "end"
        nodes += tag("text", esc(MODULES[i]), x=lx, y=ly, font_family=SANS, font_size=17, font_weight=600, fill=WHITE,
                     text_anchor=anc)
    emb = g(emblem(p, 5), transform=f"translate({c0} {c0}) scale(1.85)")
    hud = (tag("circle", anim("opacity", [1, 0.2, 1], 1.8), cx=54, cy=58, r=3.6, fill="#5dffb0")
           + tag("text", "AI core online", x=68, y=63, font_family=SANS, font_size=16, font_weight=600, fill=WHITE)
           + tag("text", esc(FULL_NAME.title()), x=748, y=762, font_family=SANS, font_size=14, fill=ACC_L,
                 fill_opacity=0.7, text_anchor="end"))
    sd, body = scene(p, W, H, 36, 21, sweep + rings + links + emb + nodes + hud, stars_n=90, motes_n=14,
                     brackets=True, glow=[(400, 400, 430, 430, E2, 0.32), (400, 400, 170, 170, ACC, 0.1)])
    return doc(p, W, H, f"{FULL_NAME} AI core", "Animated AI core reactor with six orbiting modules",
               common_defs(p) + sd, body)


# ───────────────────────────── AI brain (hologram on a projector base) ─────────────────────────────
def ai_brain():
    p, W, H = "br-", 960, 640
    poly = _brain_poly()
    d = _brain_d()
    r = random.Random(42)
    pts, tries = [], 0
    while len(pts) < 140 and tries < 12000:
        tries += 1
        q = (r.uniform(30, 512), r.uniform(12, 354))
        if not _inside(q, poly) or _edge_dist(q, poly) < 12:
            continue
        if any(math.dist(q, a) < 24 for a in pts):
            continue
        pts.append(q)
    edges, seen = [], set()
    for i, a in enumerate(pts):
        near = sorted((math.dist(a, b), j) for j, b in enumerate(pts) if j != i)
        for dist, j in near[:3]:
            if dist <= 52 and (min(i, j), max(i, j)) not in seen:
                seen.add((min(i, j), max(i, j)))
                edges.append((i, j))
    edge_d = "".join(f"M{n(pts[i][0], 1)} {n(pts[i][1], 1)}L{n(pts[j][0], 1)} {n(pts[j][1], 1)}" for i, j in edges)
    hubs = set(r.sample(range(len(pts)), 9))

    inner = tag("path", d=d, fill="none", stroke=E1, stroke_width=22, stroke_opacity=0.4, filter=f"url(#{p}bl)")
    inner += g("".join(tag("path", d=s_) for s_ in SULCI), fill="none", stroke=ICE, stroke_opacity=0.28, stroke_width=1.6,
               stroke_linecap="round")
    inner += tag("path", anim("stroke-dashoffset", [0, -28], 2.4), d=" ".join(SULCI), fill="none", stroke=E1,
                 stroke_opacity=0.9, stroke_width=1.5, stroke_dasharray="6 22", stroke_linecap="round")
    inner += tag("path", d=edge_d, fill="none", stroke=ICE, stroke_opacity=0.22, stroke_width=1)
    inner += tag("path", anim("stroke-dashoffset", [0, -14], 1.4), d=edge_d, fill="none", stroke=E1, stroke_opacity=0.85,
                 stroke_width=1.1, stroke_dasharray="2 12", stroke_linecap="round")
    for i, (x, y) in enumerate(pts):
        dur = r.uniform(2.2, 5)
        b = -r.uniform(0, dur)
        if i in hubs:
            inner += tag("circle", anim("r", [4, 19], 2.6, begin=b) + anim("opacity", [0.7, 0], 2.6, begin=b), cx=x, cy=y,
                         r=4, fill="none", stroke=ACC, stroke_width=1)
            inner += tag("circle", cx=x, cy=y, r=11, fill=f"url(#{p}h2)")
            inner += tag("circle", anim("opacity", [1, 0.55, 1], dur, begin=b), cx=x, cy=y, r=4.2, fill=ACC_L)
        else:
            inner += tag("circle", anim("opacity", [1, 0.3, 1], dur, begin=b), cx=x, cy=y, r=r.uniform(1.4, 2.8),
                         fill=r.choice([ICE, E1, WHITE, E1]))
    for k in range(20):
        i, j = r.choice(edges)
        if r.random() < 0.5:
            i, j = j, i
        pth = f"M{n(pts[i][0], 1)} {n(pts[i][1], 1)}L{n(pts[j][0], 1)} {n(pts[j][1], 1)}"
        dur = r.uniform(0.9, 1.9)
        b = -r.uniform(0, dur + 3)
        inner += g(tag("circle", r=8, fill=f"url(#{p}h1)") + tag("circle", r=2.3, fill="#ffffff") + motion(pth, dur, b)
                   + anim("opacity", [0, 1, 1, 0], dur, begin=b, kt=[0, 0.15, 0.85, 1]), opacity=0)
    inner += tag("rect", anim("y", [-70, 370], 4.2), x=0, y=-70, width=560, height=70, fill=f"url(#{p}sw)")

    outline = (tag("path", d=d, fill="none", stroke=E1, stroke_opacity=0.2, stroke_width=11, stroke_linejoin="round")
               + tag("path", d=d, fill="none", stroke=f"url(#{p}brand)", stroke_width=2.6, stroke_linejoin="round")
               + tag("path", anim("stroke-dashoffset", [0, -1000], 6), d=d, pathLength=1000, fill="none", stroke="#ffffff",
                     stroke_width=3, stroke_dasharray="70 930", stroke_linecap="round", stroke_linejoin="round"))
    s_ = 1.3
    tx, ty = (W - 482 * s_) / 2 - 30 * s_, 76 - 12 * s_

    def scr(bx, by):
        return tx + s_ * bx, ty + s_ * by

    brain = g(tag("path", d=d, fill=f"url(#{p}bf)") + g(inner, clip_path=f"url(#{p}bc)") + outline,
              transform=f"translate({n(tx)} {n(ty)}) scale({s_})")

    cx = W / 2
    pb = 556
    base = (
        tag("polygon", anim("opacity", [0.6, 1, 0.6], 3.4, ease=True), points=f"{cx - 80},{pb} {cx + 80},{pb} {cx + 330},130 {cx - 330},130",
            fill=f"url(#{p}cone)")
        + tag("ellipse", cx=cx, cy=pb, rx=310, ry=46, fill=f"url(#{p}pad)")
        + tag("ellipse", cx=cx, cy=pb, rx=270, ry=34, fill="none", stroke=E1, stroke_opacity=0.55, stroke_width=1.5)
        + tag("ellipse", anim("stroke-dashoffset", [0, -36], 2.4), cx=cx, cy=pb, rx=205, ry=25, fill="none", stroke=E1,
              stroke_opacity=0.9, stroke_width=2, stroke_dasharray="14 22", stroke_linecap="round")
        + tag("ellipse", cx=cx, cy=pb, rx=135, ry=16, fill="none", stroke=ACC, stroke_opacity=0.9, stroke_width=2)
        + tag("ellipse", anim("rx", [40, 150], 3, begin=0) + anim("ry", [5, 18], 3, begin=0)
              + anim("opacity", [0.8, 0], 3, begin=0), cx=cx, cy=pb, rx=40, ry=5, fill="none", stroke="#ffffff",
              stroke_width=1.2)
        + tag("ellipse", anim("rx", [40, 150], 3, begin=-1.5) + anim("ry", [5, 18], 3, begin=-1.5)
              + anim("opacity", [0.8, 0], 3, begin=-1.5), cx=cx, cy=pb, rx=40, ry=5, fill="none", stroke="#ffffff",
              stroke_width=1.2)
    )
    orbit = _orbit(p, cx, 300, 400, 70, -9, 13, ACC)

    calls = ""
    spec = [((92, 138), "left"), ((330, 70), "up"), ((452, 150), "right")]
    for (bx, by), kind in spec[:len(BRAIN_TAGS)]:
        sx, sy = scr(bx, by)
        label = BRAIN_TAGS[spec.index(((bx, by), kind))]
        if kind == "left":
            path, lx, ly, anc = f"M{n(sx)} {n(sy)}H{n(sx - 70)}", sx - 78, sy + 5, "end"
        elif kind == "up":
            path, lx, ly, anc = f"M{n(sx)} {n(sy)}L{n(sx + 52)} {n(sy - 42)}H{n(sx + 140)}", sx + 148, sy - 37, "start"
        else:
            path, lx, ly, anc = f"M{n(sx)} {n(sy)}H{n(sx + 86)}", sx + 94, sy + 5, "start"
        calls += (tag("path", d=path, fill="none", stroke=ACC, stroke_opacity=0.85, stroke_width=1.2)
                  + tag("circle", anim("r", [4, 15], 2.4) + anim("opacity", [0.8, 0], 2.4), cx=sx, cy=sy, r=4, fill="none",
                        stroke=ACC, stroke_width=1)
                  + tag("circle", cx=sx, cy=sy, r=3.4, fill=ACC_L)
                  + tag("text", esc(label), x=lx, y=ly, font_family=SANS, font_size=15, font_weight=600, fill=WHITE,
                        text_anchor=anc))
    title, td, _, _ = neon_text("AI BRAIN", 48, 34, width=170, track=4, p=p + "t", sw=4.4, delay=0.3)
    hud = (
        tag("text", "Neural mesh, always learning.", x=48, y=92, font_family=SANS, font_size=15, fill=ICE, fill_opacity=0.75)
        + tag("circle", anim("opacity", [1, 0.2, 1], 1.8), cx=752, cy=48, r=3.6, fill="#5dffb0")
        + tag("text", "Mesh active", x=766, y=53, font_family=SANS, font_size=15, font_weight=600, fill=WHITE)
    )
    defs = (
        common_defs(p) + td
        + f'<clipPath id="{p}bc"><path d="{d}"/></clipPath>'
        + f'<filter id="{p}bl" x="-20%" y="-20%" width="140%" height="140%"><feGaussianBlur stdDeviation="9"/></filter>'
        + f'<radialGradient id="{p}bf" cx=".45" cy=".4" r=".7"><stop offset="0" stop-color="{BG3}" stop-opacity=".95"/>'
          f'<stop offset=".6" stop-color="{BG2}" stop-opacity=".94"/><stop offset="1" stop-color="{BG0}" stop-opacity=".97"/></radialGradient>'
        + f'<linearGradient id="{p}sw" x1="0" y1="0" x2="0" y2="1"><stop offset="0" stop-color="{E1}" stop-opacity="0"/>'
          f'<stop offset=".75" stop-color="{E1}" stop-opacity=".3"/><stop offset="1" stop-color="#ffffff" stop-opacity=".7"/></linearGradient>'
        + f'<linearGradient id="{p}cone" x1="0" y1="1" x2="0" y2="0"><stop offset="0" stop-color="{E1}" stop-opacity=".28"/>'
          f'<stop offset="1" stop-color="{E1}" stop-opacity="0"/></linearGradient>'
        + f'<radialGradient id="{p}pad"><stop offset="0" stop-color="{E1}" stop-opacity=".45"/>'
          f'<stop offset="1" stop-color="{E1}" stop-opacity="0"/></radialGradient>'
    )
    sd, body = scene(p, W, H, 32, 51, orbit + base + brain + calls + title + hud, stars_n=80, motes_n=14,
                     glow=[(480, 300, 520, 300, E2, 0.28), (480, 560, 300, 80, E1, 0.18)])
    return doc(p, W, H, f"{FULL_NAME} AI brain", "Holographic neural mesh inside a brain outline", defs + sd, body)


# ───────────────────────────── evolution (DNA helix timeline) ─────────────────────────────
def _helix(x0, x1, cy, frames=10, lam=150, a0=8, a1=40, step=10):
    out = []
    for f in range(frames):
        ph = 2 * math.pi * f / frames
        up, dn, x = [], [], x0
        while x <= x1 + 0.01:
            amp = a0 + (a1 - a0) * (x - x0) / (x1 - x0)
            sv = math.sin(2 * math.pi * (x - x0) / lam + ph)
            up.append((x, cy + amp * sv))
            dn.append((x, cy - amp * sv))
            x += step
        out.append((up, dn))
    return out


def evolution():
    p, W, H = "ev-", 1200, 440
    T, cy = 13.0, 200
    xs = [150 + 225 * i for i in range(5)]
    scales = [0.36, 0.5, 0.64, 0.78, 0.96]
    t_on = [0.8 + 1.9 * i for i in range(5)]
    x0, x1 = 100, 1100
    fr = _helix(x0, x1, cy)

    def strand(which):
        ds = ["M" + "L".join(f"{n(a, 1)} {n(b, 1)}" for a, b in f[which]) for f in fr]
        return ds + [ds[0]]

    helix_dur = 9.0
    rungs = ""
    for k, x in enumerate(range(x0 + 12, x1, 24)):
        ys1, ys2 = [], []
        for f in range(len(fr) + 1):
            ph = 2 * math.pi * (f % len(fr)) / len(fr)
            amp = 8 + 32 * (x - x0) / (x1 - x0)
            sv = math.sin(2 * math.pi * (x - x0) / 150 + ph)
            ys1.append(n(cy + amp * sv, 1))
            ys2.append(n(cy - amp * sv, 1))
        rungs += tag("line", anim("y1", ys1, helix_dur) + anim("y2", ys2, helix_dur), x1=x, x2=x, y1=ys1[0], y2=ys2[0],
                     stroke=ICE, stroke_opacity=0.28, stroke_width=1.2)
    helix = (rungs + g(
        tag("path", anim("d", strand(0), helix_dur), d=strand(0)[0], fill="none", stroke=E1, stroke_width=3,
            stroke_linecap="round", stroke_linejoin="round")
        + tag("path", anim("d", strand(1), helix_dur), d=strand(1)[0], fill="none", stroke=ACC, stroke_width=3,
              stroke_linecap="round", stroke_linejoin="round"), filter=f"url(#{p}gl)"))

    title, td, _, _ = neon_text("EVOLUTION", 48, 34, width=190, track=4, p=p + "t", sw=4.4, delay=0.3)
    sub = tag("text", "From the first spark to the final omega.", x=48, y=94, font_family=SANS, font_size=15, fill=ICE,
              fill_opacity=0.75)
    head_kt = [0, t_on[0] / T, t_on[-1] / T, 9.2 / T, 1]
    head = g(tag("circle", r=14, fill=f"url(#{p}h1)") + tag("circle", r=4.4, fill="#ffffff")
             + anim_t("translate", [f"{xs[0]} {cy}", f"{xs[0]} {cy}", f"{xs[-1]} {cy}", f"{xs[-1]} {cy}", f"{xs[-1]} {cy}"], T,
                      kt=[0, t_on[0] / T, t_on[-1] / T, 12.5 / T, 1])
             + anim("opacity", [0, 1, 1, 0, 0], T, kt=head_kt), opacity=0)
    nodes = ""
    for i, x in enumerate(xs):
        kt = [0, t_on[i] / T, (t_on[i] + 0.5) / T, 11.5 / T, 12.5 / T, 1]
        node = g(emblem(p, i + 1, omega=(i == 4)) + anim("opacity", [0.4, 0.4, 1, 1, 0.4, 0.4], T, kt=kt),
                 transform=f"translate({x} {cy}) scale({scales[i]})")
        gnum, _ = glyphs(STAGES[i][0], x, 336, 0.8, 3, 1.5, ACC_L, anchor="middle", opacity=0.9)
        gtit, _ = glyphs(STAGES[i][1], x, 358, 1.25, 3.5, 2.2, WHITE, anchor="middle")
        verb = tag("text", esc(STAGES[i][2]), x=x, y=404, font_family=SANS, font_size=15, fill=ICE, fill_opacity=0.78,
                   text_anchor="middle")
        nodes += node + g(gnum + gtit + verb + anim("opacity", [0.45, 0.45, 1, 1, 0.45, 0.45], T, kt=kt))
    burst = tag("circle",
                anim("r", [30, 30, 30, 175, 175], T, kt=[0, 8.4 / T, 8.45 / T, 10.0 / T, 1])
                + anim("opacity", [0, 0, 0.9, 0, 0], T, kt=[0, 8.4 / T, 8.55 / T, 10.0 / T, 1]),
                cx=xs[-1], cy=cy, r=30, fill="none", stroke=ACC_L, stroke_width=2, opacity=0)
    defs = (common_defs(p) + td
            + f'<filter id="{p}gl" x="-5%" y="-40%" width="110%" height="180%"><feGaussianBlur stdDeviation="3" result="b"/>'
              f'<feMerge><feMergeNode in="b"/><feMergeNode in="SourceGraphic"/></feMerge></filter>')
    sd, body = scene(p, W, H, 32, 33, title + sub + helix + head + nodes + burst, stars_n=70, motes_n=10,
                     brackets=True, glow=[(600, 200, 640, 220, E2, 0.22), (1050, 200, 200, 200, ACC, 0.1)])
    return doc(p, W, H, f"{FULL_NAME} evolution", "Five evolution stages from Spark to Omega on a DNA helix",
               defs + sd, body)


# ───────────────────────────── typing tagline ─────────────────────────────
def typing():
    p, W, H = "ty-", 860, 64
    fs, cw = 22, 13.6
    ts, bs, hold, gap = 0.06, 0.025, 1.8, 0.3
    x0, base = 62, 41
    slots, t = [], 0.0
    for ph in TAGLINES:
        N = len(ph)
        slots.append((t, N))
        t += N * ts + hold + N * bs + gap
    T = t

    def events(i):
        s, N = slots[i]
        ev = [(s, 0.0)]
        for k in range(1, N + 1):
            ev.append((s + k * ts, k * cw))
        b0 = s + N * ts + hold
        for j in range(N):
            ev.append((b0 + j * bs, (N - 1 - j) * cw))
        return ev

    def keyframes(ev, rest):
        pts = sorted([(0.0, rest)] + ev + [(T, rest)], key=lambda a: a[0])
        out = []
        for tm, v in pts:
            if out and abs(tm - out[-1][0]) < 1e-6:
                out[-1] = (tm, v)
            else:
                out.append((tm, v))
        return out

    clips, texts = "", ""
    for i, ph in enumerate(TAGLINES):
        kf = keyframes(events(i), 0.0)
        a = anim("width", [v for _, v in kf], T, kt=[tm / T for tm, _ in kf], mode="discrete")
        clips += f'<clipPath id="{p}c{i}">' + tag("rect", a, x=x0, y=0, width=(len(ph) * cw if i == 0 else 0),
                                                  height=H) + "</clipPath>"
        texts += tag("text", esc(ph), x=x0, y=base, clip_path=f"url(#{p}c{i})", font_family=MONO, font_size=fs,
                     fill=ICE, textLength=len(ph) * cw, lengthAdjust="spacing")
    allev = []
    for i in range(len(TAGLINES)):
        allev += [(tm, x0 + v) for tm, v in events(i)]
    kf = keyframes(allev, x0)
    cursor = tag("rect",
                 anim("x", [v for _, v in kf], T, kt=[tm / T for tm, _ in kf], mode="discrete")
                 + anim("opacity", [1, 0.15, 1], 1.0),
                 x=x0 + len(TAGLINES[0]) * cw, y=18, width=3, height=28, rx=1.5, fill=E1)
    defs = (f'<linearGradient id="{p}bd" x1="0" y1="0" x2="1" y2="0"><stop offset="0" stop-color="{E1}" stop-opacity=".8"/>'
            f'<stop offset=".5" stop-color="{ACC}" stop-opacity=".6"/>'
            f'<stop offset="1" stop-color="{E2}" stop-opacity=".8"/></linearGradient>' + clips)
    body = (tag("rect", x=0.75, y=0.75, width=W - 1.5, height=H - 1.5, rx=31, fill=BG1, fill_opacity=0.95,
                stroke=f"url(#{p}bd)", stroke_width=1.5)
            + tag("path", d="M28 23L38 32L28 41", fill="none", stroke=ACC, stroke_width=2.6, stroke_linecap="round",
                  stroke_linejoin="round")
            + texts + cursor)
    return doc(p, W, H, "Animated tagline", " / ".join(TAGLINES), defs, body)


# ───────────────────────────── divider ─────────────────────────────
def divider():
    p, W, H = "dv-", 1200, 44
    cy, cx = 22, 600
    defs = (f'<linearGradient id="{p}ln" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="{W}" y2="0">'
            f'<stop offset="0" stop-color="{E1}" stop-opacity="0"/><stop offset=".2" stop-color="{E1}"/>'
            f'<stop offset=".5" stop-color="{ACC}"/><stop offset=".8" stop-color="{E1}"/>'
            f'<stop offset="1" stop-color="{E1}" stop-opacity="0"/></linearGradient>')
    lines = ""
    for dd in (f"M0 {cy}H562", f"M638 {cy}H1200"):
        lines += tag("path", d=dd, fill="none", stroke=f"url(#{p}ln)", stroke_width=8, stroke_opacity=0.14, stroke_linecap="round")
        lines += tag("path", d=dd, fill="none", stroke=f"url(#{p}ln)", stroke_width=1.6, stroke_linecap="round")

    def pulse(path, dur, b):
        return g(tag("circle", r=11, fill=f"url(#{p}h1)") + tag("circle", r=2.6, fill="#ffffff")
                 + motion(path, dur, b) + anim("opacity", [0, 1, 1, 0], dur, begin=b, kt=[0, 0.12, 0.88, 1]), opacity=0)

    pulses = (pulse(f"M0 {cy}H562", 3.6, 0) + pulse(f"M0 {cy}H562", 3.6, -1.8)
              + pulse(f"M1200 {cy}H638", 3.6, -0.9) + pulse(f"M1200 {cy}H638", 3.6, -2.7))
    centre = g(
        g(tag("polygon", points=_hex(13), fill="none", stroke=ACC, stroke_width=1.8, stroke_linejoin="round") + rot(14))
        + g(tag("circle", r=19, fill="none", stroke=E1, stroke_opacity=0.7, stroke_width=1.2, stroke_dasharray="2 5",
                stroke_linecap="round") + rot(10, rev=True))
        + tag("circle", r=9, fill=f"url(#{p}h2)")
        + tag("circle", anim("r", [3, 4.6, 3], 2.2, ease=True), r=3.4, fill=ACC_L)
        + tag("polygon", points="-26,0 -22,-3.5 -18,0 -22,3.5", fill=E1, fill_opacity=0.95)
        + tag("polygon", points="26,0 22,-3.5 18,0 22,3.5", fill=E1, fill_opacity=0.95),
        transform=f"translate({cx} {cy})")
    return doc(p, W, H, "Animated divider", "Energy line divider", common_defs(p) + defs, lines + pulses + centre)


# ───────────────────────────── footer ─────────────────────────────
def footer():
    p, W, H = "ft-", 1200, 240
    hy = 150
    title, td, _, _ = neon_text(FULL_NAME, (W - 560) / 2, 38, width=560, track=5, p=p + "t", split=len(LINE_1) + 1,
                                sw=4.8, delay=0.4)
    sun = tag("path", anim("opacity", [0.8, 1, 0.8], 4, ease=True),
              d=f"M{W / 2 - 80} {hy}A80 80 0 0 1 {W / 2 + 80} {hy}Z", fill=f"url(#{p}sun)")
    tagline = tag("text", esc(TAGLINES[0]), x=W / 2, y=122, font_family=SANS, font_size=16, fill=WHITE, fill_opacity=0.9,
                  text_anchor="middle", letter_spacing=0.6)
    defs = (common_defs(p) + td
            + f'<radialGradient id="{p}sun" cx=".5" cy="1" r="1"><stop offset="0" stop-color="{ACC_L}" stop-opacity=".95"/>'
              f'<stop offset=".35" stop-color="{ACC}" stop-opacity=".5"/><stop offset="1" stop-color="{E1}" stop-opacity="0"/></radialGradient>')
    sd, body = scene(p, W, H, 28, 77, sun + title + tagline, stars_n=50, motes_n=10, floor=hy, star_h=hy - 10,
                     brackets=True, glow=[(600, hy, 560, 120, E2, 0.3)])
    return doc(p, W, H, f"{FULL_NAME} footer", "Animated horizon footer", defs + sd, body)


# ───────────────────────────── main ─────────────────────────────
def main():
    theme = sys.argv[1] if len(sys.argv) > 1 else "arc"
    if theme not in THEMES:
        raise SystemExit(f"unknown theme {theme!r}; choose one of: {', '.join(THEMES)}")
    apply_theme(theme)
    OUT.mkdir(parents=True, exist_ok=True)
    jobs = [("banner.svg", banner), ("logo.svg", logo), ("logo-mark.svg", logo_mark), ("icon.svg", icon),
            ("ai-core.svg", ai_core), ("ai-brain.svg", ai_brain), ("evolution.svg", evolution),
            ("typing.svg", typing), ("divider.svg", divider), ("footer.svg", footer)]
    print(f"theme: {theme}")
    for name, fn in jobs:
        svg = fn()
        ET.fromstring(svg.encode("utf-8"))  # well-formedness check
        assert "<script" not in svg and "javascript:" not in svg
        (OUT / name).write_text(svg, encoding="utf-8")
        print(f"  {name:<15} {len(svg) / 1024:6.1f} KB")
    print(f"\nDone -> {OUT}")


if __name__ == "__main__":
    main()

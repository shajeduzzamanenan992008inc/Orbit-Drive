"""
Surface design of the android — panel seams, plate tones, light strips, hex lights,
bolts, cup rings — authored as vector shapes in head units and rasterised once into
two small textures that the renderer samples per pixel:

    FRONT texture  : indexed by the rest-pose (x, y)   -> face, helmet, neck, chest
    SIDE  texture  : indexed by the rest-pose (|z|-ish, y) -> ear cups, shoulder sides

Channels (all 0..1, stored as uint8):
    R  tone    albedo multiplier for the metal (1 = bright silver, ~0.08 = black rubber)
    G  groove  panel-seam / recess darkness
    B  glow    cyan light intensity
    A  core    white-hot part of a light (added on top of glow)

Coordinates are the head's own units: 1 = half the crown-to-chin height, +x = viewer's
right, +y = up. Measurements were taken off the reference render (1 unit = 153 px there).
"""
from __future__ import annotations

import numpy as np

# ── coordinate helpers (reference measurements -> head units) ───────────────────

def hz(xz, yz):
    """Point read off the 3x zoom of the reference head crop -> head units."""
    return ((xz - 505.0) / 459.0, -0.105 + (565.0 - yz) / 459.0)


def sm(e0, e1, x):
    t = np.clip((x - e0) / (e1 - e0), 0.0, 1.0)
    return t * t * (3 - 2 * t)


class Canvas:
    """Anti-aliased vector rasteriser writing into 4 float channels."""

    def __init__(self, x0, x1, y0, y1, res=0.003):
        self.x0, self.x1, self.y0, self.y1, self.res = x0, x1, y0, y1, res
        self.W = int(round((x1 - x0) / res)) + 1
        self.H = int(round((y1 - y0) / res)) + 1
        self.ch = {k: np.zeros((self.H, self.W), np.float32) for k in ("tone", "groove", "glow", "core")}
        self.ch["tone"][:] = 0.40

    # texel <-> world
    def _box(self, xmin, xmax, ymin, ymax, pad):
        i0 = max(0, int((xmin - pad - self.x0) / self.res)); i1 = min(self.W, int((xmax + pad - self.x0) / self.res) + 2)
        j0 = max(0, int((self.y1 - (ymax + pad)) / self.res)); j1 = min(self.H, int((self.y1 - (ymin - pad)) / self.res) + 2)
        if i1 <= i0 or j1 <= j0:
            return None
        xs = self.x0 + np.arange(i0, i1) * self.res
        ys = self.y1 - np.arange(j0, j1) * self.res
        X, Y = np.meshgrid(xs, ys)
        return (j0, j1, i0, i1), X, Y

    def _apply(self, ch, sl, mask, value, mode):
        a = self.ch[ch][sl]
        if mode == "max":
            np.maximum(a, mask * value, out=a)
        elif mode == "add":
            a += mask * value
        elif mode == "set":                       # blend towards value
            a += (value - a) * mask
        elif mode == "min":
            np.minimum(a, 1.0 - mask * (1.0 - value), out=a)
        self.ch[ch][sl] = a

    # ── primitives (distance in head units; `soft` = AA half-width) ─────────────
    def poly_fill(self, pts, ch, value, mode="set", soft=None):
        """Filled convex or non-convex polygon (even-odd)."""
        soft = soft or self.res * 1.2
        pts = np.asarray(pts, float)
        b = self._box(pts[:, 0].min(), pts[:, 0].max(), pts[:, 1].min(), pts[:, 1].max(), soft * 2)
        if b is None:
            return
        sl0, X, Y = b
        sl = (slice(sl0[0], sl0[1]), slice(sl0[2], sl0[3]))
        inside = np.zeros(X.shape, bool)
        dmin = np.full(X.shape, 1e9, np.float32)
        n = len(pts)
        for i in range(n):
            a, c = pts[i], pts[(i + 1) % n]
            cond = ((a[1] > Y) != (c[1] > Y)) & (X < (c[0] - a[0]) * (Y - a[1]) / (c[1] - a[1] + 1e-12) + a[0])
            inside ^= cond
            dmin = np.minimum(dmin, _seg_dist(X, Y, a, c))
        sd = np.where(inside, -dmin, dmin)
        self._apply(ch, sl, 1.0 - sm(-soft, soft, sd), value, mode)

    def line(self, pts, width, ch, value, mode="max", soft=None, closed=False):
        soft = soft or self.res * 1.0
        pts = np.asarray(pts, float)
        if closed:
            pts = np.vstack([pts, pts[:1]])
        b = self._box(pts[:, 0].min(), pts[:, 0].max(), pts[:, 1].min(), pts[:, 1].max(), width + soft * 2)
        if b is None:
            return
        sl0, X, Y = b
        sl = (slice(sl0[0], sl0[1]), slice(sl0[2], sl0[3]))
        d = np.full(X.shape, 1e9, np.float32)
        for i in range(len(pts) - 1):
            d = np.minimum(d, _seg_dist(X, Y, pts[i], pts[i + 1]))
        self._apply(ch, sl, 1.0 - sm(width * 0.5 - soft, width * 0.5 + soft, d), value, mode)

    def ellipse(self, c, rx, ry, ch, value, mode="set", soft=None, rot=0.0):
        soft = soft or self.res * 1.2
        b = self._box(c[0] - rx, c[0] + rx, c[1] - ry, c[1] + ry, soft * 2 + 0.0)
        if b is None:
            return
        sl0, X, Y = b
        sl = (slice(sl0[0], sl0[1]), slice(sl0[2], sl0[3]))
        dx, dy = X - c[0], Y - c[1]
        if rot:
            cr, sr = np.cos(rot), np.sin(rot)
            dx, dy = cr * dx + sr * dy, -sr * dx + cr * dy
        q = np.sqrt((dx / rx) ** 2 + (dy / ry) ** 2)
        sd = (q - 1.0) * min(rx, ry)
        self._apply(ch, sl, 1.0 - sm(-soft, soft, sd), value, mode)

    def ring(self, c, rx, ry, width, ch, value, mode="max", soft=None):
        soft = soft or self.res * 1.0
        b = self._box(c[0] - rx, c[0] + rx, c[1] - ry, c[1] + ry, width + soft * 2)
        if b is None:
            return
        sl0, X, Y = b
        sl = (slice(sl0[0], sl0[1]), slice(sl0[2], sl0[3]))
        q = np.sqrt(((X - c[0]) / rx) ** 2 + ((Y - c[1]) / ry) ** 2)
        sd = np.abs(q - 1.0) * min(rx, ry)
        self._apply(ch, sl, 1.0 - sm(width * 0.5 - soft, width * 0.5 + soft, sd), value, mode)

    def to_uint8(self):
        out = np.stack([np.clip(self.ch[k], 0, 1) for k in ("tone", "groove", "glow", "core")], axis=-1)
        return (out * 255.0 + 0.5).astype(np.uint8)


def _seg_dist(X, Y, a, b):
    ax, ay = a
    bx, by = b
    dx, dy = bx - ax, by - ay
    t = np.clip(((X - ax) * dx + (Y - ay) * dy) / (dx * dx + dy * dy + 1e-12), 0.0, 1.0)
    return np.hypot(X - (ax + t * dx), Y - (ay + t * dy))


def hexagon(c, rx, ry, flat_top=False):
    """Regular-ish hexagon with vertices left/right (flat top & bottom)."""
    ang = np.radians(np.arange(6) * 60.0 + (30.0 if flat_top else 0.0))
    return np.stack([c[0] + rx * np.cos(ang), c[1] + ry * np.sin(ang)], axis=1)


def mirror(pts):
    pts = np.asarray(pts, float)
    return np.stack([-pts[:, 0], pts[:, 1]], axis=1)


# ──────────────────────────────────────────────────────────────────────────────
#  FRONT texture
# ──────────────────────────────────────────────────────────────────────────────

def build_front(lip_curve=None):
    C = Canvas(-2.2, 2.2, -2.55, 1.2, res=0.003)

    # ----- tone: bust (dark gunmetal) -----------------------------------------
    C.poly_fill([(-2.3, -1.12), (2.3, -1.12), (2.3, -2.6), (-2.3, -2.6)], 'tone', 0.26, soft=0.01)
    # ----- tone: head ----------------------------------------------------------
    # helmet cap (bright, polished silver) above the forehead plate
    C.poly_fill([(-0.9, 0.62), (-0.34, 0.712), (0.34, 0.712), (0.9, 0.62), (0.9, 1.3), (-0.9, 1.3)], "tone", 0.95)
    # side plates between plate and ear cups
    for sgn in (-1, 1):
        C.poly_fill([(sgn * 0.425, 0.549), (sgn * 0.60, 0.64), (sgn * 0.95, 0.5), (sgn * 0.95, 0.02),
                     (sgn * 0.57, 0.04), (sgn * 0.60, 0.43)], "tone", 0.74)
    # forehead plate: darker gunmetal hexagon
    plate = [hz(350, 190), hz(655, 190), hz(705, 265), hz(610, 400), hz(400, 400), hz(310, 265)]
    # extend its lower edge into the brow region as in the reference (it narrows to the visor)
    plate_full = [hz(350, 190), hz(655, 190), hz(705, 265), hz(745, 495), hz(765, 510), hz(690, 500),
                  hz(590, 545), hz(520, 555), hz(450, 545), hz(330, 500), hz(245, 510), hz(265, 495), hz(275, 490),
                  hz(310, 265)]
    C.poly_fill(plate_full, "tone", 0.13)
    # lower jaw plates (outside the jaw seams) read brighter
    for sgn in (-1, 1):
        C.poly_fill([(sgn * 0.62, -0.28), (sgn * 0.56, -0.30), (sgn * 0.52, -0.55), (sgn * 0.40, -0.80),
                     (sgn * 0.24, -0.97), (sgn * 0.30, -1.10), (sgn * 0.80, -1.10), (sgn * 0.80, -0.28)], "tone", 0.66)

    # ----- grooves: head --------------------------------------------------------
    g = 0.0115
    C.line(plate, g, "groove", 1.0, closed=True)
    # crown cap lines from the plate's top corners out to the silhouette
    C.line([hz(350, 190), hz(331, 140), hz(318, 112), hz(300, 80)], g, "groove", 1.0)
    C.line([hz(655, 190), hz(676, 140), hz(690, 112), hz(708, 80)], g, "groove", 1.0)
    # side-plate outer seams running down to the ear cups
    C.line([hz(310, 265), hz(250, 305), hz(214, 350), hz(196, 420)], g, "groove", 1.0)
    C.line([hz(705, 265), hz(765, 305), hz(800, 350), hz(818, 420)], g, "groove", 1.0)
    # visor / brow band: upper edge, lower V-notched edge
    top = [hz(245, 505), hz(330, 495), hz(505, 500), hz(690, 495), hz(765, 505)]
    low = [hz(250, 522), hz(330, 537), hz(450, 547), hz(520, 557), hz(590, 547), hz(690, 537), hz(762, 522)]
    C.line(top, g * 1.1, "groove", 1.0)
    C.line(low, g * 1.1, "groove", 1.0)
    C.line([hz(245, 505), hz(250, 522)], g, "groove", 1.0)
    C.line([hz(765, 505), hz(762, 522)], g, "groove", 1.0)
    # side vents (dark slits above the cups)
    for sgn in (-1, 1):
        cx, cy = hz(505 + sgn * 240, 292)
        C.ellipse((cx, cy), 0.050, 0.016, "groove", 0.95, rot=sgn * 0.55)
    # jaw seams from the ear cups to the chin
    jl = [(-0.575, -0.28), (-0.555, -0.42), (-0.50, -0.58), (-0.40, -0.78), (-0.30, -0.90), (-0.20, -0.985)]
    C.line(jl, g, "groove", 1.0)
    C.line(mirror(jl), g, "groove", 1.0)
    # cheek seam under the visor
    for sgn in (-1, 1):
        C.line([(sgn * 0.585, 0.0), (sgn * 0.56, -0.12), (sgn * 0.575, -0.28)], g * 0.8, "groove", 0.9)
    # lips: a slightly lighter, glossier tone above and below the mouth line (reads as soft lips)
    if lip_curve is not None:
        lc = np.asarray(lip_curve)
        xw = np.abs(lc[:, 0]).max()
        sh = np.clip(1.0 - (lc[:, 0] / xw) ** 2, 0.0, 1.0) ** 0.7
        up = np.stack([lc[:, 0], lc[:, 1] + 0.050 * sh], 1)
        dn = np.stack([lc[:, 0], lc[:, 1] - 0.062 * sh], 1)
        C.poly_fill(np.vstack([up, lc[::-1]]), "tone", 0.60, soft=0.006)
        C.poly_fill(np.vstack([lc, dn[::-1]]), "tone", 0.66, soft=0.006)
        C.line(lip_curve, 0.0060, "groove", 0.95, soft=0.004)

    # ----- glow: forehead hex light, dot, temple lines -------------------------
    hexl = [hz(465, 290), hz(545, 290), hz(560, 365), hz(545, 440), hz(465, 440), hz(450, 365)]
    C.poly_fill(hexl, "groove", 0.0, mode="set", soft=0.003)      # the light sits ON the plate edge: no seam through it
    C.poly_fill(hexl, "glow", 0.95, mode="max")
    hc = hz(505, 368)
    C.ellipse(hc, 0.052, 0.052, "core", 0.55, mode="max", soft=0.02)
    C.ring(hc, 0.062, 0.062, 0.009, "groove", 0.55, mode="max")
    C.ring(hc, 0.036, 0.036, 0.007, "groove", 0.45, mode="max")
    C.line(hexl, 0.008, "groove", 0.9, closed=True)
    C.ellipse(hz(505, 235), 0.013, 0.013, "glow", 1.0, mode="max")
    C.ellipse(hz(505, 235), 0.007, 0.007, "core", 1.0, mode="max")
    C.line([hz(240, 330), hz(256, 395), hz(275, 490)], 0.0075, "glow", 0.85, mode="max")
    C.line([hz(780, 340), hz(764, 400), hz(745, 495)], 0.0075, "glow", 0.85, mode="max")

    # ----- neck: dark core between silver plates --------------------------------
    C.poly_fill([(-0.27, -0.95), (0.27, -0.95), (0.34, -1.74), (-0.34, -1.74)], "tone", 0.07)
    for k in range(7):                                  # ribs read as thin bright separations
        y = -1.02 - k * 0.105
        C.line([(-0.30, y), (0.30, y)], 0.006, "groove", 0.55, mode="max")
    for sgn in (-1, 1):                                 # silver plates: slightly brighter, with a seam
        C.line([(sgn * 0.33, -0.90), (sgn * 0.37, -1.30)], g * 0.8, "groove", 0.9)
        C.line([(sgn * 0.52, -0.95), (sgn * 0.62, -1.30)], g * 0.8, "groove", 0.7)

    # ----- chest ---------------------------------------------------------------
    # dark V notch where the neck enters
    C.poly_fill([(-0.66, -1.30), (0.66, -1.30), (0.30, -1.80), (-0.30, -1.80)], "tone", 0.06, soft=0.006)
    # central darker chest plate
    C.poly_fill([(-0.42, -1.58), (0.42, -1.58), (0.30, -2.40), (-0.30, -2.40)], "tone", 0.30)
    # brighter lower chest plates under the light strips (silver, as in the reference)
    for sgn in (-1, 1):
        C.poly_fill([(sgn * 0.98, -2.02), (sgn * 0.33, -2.34), (sgn * 0.33, -2.60), (sgn * 1.00, -2.60)], "tone", 0.72)
    # panel seams
    for sgn in (-1, 1):
        s = lambda pts: [(sgn * x, y) for x, y in pts]
        C.line(s([(0.40, -1.62), (0.27, -1.90), (0.19, -2.10)]), g, "groove", 1.0)
        C.line(s([(0.70, -1.34), (0.92, -1.50), (1.00, -1.62), (0.96, -1.92)]), g, "groove", 1.0)
        C.line(s([(0.30, -1.80), (0.62, -1.62), (0.92, -1.58)]), g * 0.9, "groove", 0.9)
        C.line(s([(1.00, -1.62), (1.14, -1.46), (1.30, -1.50)]), g * 0.9, "groove", 0.8)
        C.line(s([(1.00, -2.18), (1.10, -2.30)]), g * 0.8, "groove", 0.8)
    # light strips (double bars) — left pair, mirrored
    d = np.array([0.56, -0.28]); d /= np.linalg.norm(d)
    nrm = np.array([-d[1], d[0]])
    def bar(c0, length, width, ch, val, sgn):
        a = np.array(c0) - d * length / 2
        b = np.array(c0) + d * length / 2
        C.line([(sgn * a[0], a[1]), (sgn * b[0], b[1])], width, ch, val, mode="max", soft=0.004)
    for sgn in (-1, 1):
        # pair centred on the reference strips; upper is fatter, lower thinner
        c1 = (-0.62 + 0.0, -1.915)
        c2 = (-0.62 - nrm[0] * 0.085 * -1 + 0.0, -1.915 - 0.085 * abs(nrm[1]) * 1.0 - 0.02)
        bar(c1, 0.66, 0.070, "glow", 1.0, sgn)
        bar(c1, 0.62, 0.030, "core", 0.40, sgn)
        bar((c1[0] - 0.050, c1[1] - 0.108), 0.60, 0.046, "glow", 0.95, sgn)
        bar((c1[0] - 0.050, c1[1] - 0.108), 0.56, 0.018, "core", 0.30, sgn)
        # recess around the bars
        bar(c1, 0.70, 0.120, "groove", 0.50, sgn)
    # hex core
    hc2 = (0.0, -2.16)
    outer = hexagon(hc2, 0.29, 0.29)
    inner = hexagon(hc2, 0.225, 0.225)
    C.poly_fill(outer, "tone", 0.10)
    C.poly_fill(outer, "groove", 0.65, mode="max")
    C.poly_fill(inner, "glow", 1.0, mode="max")
    C.ellipse(hc2, 0.12, 0.12, "core", 0.85, mode="max", soft=0.04)
    for rad, w in ((0.17, 0.008), (0.115, 0.007), (0.06, 0.006)):
        C.ring(hc2, rad, rad, w, "groove", 0.55, mode="max")
    C.line(inner, 0.008, "groove", 0.5, closed=True)
    # bolts / sockets
    for sgn in (-1, 1):
        for (bx, by, br) in ((1.43, -2.13, 0.078), (0.97, -1.52, 0.030), (1.36, -1.52, 0.026)):
            c = (sgn * bx, by)
            C.ellipse(c, br * 1.55, br * 1.55, "tone", 0.12)
            C.ring(c, br * 1.55, br * 1.55, br * 0.35, "groove", 0.85, mode="max")
            C.ellipse(c, br, br, "groove", 0.9, mode="max")
    # black shoulder-joint columns (ribbed)
    for sgn in (-1, 1):
        C.poly_fill([(sgn * 1.08, -1.72), (sgn * 1.26, -1.72), (sgn * 1.27, -2.45), (sgn * 1.08, -2.45)], "tone", 0.02)
        for k in range(9):
            y = -1.80 - k * 0.07
            C.line([(sgn * 1.08, y), (sgn * 1.27, y)], 0.005, "groove", 0.6, mode="max")
    return C


# ──────────────────────────────────────────────────────────────────────────────
#  SIDE texture: u = z (depth), v = y — shared by left & right
# ──────────────────────────────────────────────────────────────────────────────

def build_side():
    C = Canvas(-1.25, 0.95, -2.55, 1.2, res=0.003)
    # ear cup outer face (cup: z centre -0.20, half-depth 0.255; y centre -0.095, half-height 0.305)
    cz, cy, b, a = -0.20, -0.095, 0.255, 0.305
    C.ellipse((cz, cy), b * 0.76, a * 0.76, "tone", 0.30)                 # recessed dark dish
    C.ellipse((cz, cy), b * 0.20, a * 0.20, "tone", 0.80, soft=0.006)      # hub
    C.ring((cz, cy), b * 0.20, a * 0.20, 0.008, "groove", 0.8)
    C.ring((cz, cy), b * 0.78, a * 0.78, 0.010, "groove", 0.9)             # dish edge
    C.ring((cz, cy), b * 0.90, a * 0.90, 0.011, "glow", 1.0)               # cyan rim light
    C.ring((cz, cy), b * 0.90, a * 0.90, 0.004, "core", 0.65)
    # cup hinge seams
    C.line([(cz - 0.20, cy + 0.23), (cz - 0.05, cy + 0.30)], 0.007, "groove", 0.8)
    # pauldron / chest side details
    C.ellipse((-0.12, -2.13), 0.075, 0.075, "tone", 0.1)
    C.ring((-0.12, -2.13), 0.12, 0.12, 0.012, "groove", 0.85)
    return C

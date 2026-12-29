"""Shared helpers for the VYRON-X animated asset generator.

Everything is self-contained SVG (SMIL + inline CSS only):
no scripts, no external fonts, no remote images -> safe for GitHub <img> rendering.
"""
import math
import random
from html import escape

# ---------------------------------------------------------------- palette
RED = "#FF3B30"        # flame base
ORANGE = "#FF8A1F"     # flame body
GOLD = "#FFC83D"       # flame core / hazard stripes
AMBER = "#FFB020"
PALEGOLD = "#FFE8A3"
CYAN = "#27D3FF"       # AI vision / water
MINT = "#43E6A0"       # all clear
ROSE = "#FF2D55"
VOID = "#080404"
INK = "#120707"
PANEL = "#1B0D0B"
EDGE = "#4A2018"
FROST = "#FFF3EA"
MIST = "#C09A8C"
LAV = "#E6C8BC"
WHITE = "#FFFDF9"

SANS = "'Segoe UI','Helvetica Neue',Roboto,'Noto Sans',Arial,sans-serif"
MONO = ("'JetBrains Mono','Fira Code','SF Mono',SFMono-Regular,Menlo,Consolas,"
        "'DejaVu Sans Mono','Liberation Mono','Courier New',monospace")
BASE_CSS = f".sans{{font-family:{SANS}}}.mono{{font-family:{MONO}}}"

EASE_OUT = "0.16 1 0.3 1"
EASE_IO = "0.65 0 0.35 1"


# ---------------------------------------------------------------- numbers
def n(x, d=2):
    s = f"{x:.{d}f}"
    if "." in s:
        s = s.rstrip("0").rstrip(".")
    return "0" if s in ("-0", "") else s


def _kt(kt):
    return ";".join(n(k, 4) for k in kt)


def _common(dur, kt, begin, repeat, calc, splines, nvals):
    s = f' dur="{n(dur, 3)}s"'
    if kt:
        s += f' keyTimes="{_kt(kt)}"'
    if calc:
        s += f' calcMode="{calc}"'
    if splines:
        s += ' keySplines="' + ";".join([splines] * (nvals - 1)) + '"'
    if begin:
        s += f' begin="{n(begin, 3)}s"'
    if repeat:
        s += f' repeatCount="{repeat}"'
    return s


def animate(attr, values, dur, kt=None, begin=0, repeat="indefinite", calc=None, splines=None):
    vals = ";".join(str(v) for v in values)
    if splines and not calc:
        calc = "spline"
    return (f'<animate attributeName="{attr}" values="{vals}"'
            + _common(dur, kt, begin, repeat, calc, splines, len(values)) + "/>")


def animate_t(kind, values, dur, kt=None, begin=0, repeat="indefinite", calc=None, splines=None):
    vals = ";".join(str(v) for v in values)
    if splines and not calc:
        calc = "spline"
    return (f'<animateTransform attributeName="transform" type="{kind}" values="{vals}"'
            + _common(dur, kt, begin, repeat, calc, splines, len(values)) + "/>")


def spin(cx, cy, dur, cw=True, begin=0):
    to = 360 if cw else -360
    s = (f'<animateTransform attributeName="transform" type="rotate" '
         f'from="0 {n(cx)} {n(cy)}" to="{to} {n(cx)} {n(cy)}" dur="{n(dur, 3)}s"')
    if begin:
        s += f' begin="{n(begin, 3)}s"'
    return s + ' repeatCount="indefinite"/>'


def motion(path, dur, begin=0, kp=None, kt=None, rotate=None):
    s = f'<animateMotion path="{path}" dur="{n(dur, 3)}s"'
    if kp:
        s += f' keyPoints="{_kt(kp)}" keyTimes="{_kt(kt)}" calcMode="linear"'
    if rotate:
        s += f' rotate="{rotate}"'
    if begin:
        s += f' begin="{n(begin, 3)}s"'
    return s + ' repeatCount="indefinite"/>'


def pulse_track(times, width, cycle, hi=1.0, lo=0.0):
    """values/keyTimes for short triangular pulses starting at `times` (seconds)."""
    vals, kt = [lo], [0.0]
    for t in times:
        a, b, c = t / cycle, (t + width * 0.5) / cycle, (t + width) / cycle
        vals += [lo, hi, lo]
        kt += [a, b, c]
    vals.append(lo)
    kt.append(1.0)
    return vals, kt


# ---------------------------------------------------------------- colour
def _rgb(h):
    h = h.lstrip("#")
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def _hex(c):
    return "#%02X%02X%02X" % tuple(int(round(v)) for v in c)


def grad_color(stops, t):
    """colour at fraction t for [(offset, hex), ...]"""
    t = max(0.0, min(1.0, t))
    for (o1, c1), (o2, c2) in zip(stops, stops[1:]):
        if o1 <= t <= o2:
            k = 0 if o2 == o1 else (t - o1) / (o2 - o1)
            a, b = _rgb(c1), _rgb(c2)
            return _hex([a[i] + (b[i] - a[i]) * k for i in range(3)])
    return stops[-1][1]


BRAND_STOPS = [(0, RED), (0.5, ORANGE), (1, GOLD)]
GOLD_STOPS = [(0, PALEGOLD), (0.5, GOLD), (1, AMBER)]


# ---------------------------------------------------------------- defs
def _stops(stops):
    out = []
    for s in stops:
        off, col = s[0], s[1]
        op = s[2] if len(s) > 2 else None
        o = f'<stop offset="{n(off, 3)}" stop-color="{col}"'
        if op is not None and op != 1:
            o += f' stop-opacity="{n(op, 3)}"'
        out.append(o + "/>")
    return "".join(out)


def lin(id_, x1, y1, x2, y2, stops, units="userSpaceOnUse", extra=""):
    return (f'<linearGradient id="{id_}" gradientUnits="{units}" x1="{n(x1)}" y1="{n(y1)}" '
            f'x2="{n(x2)}" y2="{n(y2)}"{extra}>{_stops(stops)}</linearGradient>')


def rad(id_, cx, cy, r, stops, units="userSpaceOnUse"):
    return (f'<radialGradient id="{id_}" gradientUnits="{units}" cx="{n(cx)}" cy="{n(cy)}" r="{n(r)}">'
            f'{_stops(stops)}</radialGradient>')


def glow_filter(id_, std=4.0):
    return (f'<filter id="{id_}" x="-45%" y="-45%" width="190%" height="190%" color-interpolation-filters="sRGB">'
            f'<feGaussianBlur in="SourceGraphic" stdDeviation="{n(std)}" result="b"/>'
            f'<feMerge><feMergeNode in="b"/><feMergeNode in="SourceGraphic"/></feMerge></filter>')


# ---------------------------------------------------------------- shapes
def rrect(x, y, w, h, r):
    """rounded-rect path, clockwise from the top edge (good for dash 'comet' borders)"""
    return (f"M{n(x + r)},{n(y)}H{n(x + w - r)}A{n(r)},{n(r)} 0 0 1 {n(x + w)},{n(y + r)}"
            f"V{n(y + h - r)}A{n(r)},{n(r)} 0 0 1 {n(x + w - r)},{n(y + h)}H{n(x + r)}"
            f"A{n(r)},{n(r)} 0 0 1 {n(x)},{n(y + h - r)}V{n(y + r)}A{n(r)},{n(r)} 0 0 1 {n(x + r)},{n(y)}Z")


def pol(cx, cy, r, deg):
    a = math.radians(deg)
    return cx + r * math.cos(a), cy + r * math.sin(a)


def hexagon(cx, cy, r, rot=-90):
    pts = [pol(cx, cy, r, rot + 60 * k) for k in range(6)]
    return "M" + "L".join(f"{n(x)},{n(y)}" for x, y in pts) + "Z", pts


def neon_path(d, color, w=3.0, anim="", extra="", core=WHITE, halo=True):
    """stacked-stroke neon line (no filters -> works on zero-height bboxes too)"""
    cap = 'fill="none" stroke-linecap="round" stroke-linejoin="round"'
    out = []
    if halo:
        out.append(f'<path d="{d}" {cap} stroke="{color}" stroke-width="{n(w * 4.4)}" stroke-opacity=".10" {extra}>{anim}</path>')
        out.append(f'<path d="{d}" {cap} stroke="{color}" stroke-width="{n(w * 2.2)}" stroke-opacity=".24" {extra}>{anim}</path>')
    out.append(f'<path d="{d}" {cap} stroke="{color}" stroke-width="{n(w)}" {extra}>{anim}</path>')
    if core:
        out.append(f'<path d="{d}" {cap} stroke="{core}" stroke-width="{n(max(w * 0.34, 0.8))}" stroke-opacity=".92" {extra}>{anim}</path>')
    return "".join(out)


def comet_border(d, color, w=2.2, length=0.12, dur=6.0, begin=0, glow=True):
    da = f"{n(length, 3)} {n(1 - length, 3)}"
    anim = animate("stroke-dashoffset", [0, -1], dur, begin=begin)
    ex = f'pathLength="1" stroke-dasharray="{da}"'
    out = ""
    if glow:
        out += f'<path d="{d}" fill="none" stroke="{color}" stroke-width="{n(w * 3.2)}" stroke-opacity=".16" stroke-linecap="round" {ex}>{anim}</path>'
    out += f'<path d="{d}" fill="none" stroke="{color}" stroke-width="{n(w)}" stroke-linecap="round" {ex}>{anim}</path>'
    return out


def text(x, y, s, size=14, fill=FROST, cls="sans", weight=400, anchor=None, ls=None, tl=None, extra="", inner=""):
    a = (f'<text x="{n(x)}" y="{n(y)}" class="{cls}" font-size="{n(size)}" '
         f'font-weight="{weight}" fill="{fill}"')
    if anchor:
        a += f' text-anchor="{anchor}"'
    if ls is not None:
        a += f' letter-spacing="{n(ls)}"'
    if tl:
        a += f' textLength="{n(tl)}" lengthAdjust="spacing"'
    if extra:
        a += " " + extra
    return a + f">{escape(s)}{inner}</text>"


def particles(rng, count, w, h, colors, dy=(-70, -160), dur=(9, 20), r=(0.7, 2.1), op=(0.25, 0.85), y0=0.1):
    out = []
    for _ in range(count):
        x, y = rng.uniform(0, w), rng.uniform(h * y0, h)
        rr, c = rng.uniform(*r), rng.choice(colors)
        d, dyy, dx = rng.uniform(*dur), rng.uniform(*dy), rng.uniform(-18, 18)
        b, o = -rng.uniform(0, d), rng.uniform(*op)
        out.append(
            f'<circle cx="{n(x)}" cy="{n(y)}" r="{n(rr)}" fill="{c}" opacity="0">'
            + animate_t("translate", ["0 0", f"{n(dx)} {n(dyy)}"], d, begin=b)
            + animate("opacity", [0, n(o), n(o), 0], d, kt=[0, .18, .7, 1], begin=b)
            + "</circle>")
    return "".join(out)


# ---------------------------------------------------------------- document
def doc(w, h, body, defs="", title="", desc="", style=""):
    return (f'<svg xmlns="http://www.w3.org/2000/svg" width="{w}" height="{h}" viewBox="0 0 {w} {h}" '
            f'fill="none" role="img" aria-labelledby="t d">\n'
            f'<title id="t">{escape(title)}</title>\n<desc id="d">{escape(desc)}</desc>\n'
            f'<defs><style>{BASE_CSS}{style}</style>{defs}</defs>\n{body}\n</svg>\n')


# ---------------------------------------------------------------- extra helpers (nexus)
def ellipse_path(cx, cy, rx, ry):
    return (f"M{n(cx + rx)},{n(cy)}A{n(rx)},{n(ry)} 0 0 1 {n(cx - rx)},{n(cy)}"
            f"A{n(rx)},{n(ry)} 0 0 1 {n(cx + rx)},{n(cy)}Z")


def electron(path, dur, phase, color, r=5.5, trail=4, flt=None):
    """glowing dot with a fading tail travelling along `path` (all begins negative -> no first-frame jump)"""
    out = ""
    for k in range(trail, -1, -1):
        b = -phase * dur + k * 0.022 * dur
        rr = r * (1 - 0.16 * k)
        op = 1 if k == 0 else 0.7 - 0.14 * k
        fill = WHITE if k == 0 else color
        extra = f' stroke="{color}" stroke-width="2"' if k == 0 else ""
        fl = f' filter="url(#{flt})"' if (flt and k == 0) else ""
        out += f'<circle r="{n(rr)}" fill="{fill}" opacity="{n(op)}"{extra}{fl}>{motion(path, dur, begin=b)}</circle>'
    return out


def smooth_closed(pts):
    """closed Catmull-Rom spline through pts -> cubic bezier path"""
    m = len(pts)
    d = f"M{n(pts[0][0])},{n(pts[0][1])}"
    for i in range(m):
        p0, p1, p2, p3 = pts[(i - 1) % m], pts[i], pts[(i + 1) % m], pts[(i + 2) % m]
        c1 = (p1[0] + (p2[0] - p0[0]) / 6, p1[1] + (p2[1] - p0[1]) / 6)
        c2 = (p2[0] - (p3[0] - p1[0]) / 6, p2[1] - (p3[1] - p1[1]) / 6)
        d += f"C{n(c1[0])},{n(c1[1])} {n(c2[0])},{n(c2[1])} {n(p2[0])},{n(p2[1])}"
    return d + "Z"

"""Angular stroked capitals for VYRON-X: neon draw-on, shimmer sweep, glitch."""
from vcommon import *

UW = {"V": 66, "Y": 64, "-": 40, "D": 62, "O": 62, "M": 76, "E": 52, "G": 62, "A": 66, "N": 62, "X": 64, "U": 62, "S": 58, "P": 56, "R": 62, "I": 28}
H, S, CH = 100.0, 11.0, 14.0


def glyph(ch, ox):
    w, s, c = UW[ch], S, CH
    x0, x1 = ox + s / 2, ox + w - s / 2
    y0, y1 = s / 2, H - s / 2
    xc = ox + w / 2
    ym = y0 + (y1 - y0) * 0.50
    yb = y0 + (y1 - y0) * 0.58
    f = n
    if ch == "V":
        return [f"M{f(x0)},{f(y0)}L{f(xc - 6)},{f(y1)}H{f(xc + 6)}L{f(x1)},{f(y0)}"]
    if ch == "Y":
        return [f"M{f(x0)},{f(y0)}L{f(xc)},{f(ym + 4)}", f"M{f(x1)},{f(y0)}L{f(xc)},{f(ym + 4)}", f"M{f(xc)},{f(ym + 4)}V{f(y1)}"]
    if ch == "-":
        return [f"M{f(x0)},{f(ym)}H{f(x1)}"]
    if ch == "D":
        return [f"M{f(x0)},{f(y0)}H{f(x1 - c)}L{f(x1)},{f(y0 + c)}V{f(y1 - c)}L{f(x1 - c)},{f(y1)}H{f(x0)}Z"]
    if ch == "O":
        return [f"M{f(x0 + c)},{f(y0)}H{f(x1 - c)}L{f(x1)},{f(y0 + c)}V{f(y1 - c)}L{f(x1 - c)},{f(y1)}H{f(x0 + c)}L{f(x0)},{f(y1 - c)}V{f(y0 + c)}Z"]
    if ch == "M":
        return [f"M{f(x0)},{f(y1)}V{f(y0)}L{f(xc)},{f(y0 + 0.40 * (y1 - y0))}L{f(x1)},{f(y0)}V{f(y1)}"]
    if ch == "E":
        return [f"M{f(x1)},{f(y0)}H{f(x0)}V{f(y1)}H{f(x1)}", f"M{f(x0)},{f(ym)}H{f(x1 - 7)}"]
    if ch == "G":
        return [f"M{f(x1)},{f(y0)}H{f(x0 + c)}L{f(x0)},{f(y0 + c)}V{f(y1 - c)}L{f(x0 + c)},{f(y1)}H{f(x1 - c)}L{f(x1)},{f(y1 - c)}V{f(ym + 2)}H{f(xc + 2)}"]
    if ch == "A":
        return [f"M{f(x0)},{f(y1)}V{f(y0 + c)}L{f(x0 + c)},{f(y0)}H{f(x1 - c)}L{f(x1)},{f(y0 + c)}V{f(y1)}", f"M{f(x0)},{f(yb)}H{f(x1)}"]
    if ch == "N":
        return [f"M{f(x0)},{f(y1)}V{f(y0)}L{f(x1)},{f(y1)}V{f(y0)}"]
    if ch == "X":
        return [f"M{f(x0)},{f(y0)}L{f(x1)},{f(y1)}", f"M{f(x1)},{f(y0)}L{f(x0)},{f(y1)}"]
    if ch == "U":
        return [f"M{f(x0)},{f(y0)}V{f(y1 - c)}L{f(x0 + c)},{f(y1)}H{f(x1 - c)}L{f(x1)},{f(y1 - c)}V{f(y0)}"]
    if ch == "S":
        return [f"M{f(x1)},{f(y0)}H{f(x0 + c)}L{f(x0)},{f(y0 + c)}V{f(ym - c)}L{f(x0 + c)},{f(ym)}H{f(x1 - c)}L{f(x1)},{f(ym + c)}V{f(y1 - c)}L{f(x1 - c)},{f(y1)}H{f(x0)}"]
    if ch == "P":
        return [f"M{f(x0)},{f(y1)}V{f(y0)}H{f(x1 - c)}L{f(x1)},{f(y0 + c)}V{f(ym - c)}L{f(x1 - c)},{f(ym)}H{f(x0)}"]
    if ch == "R":
        return [f"M{f(x0)},{f(y1)}V{f(y0)}H{f(x1 - c)}L{f(x1)},{f(y0 + c)}V{f(ym - c)}L{f(x1 - c)},{f(ym)}H{f(x0)}", f"M{f(xc - 3)},{f(ym)}L{f(x1)},{f(y1)}"]
    if ch == "I":
        return [f"M{f(x0)},{f(y0)}H{f(x1)}", f"M{f(xc)},{f(y0)}V{f(y1)}", f"M{f(x0)},{f(y1)}H{f(x1)}"]
    raise ValueError(ch)


def stroke_text(p, text, x, y, scale, stops, cycle, t0, stagger=0.12, dur=0.7, e0=None,
                track=12.0, space=44.0, shimmer=((4.0, 5.4), (8.6, 10.0)), glitch=(7.1, 7.3, 10.7), ghost_col=None):
    """returns (defs, body, W, H) in letter units; the body group is placed at (x, y) and scaled."""
    e0 = cycle - 2.2 if e0 is None else e0
    items, ox, idx = [], 0.0, 0
    for ch in text:
        if ch == " ":
            ox += space - track
            continue
        items.append((idx, ch, ox))
        ox += UW[ch] + track
        idx += 1
    W = ox - track

    def draw(i):
        st = t0 + stagger * i
        en = st + dur
        es = e0 + 0.05 * i
        ee = es + 0.45
        return animate("stroke-dashoffset", [1, 1, 0, 0, -1, -1], cycle,
                       kt=[0, st / cycle, en / cycle, es / cycle, ee / cycle, 1])

    defs = lin(f"{p}g", 0, 0, W, 0, stops)
    sh_c, sh_v = [0], [-300]
    for a, b in shimmer:
        sh_c += [a / cycle, b / cycle, (b + 0.01) / cycle]
        sh_v += [-300, W + 80, -300]
    sh_c.append(1)
    sh_v.append(-300)
    defs += (f'<linearGradient id="{p}sh" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="230" y2="80" gradientTransform="translate(-300 0)">'
             f'<stop offset="0" stop-color="{WHITE}" stop-opacity="0"/><stop offset=".5" stop-color="{WHITE}" stop-opacity=".95"/>'
             f'<stop offset="1" stop-color="{WHITE}" stop-opacity="0"/>'
             f'<animateTransform attributeName="gradientTransform" type="translate" values="{";".join(f"{v} 0" for v in sh_v)}" '
             f'keyTimes="{";".join(n(k, 4) for k in sh_c)}" dur="{n(cycle)}s" repeatCount="indefinite"/></linearGradient>')

    def layer(stroke, width, opacity=1.0, animated=True, tx=0):
        g = (f'<g stroke="{stroke}" stroke-width="{n(width)}" stroke-opacity="{n(opacity)}" stroke-linejoin="round" '
             f'stroke-linecap="butt" fill="none"' + (' stroke-dasharray="1 2"' if animated else "")
             + (f' transform="translate({tx} 0)"' if tx else "") + ">")
        for i, ch, o in items:
            for d in glyph(ch, o):
                g += (f'<path d="{d}" pathLength="1" stroke-dashoffset="0">{draw(i)}</path>' if animated else f'<path d="{d}"/>')
        return g + "</g>"

    L = [layer(ghost_col or stops[0][1], S, 0.10, animated=False)]
    main = [layer(f"url(#{p}g)", S * 2.1, 0.10), layer(f"url(#{p}g)", S * 1.45, 0.20),
            layer(f"url(#{p}g)", S, 1.0), layer(WHITE, S * 0.28, 0.9), layer(f"url(#{p}sh)", S * 0.92, 1.0)]
    fv, fk = pulse_track([t0 + stagger * idx + dur + 0.1, t0 + stagger * idx + dur + 0.35], 0.2, cycle, hi=0.4, lo=1.0)
    L.append(f'<g>{"".join(main)}{animate("opacity", fv, cycle, kt=fk)}</g>')
    if glitch:
        gv, gk = pulse_track(list(glitch), 0.12, cycle, hi=0.85, lo=0.0)
        L.append(f'<g opacity="0">{layer(ROSE, S * 0.55, 1.0, tx=-4)}{animate("opacity", gv, cycle, kt=gk)}</g>')
        L.append(f'<g opacity="0">{layer(CYAN, S * 0.55, 1.0, tx=4)}{animate("opacity", gv, cycle, kt=gk)}</g>')
    body = f'<g transform="translate({n(x)} {n(y)}) scale({n(scale, 4)})">{"".join(L)}</g>'
    return defs, body, W, H

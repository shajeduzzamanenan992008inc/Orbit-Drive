"""Custom stroked T.A.R.M.S. letterforms: neon-tube draw-on, shimmer, glitch."""
from common import *

WORD = "TARMS"


def glyph_subpaths(ch, ox, w, h, s):
    x0, x1 = ox + s / 2, ox + w - s / 2
    y0, y1 = s / 2, h - s / 2
    xc = ox + w / 2
    c = 0.24 * w
    ym = y0 + (y1 - y0) * 0.50
    yb = y0 + (y1 - y0) * 0.58
    f = n
    if ch == "T":
        return [f"M{f(x0)},{f(y0)}H{f(x1)}", f"M{f(xc)},{f(y0)}V{f(y1)}"]
    if ch == "A":
        return [f"M{f(x0)},{f(y1)}V{f(y0 + c)}L{f(x0 + c)},{f(y0)}H{f(x1 - c)}L{f(x1)},{f(y0 + c)}V{f(y1)}",
                f"M{f(x0)},{f(yb)}H{f(x1)}"]
    if ch == "R":
        return [f"M{f(x0)},{f(y1)}V{f(y0)}H{f(x1 - c)}L{f(x1)},{f(y0 + c)}V{f(ym - c)}L{f(x1 - c)},{f(ym)}H{f(x0)}",
                f"M{f(xc - 4)},{f(ym)}L{f(x1)},{f(y1)}"]
    if ch == "M":
        return [f"M{f(x0)},{f(y1)}V{f(y0)}L{f(xc)},{f(y0 + 0.42 * (y1 - y0))}L{f(x1)},{f(y0)}V{f(y1)}"]
    if ch == "S":
        return [f"M{f(x1)},{f(y0)}H{f(x0 + c)}L{f(x0)},{f(y0 + c)}V{f(ym - c)}L{f(x0 + c)},{f(ym)}"
                f"H{f(x1 - c)}L{f(x1)},{f(ym + c)}V{f(y1 - c)}L{f(x1 - c)},{f(y1)}H{f(x0)}"]
    raise ValueError(ch)


def title(p, x=0, y=0, scale=1.0, w=84, h=128, s=15, cycle=14.0, glitch=True, shimmer=True):
    """returns (defs, body, W, h). Local coordinate box is W x h."""
    gap_ld, gap_dl, dot = 12, 16, s
    adv = w + gap_ld + dot + gap_dl
    W = 5 * adv - gap_dl

    # ---- timing (seconds within `cycle`)
    def t_draw(i):
        st = 0.45 + 0.42 * i
        return st, st + 0.95

    def t_erase(i):
        es = cycle - 2.35 + 0.1 * i
        return es, es + 0.55

    def draw_anim(i):
        st, en = t_draw(i)
        es, ee = t_erase(i)
        return animate("stroke-dashoffset", [1, 1, 0, 0, -1, -1], cycle,
                       kt=[0, st / cycle, en / cycle, es / cycle, ee / cycle, 1])

    # ---- defs
    sh_c = [0, 4.0 / cycle, 5.4 / cycle, 5.41 / cycle, 8.6 / cycle, 10.0 / cycle, 10.01 / cycle, 1]
    sh_v = [-320, -320, W + 100, -320, -320, W + 100, -320, -320]
    sh_vals = ";".join(f"{v} 0" for v in sh_v)
    defs = lin(f"{p}g", 0, 0, W, 0, BRAND_STOPS)
    defs += (f'<linearGradient id="{p}sh" gradientUnits="userSpaceOnUse" x1="0" y1="0" x2="230" y2="80" '
             f'gradientTransform="translate(-320 0)">'
             f'<stop offset="0" stop-color="{WHITE}" stop-opacity="0"/>'
             f'<stop offset=".5" stop-color="{WHITE}" stop-opacity=".95"/>'
             f'<stop offset="1" stop-color="{WHITE}" stop-opacity="0"/>'
             f'<animateTransform attributeName="gradientTransform" type="translate" values="{sh_vals}" '
             f'keyTimes="{";".join(n(k, 4) for k in sh_c)}" dur="{n(cycle)}s" repeatCount="indefinite"/>'
             f'</linearGradient>')

    # ---- layers
    def layer(stroke, width, opacity=1.0, animated=True, tx=0, extra=""):
        g = (f'<g stroke="{stroke}" stroke-width="{n(width)}" stroke-opacity="{n(opacity, 2)}" '
             f'stroke-linejoin="round" stroke-linecap="butt" fill="none"'
             + (' stroke-dasharray="1 2"' if animated else "")
             + (f' transform="translate({tx} 0)"' if tx else "") + f' {extra}>')
        for i, ch in enumerate(WORD):
            for d in glyph_subpaths(ch, i * adv, w, h, s):
                if animated:
                    g += f'<path d="{d}" pathLength="1" stroke-dashoffset="0">{draw_anim(i)}</path>'
                else:
                    g += f'<path d="{d}"/>'
        return g + "</g>"

    L = []
    L.append(layer(BLUE, s, 0.10, animated=False))                       # hologram ghost
    flick_v, flick_k = pulse_track([3.15, 3.42], 0.2, cycle, hi=0.4, lo=1.0)
    main = [layer(f"url(#{p}g)", s * 2.1, 0.10),
            layer(f"url(#{p}g)", s * 1.45, 0.20),
            layer(f"url(#{p}g)", s, 1.0),
            layer(WHITE, s * 0.28, 0.9)]
    if shimmer:
        main.append(layer(f"url(#{p}sh)", s * 0.92, 1.0))
    L.append(f'<g>{"".join(main)}{animate("opacity", flick_v, cycle, kt=flick_k)}</g>')
    if glitch:
        gv, gk = pulse_track([7.1, 7.3, 10.7], 0.12, cycle, hi=0.85, lo=0.0)
        L.append(f'<g opacity="0">{layer(MAGENTA, s * 0.55, 1.0, tx=-5)}{animate("opacity", gv, cycle, kt=gk)}</g>')
        L.append(f'<g opacity="0">{layer(CYAN, s * 0.55, 1.0, tx=5)}{animate("opacity", gv, cycle, kt=gk)}</g>')

    # ---- periods (squares) that pop in after each letter
    for i in range(5):
        cx = i * adv + w + gap_ld + dot / 2
        cy = h - dot / 2
        col = grad_color(BRAND_STOPS, cx / W)
        st, en = t_draw(i)
        es, ee = t_erase(i)
        a = en - 0.25
        kt = [0, a / cycle, (a + 0.16) / cycle, (a + 0.3) / cycle, es / cycle, ee / cycle, 1]
        sc = animate_t("scale", ["0", "0", "1.35", "1", "1", "0", "0"], cycle, kt=kt)
        L.append(f'<g transform="translate({n(cx)} {n(cy)})"><g>'
                 f'<rect x="{n(-dot * 0.95)}" y="{n(-dot * 0.95)}" width="{n(dot * 1.9)}" height="{n(dot * 1.9)}" rx="{n(dot * 0.5)}" fill="{col}" fill-opacity=".18"/>'
                 f'<rect x="{n(-dot / 2)}" y="{n(-dot / 2)}" width="{n(dot)}" height="{n(dot)}" rx="2" fill="{col}"/>'
                 f'<rect x="{n(-dot * 0.2)}" y="{n(-dot * 0.2)}" width="{n(dot * 0.4)}" height="{n(dot * 0.4)}" rx="1" fill="{WHITE}" fill-opacity=".9"/>'
                 f'{sc}</g></g>')

    body = f'<g transform="translate({n(x)} {n(y)}) scale({n(scale, 4)})">{"".join(L)}</g>'
    return defs, body, W, h

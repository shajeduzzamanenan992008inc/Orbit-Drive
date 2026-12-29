"""Decorative README parts for VYRON-X: typing line, badges, dividers, footer, section headers."""
from vcommon import *
from vemblem import flame, flame_defs


def build_typing():
    W, H = 900, 68
    fs = 22
    cw = fs * 0.6
    lines = ["AI-Powered Fire Fighting Car.", "Sees the fire. Aims. Puts it out.", "VYRON-X is ready."]
    dt, de, hold, gap = 0.055, 0.012, 2.1, 0.45
    t, sched = 0.4, []
    for s in lines:
        N = len(s)
        ev, tt = [(t, 0)], t
        for k in range(1, N + 1):
            tt += dt
            ev.append((tt, k))
        tt += hold
        for k in range(N - 1, -1, -1):
            tt += de
            ev.append((tt, k))
        sched.append(ev)
        t = tt + gap
    C = t
    d = [lin("tg", 0, 0, W, 0, BRAND_STOPS)]
    b, cur = [], []
    for j, s in enumerate(lines):
        N = len(s)
        tw = N * cw
        x0 = (W - tw) / 2
        ev = sched[j]
        kt = [0] + [te / C for te, _ in ev] + [1]
        vals = [0] + [k * cw for _, k in ev] + [0]
        d.append(f'<clipPath id="c{j}"><rect x="{n(x0)}" y="12" height="44" width="0">{animate("width", [n(v) for v in vals], C, kt=kt, calc="discrete")}</rect></clipPath>')
        b.append(f'<g clip-path="url(#c{j})">' + text(x0, 44, s, fs, "url(#tg)", "mono", 600, tl=tw) + '</g>')
        for te, k in ev:
            cur.append((te, x0 + k * cw))
    ckt = [0] + [te / C for te, _ in cur] + [1]
    cx = [n(W / 2)] + [n(x) for _, x in cur] + [n(cur[-1][1])]
    b.append(f'<rect y="22" width="10" height="27" rx="1.5" fill="{CYAN}" x="{n(W / 2)}">{animate("x", cx, C, kt=ckt, calc="discrete")}{animate("opacity", [1, 0], .9, calc="discrete")}</rect>')
    return doc(W, H, "".join(b), "".join(d), "VYRON-X tagline", "Typewriter animation cycling through short lines about VYRON-X.")


def build_badges():
    items = [("System ready", MINT, True), ("AI-powered", CYAN, False), ("Fire fighting", ORANGE, False), ("Robot car", GOLD, False)]
    fs, gap, h = 14, 12, 34
    x, parts = 4, []
    for i, (label, col, dot) in enumerate(items):
        tl = len(label) * 7.6
        w = tl + (54 if dot else 36)
        path = rrect(x, 4, w, h, 17)
        g = f'<path d="{path}" fill="{PANEL}" fill-opacity=".92" stroke="{EDGE}" stroke-width="1.2"/>' + comet_border(path, col, 2, .2, 4.6, begin=-i * 1.15)
        if dot:
            g += (f'<circle cx="{n(x + 21)}" cy="{4 + h / 2}" r="4.4" fill="{col}"/>'
                  f'<circle cx="{n(x + 21)}" cy="{4 + h / 2}" r="4.4" stroke="{col}" stroke-width="1.4">{animate("r", [4.4, 12], 1.8)}{animate("stroke-opacity", [.9, 0], 1.8)}</circle>')
        g += text(x + (38 if dot else 18), 4 + h / 2 + 5, label, fs, FROST, "sans", 600, tl=tl)
        parts.append(g)
        x += w + gap
    return doc(int(x - gap + 4), h + 8, "".join(parts), "", "VYRON-X badges", "Animated badges: system ready, AI-powered, fire fighting, robot car.")


def build_divider():
    W, H, C = 1200, 52, 3.4
    d = [lin("dl", 70, 0, 590, 0, [(0, CYAN, 0), (.15, CYAN, .9), (1, ORANGE, .9)]), lin("dr", 610, 0, 1130, 0, [(0, ORANGE, .9), (.85, CYAN, .9), (1, CYAN, 0)]),
         glow_filter("df", 3), flame_defs("d")]
    b = [f'<line x1="70" y1="34" x2="590" y2="34" stroke="url(#dl)" stroke-width="1.8"/><line x1="610" y1="34" x2="1130" y2="34" stroke="url(#dr)" stroke-width="1.8"/>']
    for side in (-1, 1):
        s0, e0 = (70, 590) if side < 0 else (1130, 610)
        for k in range(2):
            bg = -k * C / 2
            b.append(f'<circle cy="34" r="3.6" fill="{CYAN}" filter="url(#df)" opacity="0" cx="{s0}">{animate("cx", [s0, e0], C, begin=bg)}{animate("opacity", [0, 1, 1, 0], C, kt=[0, .08, .9, 1], begin=bg)}</circle>')
    vals, kt = pulse_track([1.5, 3.1], .4, C, hi=.78, lo=1.0)
    b.append(f'<g transform="translate(600 46)"><g>{animate_t("scale", [n(v, 3) for v in vals], C, kt=kt)}<g transform="scale(.16)">{flame("d", .9, 3, 2, "df")}</g></g></g>')
    return doc(W, H, "".join(b), "".join(d), "Flame divider", "Divider: water droplets converge on a small flame in the middle.")


def build_divider_pulse():
    W, H = 1200, 64
    base = 38
    tall = {210, 530, 850, 1090}
    marks = sorted([(xs, False) for xs in range(60, W - 40, 60) if not any(abs(xs - t) < 30 for t in tall)] + [(t, True) for t in tall])
    p, dots = f"M0,{base}", ""
    for xs, big in marks:
        if big:
            p += f"H{xs}l6,-26 l6,46 l6,-20"
            dots += f'<circle cx="{xs + 6}" cy="{base - 26}" r="3.8" fill="{ORANGE}">{animate("opacity", [.3, 1, .3], 2, begin=-(xs % 7) * .2)}</circle>'
        else:
            p += f"H{xs}l4,-6 l4,12 l4,-6"
    p += f"H{W}"
    d = [lin("pg2", 0, 0, W, 0, [(0, CYAN, 0), (.12, CYAN, .55), (.5, ORANGE, .55), (.88, CYAN, .55), (1, CYAN, 0)])]
    anim = animate("stroke-dashoffset", [0, -1], 3.6)
    ex = 'pathLength="1" stroke-dasharray=".12 .88"'
    b = [f'<path d="{p}" stroke="url(#pg2)" stroke-width="1.8" stroke-linejoin="round" stroke-linecap="round"/>',
         f'<path d="{p}" stroke="{ORANGE}" stroke-opacity=".16" stroke-width="12" stroke-linecap="round" stroke-linejoin="round" {ex}>{anim}</path>',
         f'<path d="{p}" stroke="{ORANGE}" stroke-opacity=".34" stroke-width="6" stroke-linecap="round" stroke-linejoin="round" {ex}>{anim}</path>',
         f'<path d="{p}" stroke="{WHITE}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" {ex}>{anim}</path>', dots]
    return doc(W, H, "".join(b), "".join(d), "Heat divider", "Temperature-style line with taller orange spikes where heat is detected.")


def _wave(base, amp, lam, phase, W, step=12):
    total = W + lam + 40
    pts, x = [], -40
    while x <= total:
        pts.append((x, base + amp * math.sin(2 * math.pi * x / lam + phase)))
        x += step
    d = "M" + "L".join(f"{n(px)},{n(py, 1)}" for px, py in pts)
    return d + f"L{total},320L-40,320Z", d


def build_footer():
    W, H = 1200, 240
    rng = random.Random(31)
    d = [lin("fg", 480, 0, 720, 0, BRAND_STOPS), glow_filter("ff", 3), flame_defs("k")]
    b = []
    for i, (base, amp, lam, ph, dur, col) in enumerate([(122, 12, 600, 0.0, 15, RED), (140, 10, 400, 1.7, 11, ORANGE), (160, 8, 300, 3.2, 8, GOLD)]):
        area, crest = _wave(base, amp, lam, ph, W)
        d.append(lin(f"fa{i}", 0, base - 20, 0, 240, [(0, col, .34), (1, col, 0)]))
        b.append(f'<g>{animate_t("translate", ["0 0", f"{-lam} 0"], dur)}<path d="{area}" fill="url(#fa{i})"/><path d="{crest}" stroke="{col}" stroke-opacity=".9" stroke-width="2" stroke-linejoin="round"/></g>')
    b.append(particles(rng, 30, W, H, [ORANGE, GOLD, RED, WHITE], dy=(-70, -140), dur=(5, 10), r=(.8, 2.2), op=(.3, .9), y0=.5))
    b.append(f'<g transform="translate(600 98) scale(.2)">{flame("k", 1.0, 4, 5, "ff")}</g><g><circle cx="600" cy="26" r="3" fill="{CYAN}"/>{spin(600, 66, 6)}</g>')
    b.append(text(600, 190, "VYRON-X", 22, "url(#fg)", "sans", 800, anchor="middle", ls=10))
    b.append(text(600, 214, "AI-Powered Fire Fighting Car", 13, LAV, "sans", 400, anchor="middle", ls=1.5))
    return doc(W, H, "".join(b), "".join(d), "VYRON-X footer", "Animated footer with ember waves, rising sparks and a small flame.")


# ------------------------------------------------------------------ section headers
def _i_features(c):
    out = ""
    for i, (x, y) in enumerate([(-13, -13), (2, -13), (-13, 2), (2, 2)]):
        out += f'<rect x="{x}" y="{y}" width="11" height="11" rx="2.5" fill="{c}" fill-opacity="0">{animate("fill-opacity", [0, .55, 0, 0], 3.2, kt=[0, .12, .5, 1], begin=i * .8)}</rect>'
    return out


def _i_flow(c):
    return ('<path d="M-12,10L0,-12L12,10Z" stroke-opacity=".6"/>' + "".join(f'<circle cx="{x}" cy="{y}" r="3.4" fill="{VOID}"/>' for x, y in [(-12, 10), (0, -12), (12, 10)])
            + f'<circle r="2.6" fill="{WHITE}" stroke="none">{motion("M-12,10L0,-12L12,10Z", 2.6)}</circle>')


def _i_eye(c):
    return f'<path d="M-13,0Q0,-11 13,0Q0,11 -13,0Z"/><circle r="4" fill="{c}" stroke="none">{animate("r", [4, 2.4, 4], 2.4)}</circle>'


def _i_chip(c):
    return '<rect x="-7" y="-7" width="14" height="14" rx="2"/><path d="M-3,-7V-12M3,-7V-12M-3,7V12M3,7V12M-7,-3H-12M-7,3H-12M7,-3H12M7,3H12"/>'


def _i_wire(c):
    p_ = "M-13,5C-6,5 -6,-5 0,-5C6,-5 6,5 13,5"
    return f'<path d="{p_}"/><circle cx="-13" cy="5" r="2.6" fill="{VOID}"/><circle cx="13" cy="5" r="2.6" fill="{VOID}"/><circle r="2.4" fill="{WHITE}" stroke="none">{motion(p_, 2.4)}</circle>'


def _i_gear(c):
    pts = []
    for i in range(8):
        a = i * 45
        pts += [pol(0, 0, 9.5, a - 9), pol(0, 0, 13.5, a - 6), pol(0, 0, 13.5, a + 6), pol(0, 0, 9.5, a + 9)]
    dd = "M" + "L".join(f"{n(x)},{n(y)}" for x, y in pts) + "Z"
    return f'<g><path d="{dd}"/><circle r="3.6"/>{spin(0, 0, 14)}</g>'


def _i_play(c):
    return f'<path d="M-6,-10L10,0L-6,10Z" fill="{c}" fill-opacity=".2">{animate("fill-opacity", [.1, .5, .1], 1.8)}</path>'


def _i_warn(c):
    return f'<path d="M0,-13L13,10H-13Z"/><path d="M0,-4V3"/><circle cy="7" r="1.4" fill="{c}" stroke="none">{animate("opacity", [1, .2, 1], 1.2)}</circle>'


def _i_road(c):
    p_ = "M-13,12C-13,2 0,6 0,-2C0,-8 9,-6 12,-12"
    return (f'<path d="{p_}" stroke-dasharray="2 4"/><circle cx="-13" cy="12" r="2.8" fill="{c}" stroke="none"/><path d="M12,-15V-6M12,-15L18,-12L12,-9" stroke-width="2"/>'
            f'<circle r="2.6" fill="{WHITE}" stroke="none">{motion(p_, 3)}</circle>')


def _i_doc(c):
    return '<path d="M-9,-14H5L11,-8V14H-9Z"/><path d="M5,-14V-8H11"/><path d="M-4,-2H6M-4,3H6" stroke-opacity=".7"/>'


HEADERS = [("features", "Features", _i_features), ("how-it-works", "How it works", _i_flow), ("ai-vision", "AI vision", _i_eye), ("hardware", "Hardware", _i_chip),
           ("wiring", "Wiring", _i_wire), ("setup", "Setup", _i_gear), ("usage", "Usage", _i_play), ("safety", "Safety", _i_warn),
           ("roadmap", "Roadmap", _i_road), ("license", "License", _i_doc)]


def build_header(label, icon):
    W, H = 1200, 84
    tw = len(label) * 21 + 30
    d = [lin("hg", 100, 0, 100 + tw, 0, BRAND_STOPS), lin("hi", 22, 14, 82, 66, GOLD_STOPS),
         lin("hl", 100, 0, 1180, 0, [(0, RED, .9), (.45, ORANGE, .5), (1, GOLD, 0)]),
         (f'<linearGradient id="hs" gradientUnits="userSpaceOnUse" x1="100" y1="10" x2="300" y2="70" gradientTransform="translate(-300 0)">'
          f'<stop offset="0" stop-color="{WHITE}" stop-opacity="0"/><stop offset=".5" stop-color="{WHITE}" stop-opacity=".95"/><stop offset="1" stop-color="{WHITE}" stop-opacity="0"/>'
          f'<animateTransform attributeName="gradientTransform" type="translate" values="-300 0;-300 0;{tw + 40} 0;{tw + 40} 0" keyTimes="0;.5;.78;1" dur="7s" repeatCount="indefinite"/></linearGradient>'),
         glow_filter("hf", 2.6)]
    hp, _ = hexagon(52, 40, 27)
    b = [f'<circle cx="52" cy="40" r="34" stroke="{ORANGE}" stroke-opacity=".6" stroke-width="1.4" stroke-dasharray="3 7">{spin(52, 40, 14)}</circle>',
         f'<path d="{hp}" fill="#180807" stroke="url(#hi)" stroke-width="2.8" stroke-linejoin="round"/>',
         f'<g transform="translate(52 40)" stroke="{GOLD}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" fill="none" filter="url(#hf)">{icon(GOLD)}</g>',
         text(100, 52, label, 36, "url(#hg)", "sans", 800, ls=.5), text(100, 52, label, 36, "url(#hs)", "sans", 800, ls=.5),
         f'<line x1="100" y1="68" x2="1180" y2="68" stroke="url(#hl)" stroke-width="2" stroke-linecap="round"/>',
         f'<line x1="100" y1="68" x2="1180" y2="68" stroke="{GOLD}" stroke-opacity=".25" stroke-width="7" stroke-linecap="round" stroke-dasharray="90 990">{animate("stroke-dashoffset", [0, -1080], 4.2)}</line>',
         f'<line x1="100" y1="68" x2="1180" y2="68" stroke="{PALEGOLD}" stroke-width="2.2" stroke-linecap="round" stroke-dasharray="46 1034">{animate("stroke-dashoffset", [0, -1080], 4.2)}</line>',
         f'<rect x="1172" y="64" width="8" height="8" rx="1.5" fill="{ORANGE}" fill-opacity=".8" transform="rotate(45 1176 68)">{animate("fill-opacity", [.8, .2, .8], 2)}</rect>']
    return doc(W, H, "".join(b), "".join(d), label, f"Animated section header: {label}.")

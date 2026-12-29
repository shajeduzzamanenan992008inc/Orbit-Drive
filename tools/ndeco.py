"""Decorative README parts: typing line, badges, dividers, footer, section headers."""
from ncommon import *


def build_typing():
    W, H = 900, 68
    fs = 22
    cw = fs * 0.6
    lines = ["AI core. AI brain. Always evolving.", "A Python project that learns and adapts.", "Welcome to OMEGA NEXUS PRIME."]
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
    b.append(f'<rect y="22" width="10" height="27" rx="1.5" fill="{GOLD}" x="{n(W / 2)}">{animate("x", cx, C, kt=ckt, calc="discrete")}{animate("opacity", [1, 0], .9, calc="discrete")}</rect>')
    return doc(W, H, "".join(b), "".join(d), "OMEGA NEXUS PRIME tagline", "Typewriter animation cycling through short lines about OMEGA NEXUS PRIME.")


def build_badges():
    items = [("Core online", MINT, True), ("Python", VIOLET, False), ("AI brain", CYAN, False), ("Evolving", MAGENTA, False)]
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
    return doc(int(x - gap + 4), h + 8, "".join(parts), "", "OMEGA NEXUS PRIME badges", "Animated badges: core online, Python, AI brain, evolving.")


def build_divider():
    W, H = 1200, 40
    xs = [40 + k * 140 for k in range(9)]
    d = [lin("dl", 40, 0, 1160, 0, [(0, CYAN, 0), (.12, CYAN, .9), (.5, VIOLET, .9), (.88, MAGENTA, .9), (1, MAGENTA, 0)]), glow_filter("df", 3)]
    b = [f'<line x1="40" y1="20" x2="1160" y2="20" stroke="url(#dl)" stroke-width="1.6"/>']
    for k, x in enumerate(xs):
        col = grad_color(BRAND_STOPS, k / 8)
        fv, fk = pulse_track([max(0, k * .5 - .15)], .8, 6.0, hi=1, lo=.3)
        b.append(f'<circle cx="{x}" cy="20" r="5.5" fill="{VOID}" stroke="{col}" stroke-width="2"/><circle cx="{x}" cy="20" r="2.4" fill="{col}">{animate("opacity", fv, 6.0, kt=fk)}</circle>')
    b.append(f'<circle cx="600" cy="20" r="11" stroke="{GOLD}" stroke-opacity=".8" stroke-width="1.4" stroke-dasharray="3 5">{spin(600, 20, 8)}</circle>')
    b.append(f'<circle cy="20" r="3.4" fill="{WHITE}" filter="url(#df)" opacity="0" cx="{xs[0]}">'
             f'{animate("cx", [str(x) for x in xs] + [str(xs[-1])], 6.0, kt=[k * .5 / 6 for k in range(9)] + [1])}'
             f'{animate("opacity", [0, 1, 1, 0, 0], 6.0, kt=[0, .02, 4.0 / 6, 4.2 / 6, 1])}</circle>')
    return doc(W, H, "".join(b), "".join(d), "Neural divider", "Divider with a signal hopping from node to node.")


def build_divider_wave():
    W, H, P = 1200, 56, 240

    def y(x):
        return 28 + 9 * math.sin(2 * math.pi * x / 120) + 5 * math.sin(2 * math.pi * x / 48 + 1) + 3.5 * math.sin(2 * math.pi * x / 30 + 2)
    path = "M" + "L".join(f"{x},{n(y(x), 1)}" for x in range(0, W + P + 1, 4))
    mv = animate_t("translate", ["0 0", f"{-P} 0"], 6)
    d = [lin("wg", 0, 0, W, 0, [(0, CYAN, 0), (.15, CYAN, .95), (.5, VIOLET, 1), (.85, MAGENTA, .95), (1, MAGENTA, 0)]),
         f'<mask id="wm"><path d="{path}" stroke="#fff" stroke-width="2.4" stroke-linejoin="round">{mv}</path></mask>',
         f'<mask id="wm2"><path d="{path}" stroke="#fff" stroke-width="9" stroke-linejoin="round" stroke-opacity=".9">{mv}</path></mask>']
    b = [f'<rect width="{W}" height="{H}" fill="url(#wg)" mask="url(#wm2)" opacity=".28"/>', f'<rect width="{W}" height="{H}" fill="url(#wg)" mask="url(#wm)"/>']
    return doc(W, H, "".join(b), "".join(d), "Brainwave divider", "Flowing brainwave line used as a section divider.")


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
    rng = random.Random(33)
    d = [lin("fg", 505, 0, 695, 0, BRAND_STOPS), lin("fo", -150, -100, 150, 120, GOLD_STOPS), glow_filter("ff", 3)]
    b = []
    for i, (base, amp, lam, ph, dur, col) in enumerate([(122, 12, 600, 0.0, 15, CYAN), (140, 10, 400, 1.7, 11, VIOLET), (160, 8, 300, 3.2, 8, MAGENTA)]):
        area, crest = _wave(base, amp, lam, ph, W)
        d.append(lin(f"fa{i}", 0, base - 20, 0, 240, [(0, col, .30), (1, col, 0)]))
        b.append(f'<g>{animate_t("translate", ["0 0", f"{-lam} 0"], dur)}<path d="{area}" fill="url(#fa{i})"/>'
                 f'<path d="{crest}" stroke="{col}" stroke-opacity=".85" stroke-width="2" stroke-linejoin="round"/></g>')
    b.append(particles(rng, 22, W, H, [CYAN, VIOLET, MAGENTA, GOLD], dy=(-60, -110), dur=(6, 12), r=(.8, 2.0), op=(.3, .8), y0=.5))
    b.append(f'<g transform="translate(600 62) scale(.16)" filter="url(#ff)"><path d="{OM_RING_F}" stroke="url(#fo)" stroke-width="24" stroke-linejoin="round" stroke-linecap="round">{animate("stroke-opacity", [.75, 1, .75], 3)}</path></g>'
             f'<circle cx="600" cy="64" r="4.4" fill="{CYAN}">{animate("r", [3.4, 5, 3.4], 2.4)}</circle><g><circle cx="600" cy="26" r="3" fill="{MAGENTA}"/>{spin(600, 62, 6)}</g>')
    b.append(text(600, 190, "OMEGA NEXUS PRIME", 20, "url(#fg)", "sans", 800, anchor="middle", ls=8))
    b.append(text(600, 214, "AI core, AI brain, evolution", 13, LAV, "sans", 400, anchor="middle", ls=1.5))
    return doc(W, H, "".join(b), "".join(d), "OMEGA NEXUS PRIME footer", "Animated aurora footer with the Omega mark and floating particles.")


OM_RING_F = "M-150,112H-80L-118,62V-50L-70,-98H70L118,-50V62L80,112H150"


# ------------------------------------------------------------------ section headers
def _i_features(c):
    out = ""
    for i, (x, y) in enumerate([(-13, -13), (2, -13), (-13, 2), (2, 2)]):
        out += f'<rect x="{x}" y="{y}" width="11" height="11" rx="2.5" fill="{c}" fill-opacity="0">{animate("fill-opacity", [0, .55, 0, 0], 3.2, kt=[0, .12, .5, 1], begin=i * .8)}</rect>'
    return out


def _i_flow(c):
    return (f'<path d="M-12,10L0,-12L12,10Z" stroke-opacity=".6"/>' + "".join(f'<circle cx="{x}" cy="{y}" r="3.4" fill="{VOID}"/>' for x, y in [(-12, 10), (0, -12), (12, 10)])
            + f'<circle r="2.6" fill="{WHITE}" stroke="none">{motion("M-12,10L0,-12L12,10Z", 2.6)}</circle>')


def _i_core(c):
    return (f'<circle r="3.6" fill="{c}" stroke="none">{animate("r", [3, 5, 3], 2)}</circle><circle r="8.5"/><circle r="13" stroke-dasharray="2.5 4.5">{spin(0, 0, 9)}</circle>')


def _i_brain(c):
    return ('<path d="M-1,-12C-8,-12 -11,-4 -9,3C-8,8 -4,10 -1,9Z"/><path d="M1,-12C8,-12 11,-4 9,3C8,8 4,10 1,9Z"/>'
            f'<path d="M-6,-3H-3M3,-3H6M-5,3H-2M2,3H5" stroke-width="1.8" stroke-opacity=".8">{animate("stroke-opacity", [1, .2, 1], 1.8)}</path>')


def _i_evolve(c):
    p_ = "M-13,12H-6V5H1V-2H8V-9H14"
    return f'<path d="{p_}"/><circle r="2.6" fill="{WHITE}" stroke="none">{motion(p_, 2.8)}</circle>'


def _i_install(c):
    return f'<g>{animate_t("translate", ["0 0", "0 3", "0 0"], 1.6, kt=[0, .5, 1])}<path d="M0,-14V4M-7,-3L0,4L7,-3"/></g><path d="M-13,9V13H13V9"/>'


def _i_usage(c):
    return (f'<path d="M-6,-10L10,0L-6,10Z" fill="{c}" fill-opacity=".2">{animate("fill-opacity", [.1, .5, .1], 1.8)}</path>')


def _i_gear(c):
    pts = []
    for i in range(8):
        a = i * 45
        pts += [pol(0, 0, 9.5, a - 9), pol(0, 0, 13.5, a - 6), pol(0, 0, 13.5, a + 6), pol(0, 0, 9.5, a + 9)]
    dd = "M" + "L".join(f"{n(x)},{n(y)}" for x, y in pts) + "Z"
    return f'<g><path d="{dd}"/><circle r="3.6"/>{spin(0, 0, 14)}</g>'


def _i_road(c):
    p_ = "M-13,12C-13,2 0,6 0,-2C0,-8 9,-6 12,-12"
    return (f'<path d="{p_}" stroke-dasharray="2 4"/><circle cx="-13" cy="12" r="2.8" fill="{c}" stroke="none"/><path d="M12,-15V-6M12,-15L18,-12L12,-9" stroke-width="2"/>'
            f'<circle r="2.6" fill="{WHITE}" stroke="none">{motion(p_, 3)}</circle>')


def _i_branch(c):
    return ('<path d="M-8,-7V7M8,-6C8,3 -8,0 -8,6"/>' + "".join(f'<circle cx="{x}" cy="{y}" r="3.2" fill="{VOID}"/>' for x, y in [(-8, -10), (-8, 10), (8, -9)]))


def _i_doc(c):
    return '<path d="M-9,-14H5L11,-8V14H-9Z"/><path d="M5,-14V-8H11"/><path d="M-4,-2H6M-4,3H6" stroke-opacity=".7"/>'


HEADERS = [("features", "Features", _i_features), ("architecture", "Architecture", _i_flow), ("ai-core", "AI core", _i_core),
           ("ai-brain", "AI brain", _i_brain), ("evolution", "Evolution", _i_evolve), ("installation", "Installation", _i_install),
           ("usage", "Usage", _i_usage), ("configuration", "Configuration", _i_gear), ("roadmap", "Roadmap", _i_road),
           ("contributing", "Contributing", _i_branch), ("license", "License", _i_doc)]


def build_header(label, icon):
    W, H = 1200, 84
    tw = len(label) * 21 + 30
    d = [lin("hg", 100, 0, 100 + tw, 0, BRAND_STOPS), lin("hi", 22, 14, 82, 66, GOLD_STOPS),
         lin("hl", 100, 0, 1180, 0, [(0, CYAN, .9), (.45, VIOLET, .5), (1, MAGENTA, 0)]),
         (f'<linearGradient id="hs" gradientUnits="userSpaceOnUse" x1="100" y1="10" x2="300" y2="70" gradientTransform="translate(-300 0)">'
          f'<stop offset="0" stop-color="{WHITE}" stop-opacity="0"/><stop offset=".5" stop-color="{WHITE}" stop-opacity=".95"/><stop offset="1" stop-color="{WHITE}" stop-opacity="0"/>'
          f'<animateTransform attributeName="gradientTransform" type="translate" values="-300 0;-300 0;{tw + 40} 0;{tw + 40} 0" keyTimes="0;.5;.78;1" dur="7s" repeatCount="indefinite"/></linearGradient>'),
         glow_filter("hf", 2.6)]
    hp, _ = hexagon(52, 40, 27)
    b = [f'<circle cx="52" cy="40" r="34" stroke="{VIOLET}" stroke-opacity=".6" stroke-width="1.4" stroke-dasharray="3 7">{spin(52, 40, 14)}</circle>',
         f'<path d="{hp}" fill="#0A0624" stroke="url(#hi)" stroke-width="2.8" stroke-linejoin="round"/>',
         f'<g transform="translate(52 40)" stroke="{CYAN}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" fill="none" filter="url(#hf)">{icon(CYAN)}</g>',
         text(100, 52, label, 36, "url(#hg)", "sans", 800, ls=.5), text(100, 52, label, 36, "url(#hs)", "sans", 800, ls=.5),
         f'<line x1="100" y1="68" x2="1180" y2="68" stroke="url(#hl)" stroke-width="2" stroke-linecap="round"/>',
         f'<line x1="100" y1="68" x2="1180" y2="68" stroke="{GOLD}" stroke-opacity=".25" stroke-width="7" stroke-linecap="round" stroke-dasharray="90 990">{animate("stroke-dashoffset", [0, -1080], 4.2)}</line>',
         f'<line x1="100" y1="68" x2="1180" y2="68" stroke="{PALEGOLD}" stroke-width="2.2" stroke-linecap="round" stroke-dasharray="46 1034">{animate("stroke-dashoffset", [0, -1080], 4.2)}</line>',
         f'<rect x="1172" y="64" width="8" height="8" rx="1.5" fill="{GOLD}" fill-opacity=".8" transform="rotate(45 1176 68)">{animate("fill-opacity", [.8, .2, .8], 2)}</rect>']
    return doc(W, H, "".join(b), "".join(d), label, f"Animated section header: {label}.")

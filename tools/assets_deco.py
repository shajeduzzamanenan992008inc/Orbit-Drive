"""Decorative README parts: typing line, badges, dividers, footer, section headers."""
from common import *


# ------------------------------------------------------------------ typing line
def build_typing():
    W, H = 900, 68
    fs = 22
    cw = fs * 0.6
    lines = ["Telegram-Powered Android Management Platform",
             "Send a command in chat. Your device runs it.",
             "Check battery, network and status from anywhere."]
    dt, de, hold, gap = 0.055, 0.012, 2.1, 0.45
    t = 0.4
    sched = []
    for s in lines:
        N = len(s)
        ev = [(t, 0)]
        tt = t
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
    b = []
    cur = []
    for j, s in enumerate(lines):
        N = len(s)
        tw = N * cw
        x0 = (W - tw) / 2
        ev = sched[j]
        kt = [0] + [te / C for te, _ in ev] + [1]
        vals = [0] + [k * cw for _, k in ev] + [0]
        d.append(f'<clipPath id="c{j}"><rect x="{n(x0)}" y="12" height="44" width="0">'
                 f'{animate("width", [n(v) for v in vals], C, kt=kt, calc="discrete")}</rect></clipPath>')
        b.append(f'<g clip-path="url(#c{j})">' + text(x0, 44, s, fs, "url(#tg)", "mono", 600, tl=tw) + '</g>')
        for te, k in ev:
            cur.append((te, x0 + k * cw))
    ckt = [0] + [te / C for te, _ in cur] + [1]
    cx = [n(W / 2)] + [n(x) for _, x in cur] + [n(cur[-1][1])]
    b.append(f'<rect y="22" width="10" height="27" rx="1.5" fill="{CYAN}" x="{n(W / 2)}">'
             f'{animate("x", cx, C, kt=ckt, calc="discrete")}{animate("opacity", [1, 0], 0.9, calc="discrete")}</rect>')
    return doc(W, H, "".join(b), "".join(d), "T.A.R.M.S. tagline",
               "Typewriter animation cycling through the T.A.R.M.S. tagline and key benefits.")


# ------------------------------------------------------------------ badges
def build_badges():
    items = [("System online", GREEN, True), ("Telegram-powered", BLUE, False),
             ("Android management", GREEN, False), ("Remote control", CYAN, False)]
    fs, gap, h = 14, 12, 34
    x = 4
    parts = []
    for i, (label, col, dot) in enumerate(items):
        tl = len(label) * 7.6
        w = tl + (54 if dot else 36)
        path = rrect(x, 4, w, h, 17)
        g = (f'<path d="{path}" fill="{PANEL}" fill-opacity=".92" stroke="{EDGE}" stroke-width="1.2"/>'
             + comet_border(path, col, 2, 0.2, 4.6, begin=-i * 1.15))
        tx = x + (38 if dot else 18)
        if dot:
            g += (f'<circle cx="{n(x + 21)}" cy="{4 + h / 2}" r="4.4" fill="{col}"/>'
                  f'<circle cx="{n(x + 21)}" cy="{4 + h / 2}" r="4.4" stroke="{col}" stroke-width="1.4">'
                  f'{animate("r", [4.4, 12], 1.8)}{animate("stroke-opacity", [.9, 0], 1.8)}</circle>')
        g += text(tx, 4 + h / 2 + 5, label, fs, FROST, "sans", 600, tl=tl)
        parts.append(g)
        x += w + gap
    W = int(x - gap + 4)
    return doc(W, h + 8, "".join(parts), "", "T.A.R.M.S. badges",
               "Animated badges: system online, Telegram-powered, Android management, remote control.")


# ------------------------------------------------------------------ dividers
def build_divider():
    W, H = 1200, 40
    d = [lin("dl", 40, 0, 592, 0, [(0, BLUE, 0), (1, CYAN, .85)]),
         lin("dr", 608, 0, 1160, 0, [(0, CYAN, .85), (1, GREEN, 0)]),
         glow_filter("df", 3)]
    b = [f'<line x1="40" y1="20" x2="592" y2="20" stroke="url(#dl)" stroke-width="1.6"/>'
         f'<line x1="608" y1="20" x2="1160" y2="20" stroke="url(#dr)" stroke-width="1.6"/>']
    for x in (170, 300, 430, 770, 900, 1030):
        b.append(f'<rect x="{x - 2}" y="18" width="4" height="4" rx="1" fill="{BLUE if x < 600 else GREEN}" fill-opacity=".5"/>')
    for side, col in ((-1, CYAN), (1, CYAN)):
        for k in range(2):
            b.append(f'<circle cy="20" r="3" fill="{col}" filter="url(#df)" opacity="0" cx="600">'
                     f'{animate("cx", [600, 600 + side * 560], 3.6, begin=-k * 1.8)}'
                     f'{animate("opacity", [0, 1, 1, 0], 3.6, kt=[0, .12, .75, 1], begin=-k * 1.8)}</circle>')
    hp, _ = hexagon(600, 20, 11)
    b.append(f'<g filter="url(#df)"><path d="{hp}" fill="#06112A" stroke="{CYAN}" stroke-width="2" stroke-linejoin="round">'
             f'{animate("stroke-opacity", [1, .45, 1], 2.4)}</path>'
             f'<circle cx="600" cy="20" r="2.6" fill="{WHITE}"/></g>'
             f'<circle cx="600" cy="20" r="16" stroke="{BLUE}" stroke-opacity=".5" stroke-width="1" stroke-dasharray="3 6">{spin(600, 20, 8)}</circle>')
    return doc(W, H, "".join(b), "".join(d), "Divider", "Animated section divider with pulses travelling out from a central hexagon.")


def build_divider_pulse():
    W, H = 1200, 64
    base = 34
    beat = "q10,-9 20,0 h12 l6,5 l8,-34 l10,46 l6,-17 h10 q12,-12 24,0"
    p = f"M0,{base}"
    xs = [150, 420, 690, 960]
    cur = 0
    for x in xs:
        p += f"H{x}{beat}"
    p += f"H{W}"
    d = [lin("pg", 0, 0, W, 0, [(0, BLUE, 0.1), (0.5, CYAN, 1), (1, GREEN, 0.1)]),
         lin("pg2", 0, 0, W, 0, [(0, BLUE, 0), (0.15, BLUE, .5), (0.85, GREEN, .5), (1, GREEN, 0)])]
    b = [f'<path d="{p}" stroke="url(#pg2)" stroke-width="1.8" stroke-linejoin="round" stroke-linecap="round"/>']
    anim = animate("stroke-dashoffset", [0, -1], 3.6)
    ex = f'pathLength="1" stroke-dasharray=".12 .88"'
    b.append(f'<path d="{p}" stroke="{CYAN}" stroke-opacity=".12" stroke-width="12" stroke-linecap="round" stroke-linejoin="round" {ex}>{anim}</path>')
    b.append(f'<path d="{p}" stroke="{CYAN}" stroke-opacity=".28" stroke-width="6" stroke-linecap="round" stroke-linejoin="round" {ex}>{anim}</path>')
    b.append(f'<path d="{p}" stroke="{WHITE}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" {ex}>{anim}</path>')
    return doc(W, H, "".join(b), "".join(d), "Pulse divider", "Heartbeat-style divider with a light pulse travelling along the line.")


# ------------------------------------------------------------------ footer
def _wave(base, amp, lam, phase, W, step=12):
    total = W + lam + 40
    pts = []
    x = -40
    while x <= total:
        pts.append((x, base + amp * math.sin(2 * math.pi * x / lam + phase)))
        x += step
    d = "M" + "L".join(f"{n(px)},{n(py, 1)}" for px, py in pts)
    return d + f"L{total},300L-40,300Z", d


def build_footer():
    W, H = 1200, 230
    rng = random.Random(23)
    d = [lin("fg", 0, 0, W, 0, BRAND_STOPS), lin("ft", 505, 0, 695, 0, BRAND_STOPS), glow_filter("ff", 3),
         lin("fs", 0, 0, W, 0, [(0, BLUE, .0), (0.2, BLUE, .9), (0.8, GREEN, .9), (1, GREEN, 0)]),
         lin("fl", 0, 100, 0, 230, [(0, BLUE, .22), (1, GREEN, .06)])]
    b = []
    for base, amp, lam, ph, dur, op in [(118, 11, 600, 0.0, 14, .55), (138, 9, 400, 1.6, 10, .8), (158, 7, 300, 3.1, 7, 1.0)]:
        area, crest = _wave(base, amp, lam, ph, W)
        b.append(f'<g opacity="{op}"><g><path d="{area}" fill="url(#fl)"/>'
                 f'<path d="{crest}" stroke="url(#fs)" stroke-width="2" stroke-linejoin="round"/>'
                 f'{animate_t("translate", ["0 0", f"{-lam} 0"], dur)}</g></g>')
    b.append(particles(rng, 22, W, H, [BLUE, CYAN, GREEN], dy=(-60, -110), dur=(6, 12), r=(0.8, 2.0), op=(0.3, 0.8), y0=0.5))
    hp, _ = hexagon(600, 52, 21)
    b.append(f'<g filter="url(#ff)"><path d="{hp}" fill="#06112A" stroke="url(#fg)" stroke-width="3" stroke-linejoin="round">'
             f'{animate("stroke-opacity", [.7, 1, .7], 3)}</path>'
             f'<path d="M592,45H608M600,45V60" stroke="{CYAN}" stroke-width="3.2" stroke-linecap="round"/></g>'
             f'<g><circle cx="600" cy="19" r="3" fill="{GREEN}"/>{spin(600, 52, 6)}</g>')
    b.append(text(600, 186, "T.A.R.M.S.", 20, "url(#ft)", "sans", 800, anchor="middle", ls=9))
    b.append(text(600, 208, "Remote device management", 13, "#B9CCE6", "sans", 400, anchor="middle", ls=1.5))
    return doc(W, H, "".join(b), "".join(d), "T.A.R.M.S. footer",
               "Animated footer with flowing waves, floating particles and the T.A.R.M.S. mark.")


# ------------------------------------------------------------------ section headers
def _i_features(c):
    out = ""
    for i, (x, y) in enumerate([(-13, -13), (2, -13), (-13, 2), (2, 2)]):
        out += (f'<rect x="{x}" y="{y}" width="11" height="11" rx="2.5" fill="{c}" fill-opacity="0">'
                f'{animate("fill-opacity", [0, .55, 0, 0], 3.2, kt=[0, .12, .5, 1], begin=i * 0.8)}</rect>')
    return out


def _i_flow(c):
    return (f'<path d="M-12,10L0,-12L12,10Z" stroke-opacity=".6"/>'
            f'<circle cx="-12" cy="10" r="3.4" fill="{VOID}"/><circle cx="0" cy="-12" r="3.4" fill="{VOID}"/><circle cx="12" cy="10" r="3.4" fill="{VOID}"/>'
            f'<circle r="2.6" fill="{WHITE}" stroke="none">{motion("M-12,10L0,-12L12,10Z", 2.6)}</circle>')


def _i_term(c):
    return (f'<path d="M-12,-8L-3,0L-12,8"/><path d="M2,10H13">{animate("opacity", [1, 0, 1], 1.1, calc="discrete", kt=[0, .5, 1])}</path>')


def _i_install(c):
    return (f'<g>{animate_t("translate", ["0 0", "0 3", "0 0"], 1.6, kt=[0, .5, 1])}<path d="M0,-14V4M-7,-3L0,4L7,-3"/></g>'
            f'<path d="M-13,9V13H13V9"/>')


def _i_shield(c):
    return (f'<path d="M0,-14L12,-9V2C12,9 6,13 0,15C-6,13 -12,9 -12,2V-9Z"/>'
            f'<path d="M-5,1L-1,5L6,-4" stroke="{WHITE}" pathLength="1" stroke-dasharray="1 2">'
            f'{animate("stroke-dashoffset", [1, 0, 0, -1], 3.2, kt=[0, .3, .8, 1])}</path>')


def _i_road(c):
    p = "M-13,12C-13,2 0,6 0,-2C0,-8 9,-6 12,-12"
    return (f'<path d="{p}" stroke-dasharray="2 4"/><circle cx="-13" cy="12" r="2.8" fill="{c}" stroke="none"/>'
            f'<path d="M12,-15V-6M12,-15L18,-12L12,-9" stroke-width="2"/>'
            f'<circle r="2.6" fill="{WHITE}" stroke="none">{motion(p, 3)}</circle>')


def _i_branch(c):
    return (f'<path d="M-8,-7V7M8,-6C8,3 -8,0 -8,6"/><circle cx="-8" cy="-10" r="3.2" fill="{VOID}"/>'
            f'<circle cx="-8" cy="10" r="3.2" fill="{VOID}"/><circle cx="8" cy="-9" r="3.2" fill="{VOID}">'
            f'{animate("stroke", [c, WHITE, c], 2.2)}</circle>')


def _i_doc(c):
    return (f'<path d="M-9,-14H5L11,-8V14H-9Z"/><path d="M5,-14V-8H11"/><path d="M-4,-2H6M-4,3H6" stroke-opacity=".7"/>'
            f'<circle cx="3" cy="9" r="0.1" stroke="none"/>')


HEADERS = [("features", "Features", _i_features), ("how-it-works", "How it works", _i_flow),
           ("commands", "Commands", _i_term), ("installation", "Installation", _i_install),
           ("security", "Security", _i_shield), ("roadmap", "Roadmap", _i_road),
           ("contributing", "Contributing", _i_branch), ("license", "License", _i_doc)]


def build_header(label, icon):
    W, H = 1200, 84
    tw = len(label) * 21 + 30
    d = [lin("hg", 100, 0, 100 + tw, 0, BRAND_STOPS),
         lin("hi", 22, 14, 82, 66, BRAND_STOPS),
         lin("hl", 100, 0, 1180, 0, [(0, BLUE, .9), (0.45, CYAN, .45), (1, GREEN, 0)]),
         (f'<linearGradient id="hs" gradientUnits="userSpaceOnUse" x1="100" y1="10" x2="300" y2="70" gradientTransform="translate(-300 0)">'
          f'<stop offset="0" stop-color="{WHITE}" stop-opacity="0"/><stop offset=".5" stop-color="{WHITE}" stop-opacity=".95"/>'
          f'<stop offset="1" stop-color="{WHITE}" stop-opacity="0"/>'
          f'<animateTransform attributeName="gradientTransform" type="translate" values="-300 0;-300 0;{tw + 40} 0;{tw + 40} 0" '
          f'keyTimes="0;.5;.78;1" dur="7s" repeatCount="indefinite"/></linearGradient>'),
         glow_filter("hf", 2.6)]
    hp, _ = hexagon(52, 40, 27)
    b = [f'<circle cx="52" cy="40" r="34" stroke="{BLUE}" stroke-opacity=".55" stroke-width="1.4" stroke-dasharray="3 7">{spin(52, 40, 14)}</circle>',
         f'<path d="{hp}" fill="#06112A" stroke="url(#hi)" stroke-width="2.8" stroke-linejoin="round"/>',
         f'<g transform="translate(52 40)" stroke="{CYAN}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" fill="none" filter="url(#hf)">{icon(CYAN)}</g>',
         text(100, 52, label, 36, "url(#hg)", "sans", 800, ls=0.5),
         text(100, 52, label, 36, "url(#hs)", "sans", 800, ls=0.5),
         f'<line x1="100" y1="68" x2="1180" y2="68" stroke="url(#hl)" stroke-width="2" stroke-linecap="round"/>',
         f'<line x1="100" y1="68" x2="1180" y2="68" stroke="{CYAN}" stroke-opacity=".25" stroke-width="7" stroke-linecap="round" stroke-dasharray="90 990">{animate("stroke-dashoffset", [0, -1080], 4.2)}</line>',
         f'<line x1="100" y1="68" x2="1180" y2="68" stroke="{WHITE}" stroke-width="2.2" stroke-linecap="round" stroke-dasharray="46 1034">{animate("stroke-dashoffset", [0, -1080], 4.2)}</line>',
         f'<rect x="1172" y="64" width="8" height="8" rx="1.5" fill="{GREEN}" fill-opacity=".8" transform="rotate(45 1176 68)">{animate("fill-opacity", [.8, .2, .8], 2)}</rect>']
    return doc(W, H, "".join(b), "".join(d), label,
               f"Animated section header: {label}.")

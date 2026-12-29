"""Decorative README parts: typing line, badges, dividers, footer, section headers."""
from scommon import *
from semblem import SHIELD


def build_typing():
    W, H = 900, 68
    fs = 22
    cw = fs * 0.6
    lines = ["SMS & Payment Intelligence.", "Reads messages. Finds payments.", "End-to-end encrypted."]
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
    return doc(W, H, "".join(b), "".join(d), "NEX-ORA SMS Reader tagline", "Typewriter animation cycling through short lines about NEX-ORA SMS Reader.")


def build_badges():
    items = [("Reader online", EMERALD, True), ("End-to-end encrypted", GOLD, False), ("Android", CYAN, False), ("SMS & payments", SAPPHIRE, False)]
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
    return doc(int(x - gap + 4), h + 8, "".join(parts), "", "NEX-ORA SMS Reader badges", "Animated badges: reader online, end-to-end encrypted, Android, SMS and payments.")


def build_divider():
    W, H, C = 1200, 44, 5.0
    d = [lin("dl", 70, 0, 1130, 0, [(0, CYAN, 0), (.08, CYAN, .9), (.5, EMERALD, .9), (.92, GOLD, .9), (1, GOLD, 0)]), glow_filter("df", 3)]
    b = [f'<line x1="70" y1="22" x2="1130" y2="22" stroke="url(#dl)" stroke-width="1.6"/>',
         f'<g transform="translate(40 22)" stroke="{CYAN}" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" fill="none"><path d="M-13,-9H13V9H-13Z"/><path d="M-13,-9L0,2L13,-9"/></g>',
         f'<g transform="translate(1160 22)" stroke="{GOLD}" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" fill="none"><circle r="12"/><path d="M-5,0L-1,4L6,-4"/></g>']
    fv, fk = pulse_track([.63, 2.3, 3.97], .8, C, hi=1, lo=.45)
    b.append(f'<g transform="translate(600 22)" filter="url(#df)"><path d="M0,-14L12,-9V3C12,10 6,14 0,17C-6,14 -12,10 -12,3V-9Z" fill="#06161C" stroke="{EMERALD}" stroke-width="2.2" stroke-linejoin="round">{animate("stroke-opacity", fv, C, kt=fk)}</path>'
             f'<rect x="-4.5" y="-1" width="9" height="8" rx="2" fill="{GOLD}"/><path d="M-2.5,-1V-3.5A2.5,2.5 0 0 1 2.5,-3.5V-1" stroke="{GOLD}" stroke-width="1.6"/></g>')
    for k in range(3):
        bg = -k * (C / 3)
        b.append(f'<circle cy="22" r="3.6" fill="{CYAN}" filter="url(#df)" opacity="0" cx="70">{animate("cx", [70, 1130], C, begin=bg)}'
                 f'{animate("fill", [CYAN, EMERALD, GOLD], C, begin=bg)}{animate("opacity", [0, 1, 1, 0], C, kt=[0, .06, .9, 1], begin=bg)}</circle>')
    return doc(W, H, "".join(b), "".join(d), "Message to payment divider", "Divider: message packets travel through a lock and arrive as payments.")


def build_divider_pulse():
    W, H = 1200, 64
    base = 36
    tall = {210, 530, 850, 1090}
    p = f"M0,{base}"
    x = 0
    dots = ""
    for xs in range(60, W - 40, 60):
        if any(abs(xs - t) < 30 for t in tall):
            continue
        p += f"H{xs}l4,-6 l4,12 l4,-6"
    for tx in sorted(tall):
        p_pre = p
    # rebuild in order with tall spikes
    p = f"M0,{base}"
    marks = sorted([(xs, False) for xs in range(60, W - 40, 60) if not any(abs(xs - t) < 30 for t in tall)] + [(t, True) for t in tall])
    for xs, big in marks:
        if big:
            p += f"H{xs}l6,-24 l6,44 l6,-20"
            dots += f'<circle cx="{xs + 6}" cy="{base - 24}" r="3.6" fill="{GOLD}">{animate("opacity", [.3, 1, .3], 2, begin=-(xs % 7) * .2)}</circle>'
        else:
            p += f"H{xs}l4,-6 l4,12 l4,-6"
    p += f"H{W}"
    d = [lin("pg2", 0, 0, W, 0, [(0, CYAN, 0), (.12, CYAN, .5), (.88, EMERALD, .5), (1, EMERALD, 0)])]
    anim = animate("stroke-dashoffset", [0, -1], 3.6)
    ex = 'pathLength="1" stroke-dasharray=".12 .88"'
    b = [f'<path d="{p}" stroke="url(#pg2)" stroke-width="1.8" stroke-linejoin="round" stroke-linecap="round"/>',
         f'<path d="{p}" stroke="{CYAN}" stroke-opacity=".14" stroke-width="12" stroke-linecap="round" stroke-linejoin="round" {ex}>{anim}</path>',
         f'<path d="{p}" stroke="{CYAN}" stroke-opacity=".3" stroke-width="6" stroke-linecap="round" stroke-linejoin="round" {ex}>{anim}</path>',
         f'<path d="{p}" stroke="{WHITE}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" {ex}>{anim}</path>', dots]
    return doc(W, H, "".join(b), "".join(d), "Message traffic divider", "Message-traffic line with taller gold spikes for detected payments.")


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
    rng = random.Random(29)
    d = [lin("fg", 480, 0, 720, 0, BRAND_STOPS), lin("fgm", 0, 0, 1, 1, BRAND_STOPS, units="objectBoundingBox"), glow_filter("ff", 3)]
    b = []
    for i, (base, amp, lam, ph, dur, col) in enumerate([(122, 12, 600, 0.0, 15, CYAN), (140, 10, 400, 1.7, 11, EMERALD), (160, 8, 300, 3.2, 8, GOLD)]):
        area, crest = _wave(base, amp, lam, ph, W)
        d.append(lin(f"fa{i}", 0, base - 20, 0, 240, [(0, col, .30), (1, col, 0)]))
        b.append(f'<g>{animate_t("translate", ["0 0", f"{-lam} 0"], dur)}<path d="{area}" fill="url(#fa{i})"/><path d="{crest}" stroke="{col}" stroke-opacity=".85" stroke-width="2" stroke-linejoin="round"/></g>')
    b.append(particles(rng, 22, W, H, [CYAN, EMERALD, GOLD], dy=(-60, -110), dur=(6, 12), r=(.8, 2.0), op=(.3, .8), y0=.5))
    b.append(f'<g transform="translate(600 62) scale(.19) translate(-256 -258)" filter="url(#ff)"><path d="{SHIELD}" stroke="url(#fgm)" stroke-width="22" stroke-linejoin="round" fill="#06161C">{animate("stroke-opacity", [.75, 1, .75], 3)}</path>'
             f'<path d="M204,176H300M204,200H304M204,224H272" stroke="{FROST}" stroke-width="15" stroke-linecap="round" opacity=".85"/></g>'
             f'<g><circle cx="600" cy="22" r="3" fill="{GOLD}"/>{spin(600, 62, 6)}</g>')
    b.append(text(600, 190, "NEX-ORA SMS READER", 20, "url(#fg)", "sans", 800, anchor="middle", ls=8))
    b.append(text(600, 214, "SMS & payment intelligence", 13, LAV, "sans", 400, anchor="middle", ls=1.5))
    return doc(W, H, "".join(b), "".join(d), "NEX-ORA SMS Reader footer", "Animated footer with flowing waves, floating particles and the shield mark.")


# ------------------------------------------------------------------ section headers
def _i_features(c):
    out = ""
    for i, (x, y) in enumerate([(-13, -13), (2, -13), (-13, 2), (2, 2)]):
        out += f'<rect x="{x}" y="{y}" width="11" height="11" rx="2.5" fill="{c}" fill-opacity="0">{animate("fill-opacity", [0, .55, 0, 0], 3.2, kt=[0, .12, .5, 1], begin=i * .8)}</rect>'
    return out


def _i_flow(c):
    return ('<path d="M-12,10L0,-12L12,10Z" stroke-opacity=".6"/>' + "".join(f'<circle cx="{x}" cy="{y}" r="3.4" fill="{VOID}"/>' for x, y in [(-12, 10), (0, -12), (12, 10)])
            + f'<circle r="2.6" fill="{WHITE}" stroke="none">{motion("M-12,10L0,-12L12,10Z", 2.6)}</circle>')


def _i_security(c):
    return ('<path d="M0,-14L12,-9V2C12,9 6,13 0,15C-6,13 -12,9 -12,2V-9Z"/>'
            f'<path d="M-5,1L-1,5L6,-4" stroke="{WHITE}" pathLength="1" stroke-dasharray="1 2">{animate("stroke-dashoffset", [1, 0, 0, -1], 3.2, kt=[0, .3, .8, 1])}</path>')


def _i_download(c):
    return f'<g>{animate_t("translate", ["0 0", "0 3", "0 0"], 1.6, kt=[0, .5, 1])}<path d="M0,-14V4M-7,-3L0,4L7,-3"/></g><path d="M-13,9V13H13V9"/>'


def _i_install(c):
    hp, _ = hexagon(0, 0, 13)
    return f'<path d="{hp}"/><path d="M0,-13V0M0,0L-11,6.5M0,0L11,6.5" stroke-opacity=".8">{animate("stroke-opacity", [1, .3, 1], 2.4)}</path>'


def _i_key(c):
    return f'<circle cx="-6" cy="-6" r="5.5"/><path d="M-2,-2L12,12M7,7L11,3M10,10L14,6">{animate("stroke-opacity", [1, .4, 1], 2.4)}</path>'


def _i_usage(c):
    return f'<path d="M-6,-10L10,0L-6,10Z" fill="{c}" fill-opacity=".2">{animate("fill-opacity", [.1, .5, .1], 1.8)}</path>'


def _i_road(c):
    p_ = "M-13,12C-13,2 0,6 0,-2C0,-8 9,-6 12,-12"
    return (f'<path d="{p_}" stroke-dasharray="2 4"/><circle cx="-13" cy="12" r="2.8" fill="{c}" stroke="none"/><path d="M12,-15V-6M12,-15L18,-12L12,-9" stroke-width="2"/>'
            f'<circle r="2.6" fill="{WHITE}" stroke="none">{motion(p_, 3)}</circle>')


def _i_branch(c):
    return '<path d="M-8,-7V7M8,-6C8,3 -8,0 -8,6"/>' + "".join(f'<circle cx="{x}" cy="{y}" r="3.2" fill="{VOID}"/>' for x, y in [(-8, -10), (-8, 10), (8, -9)])


def _i_doc(c):
    return '<path d="M-9,-14H5L11,-8V14H-9Z"/><path d="M5,-14V-8H11"/><path d="M-4,-2H6M-4,3H6" stroke-opacity=".7"/>'


HEADERS = [("features", "Features", _i_features), ("how-it-works", "How it works", _i_flow), ("security", "Security", _i_security),
           ("download", "Download", _i_download), ("installation", "Installation", _i_install), ("setup", "Setup", _i_key),
           ("usage", "Usage", _i_usage), ("roadmap", "Roadmap", _i_road), ("contributing", "Contributing", _i_branch), ("license", "License", _i_doc)]


def build_header(label, icon):
    W, H = 1200, 84
    tw = len(label) * 21 + 30
    d = [lin("hg", 100, 0, 100 + tw, 0, BRAND_STOPS), lin("hi", 22, 14, 82, 66, GOLD_STOPS),
         lin("hl", 100, 0, 1180, 0, [(0, CYAN, .9), (.45, EMERALD, .5), (1, GOLD, 0)]),
         (f'<linearGradient id="hs" gradientUnits="userSpaceOnUse" x1="100" y1="10" x2="300" y2="70" gradientTransform="translate(-300 0)">'
          f'<stop offset="0" stop-color="{WHITE}" stop-opacity="0"/><stop offset=".5" stop-color="{WHITE}" stop-opacity=".95"/><stop offset="1" stop-color="{WHITE}" stop-opacity="0"/>'
          f'<animateTransform attributeName="gradientTransform" type="translate" values="-300 0;-300 0;{tw + 40} 0;{tw + 40} 0" keyTimes="0;.5;.78;1" dur="7s" repeatCount="indefinite"/></linearGradient>'),
         glow_filter("hf", 2.6)]
    hp, _ = hexagon(52, 40, 27)
    b = [f'<circle cx="52" cy="40" r="34" stroke="{EMERALD}" stroke-opacity=".6" stroke-width="1.4" stroke-dasharray="3 7">{spin(52, 40, 14)}</circle>',
         f'<path d="{hp}" fill="#06161C" stroke="url(#hi)" stroke-width="2.8" stroke-linejoin="round"/>',
         f'<g transform="translate(52 40)" stroke="{CYAN}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" fill="none" filter="url(#hf)">{icon(CYAN)}</g>',
         text(100, 52, label, 36, "url(#hg)", "sans", 800, ls=.5), text(100, 52, label, 36, "url(#hs)", "sans", 800, ls=.5),
         f'<line x1="100" y1="68" x2="1180" y2="68" stroke="url(#hl)" stroke-width="2" stroke-linecap="round"/>',
         f'<line x1="100" y1="68" x2="1180" y2="68" stroke="{GOLD}" stroke-opacity=".25" stroke-width="7" stroke-linecap="round" stroke-dasharray="90 990">{animate("stroke-dashoffset", [0, -1080], 4.2)}</line>',
         f'<line x1="100" y1="68" x2="1180" y2="68" stroke="{PALEGOLD}" stroke-width="2.2" stroke-linecap="round" stroke-dasharray="46 1034">{animate("stroke-dashoffset", [0, -1080], 4.2)}</line>',
         f'<rect x="1172" y="64" width="8" height="8" rx="1.5" fill="{GOLD}" fill-opacity=".8" transform="rotate(45 1176 68)">{animate("fill-opacity", [.8, .2, .8], 2)}</rect>']
    return doc(W, H, "".join(b), "".join(d), label, f"Animated section header: {label}.")

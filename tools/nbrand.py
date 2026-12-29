"""Brand assets: logo, wordmark, favicon, banner, social preview."""
from ncommon import *
from nletters import stroke_text
from nemblem import emblem, favicon_svg


def build_logo():
    d, b = emblem("L")
    return doc(512, 512, b, d, "OMEGA NEXUS PRIME logo",
               "Animated OMEGA NEXUS PRIME emblem: a gold Omega frame around a living AI core, with atomic orbits and five generation nodes.")


def build_favicon():
    d, b = favicon_svg()
    return doc(64, 64, b, d, "OMEGA NEXUS PRIME favicon", "Animated favicon: gold Omega, glowing core and an orbiting dot.")


def constellation(rng, W, H, count, p):
    pts = []
    tries = 0
    while len(pts) < count and tries < 4000:
        tries += 1
        x, y = rng.uniform(20, W - 20), rng.uniform(20, H - 20)
        if all((x - a) ** 2 + (y - b) ** 2 > 78 ** 2 for a, b in pts):
            pts.append((x, y))
    links = set()
    for i, (x, y) in enumerate(pts):
        near = sorted(range(len(pts)), key=lambda j: (pts[j][0] - x) ** 2 + (pts[j][1] - y) ** 2)[1:3]
        for j in near:
            links.add((min(i, j), max(i, j)))
    out = ""
    for i, j in sorted(links):
        out += f'<line x1="{n(pts[i][0])}" y1="{n(pts[i][1])}" x2="{n(pts[j][0])}" y2="{n(pts[j][1])}" stroke="{VIOLET}" stroke-opacity=".16" stroke-width="1"/>'
    for x, y in pts:
        out += f'<circle cx="{n(x)}" cy="{n(y)}" r="{n(rng.uniform(1.4, 2.6))}" fill="{LAV}" opacity=".3">{animate("opacity", [.15, .7, .15], rng.uniform(2.5, 5), begin=-rng.uniform(0, 5))}</circle>'
    sig = sorted(links)
    rng.shuffle(sig)
    for k, (i, j) in enumerate(sig[:7]):
        col = rng.choice([CYAN, MAGENTA, GOLD])
        dur = rng.uniform(1.6, 3.2)
        out += (f'<circle r="2.4" fill="{col}" opacity="0">{motion(f"M{n(pts[i][0])},{n(pts[i][1])}L{n(pts[j][0])},{n(pts[j][1])}", dur, begin=-rng.uniform(0, dur))}'
                f'{animate("opacity", [0, 1, 1, 0], dur, kt=[0, .15, .8, 1], begin=-rng.uniform(0, dur))}</circle>')
    return out


def hero(W, H, L, seed, p, hud=True, ttl="", dsc=""):
    rng = random.Random(seed)
    C, E0 = 16.0, 16.0 - 2.2
    ex, ey, es = L["em"]
    ox, oy, os_ = L["om"]
    tx, ty, ts = L["ti"]
    ss = L.get("ss", 1.0)
    ed, eb = emblem(p + "e")
    od, ob, oW, oH = stroke_text(p + "o", "OMEGA", ox, oy, os_, GOLD_STOPS, C, 0.3, 0.1, 0.6, track=40,
                                 shimmer=((5.0, 6.2), (10.0, 11.2)), glitch=())
    td, tb, tW, tH = stroke_text(p + "t", "NEXUS PRIME", tx, ty, ts, BRAND_STOPS, C, 1.1, 0.15, 0.75)
    Wt = tW * ts
    sub_y, chip_y = L["sub_y"], L["chip_y"]

    d = [ed, od, td,
         lin(f"{p}bg", 0, 0, W, H, [(0, "#050310"), (0.5, "#0B0724"), (1, "#050310")]),
         rad(f"{p}gl", ex + 170 * es / 0.66 * 0.66, ey + 170 * es / 0.66 * 0.66, 380 * es / 0.66, [(0, VIOLET, .34), (1, VIOLET, 0)]),
         rad(f"{p}gr", W * 0.86, H * 0.78, 420, [(0, MAGENTA, .16), (1, MAGENTA, 0)]),
         ('<pattern id="%shx" width="41.57" height="72" patternUnits="userSpaceOnUse">'
          '<path d="M20.78,0L41.57,12V36L20.78,48L0,36V12ZM0,36V60L20.78,72M41.57,36V60L20.78,72M20.78,48V72" '
          'stroke="#7A5CE0" stroke-opacity=".30" stroke-width="1" fill="none"/></pattern>') % p,
         rad(f"{p}mg", W / 2, H / 2, W * 0.6, [(0, "#fff", .95), (0.6, "#fff", .4), (1, "#fff", 0)]),
         f'<mask id="{p}mk"><rect width="{W}" height="{H}" fill="url(#{p}mg)"/></mask>',
         lin(f"{p}bm", 0, 0, 170, 0, [(0, VIOLET, 0), (0.88, VIOLET, .14), (1, WHITE, .5)]),
         lin(f"{p}top", 0, 0, W, 0, [(0, CYAN, 0), (0.5, VIOLET, 1), (1, MAGENTA, 0)]),
         lin(f"{p}bar", 0, 0, 0, 1, [(0, GOLD), (1, MAGENTA)], units="objectBoundingBox"),
         glow_filter(f"{p}f", 2.2)]

    def wipe(a, b, e0, e1, hi):
        return [0, 0, hi, hi, 0, 0], [0, a / C, b / C, e0 / C, e1 / C, 1]

    fs = 23 * ss
    w1, w2, w3 = 96 * ss, 112 * ss, 122 * ss
    p1x, p2x, p3x = tx, tx + Wt / 2, tx + Wt
    g1 = ((p1x + w1) + (p2x - w2 / 2)) / 2
    g2 = ((p2x + w2 / 2) + (p3x - w3)) / 2
    v, k = wipe(3.3, 4.3, E0 + 0.3, E0 + 0.8, Wt)
    d.append(f'<clipPath id="{p}c1"><rect x="{n(tx)}" y="{n(sub_y - 28 * ss)}" width="{n(Wt)}" height="{n(40 * ss)}">{animate("width", [n(x) for x in v], C, kt=k)}</rect></clipPath>')

    b = [f'<rect width="{W}" height="{H}" fill="url(#{p}bg)"/>',
         f'<rect width="{W}" height="{H}" fill="url(#{p}gl)"/><rect width="{W}" height="{H}" fill="url(#{p}gr)"/>',
         f'<g mask="url(#{p}mk)"><rect x="-42" y="-72" width="{W + 84}" height="{H + 144}" fill="url(#{p}hx)">{animate_t("translate", ["0 0", "41.57 72"], 9)}</rect></g>',
         constellation(rng, W, H, 30 if W > 1000 else 24, p),
         particles(rng, 24, W, H, [CYAN, VIOLET, GOLD, WHITE]),
         f'<g transform="translate({n(ex)} {n(ey)}) scale({n(es, 4)})">{eb}</g>', ob, tb]
    # subtitle row (justified to the title width) with diamond separators
    sub = ""
    for xx, anc, ww, label in ((p1x, None, w1, "AI core"), (p2x, "middle", w2, "AI brain"), (p3x, "end", w3, "Evolution")):
        sub += text(xx, sub_y, label, fs, LAV, "sans", 700, anchor=anc, tl=ww)
    for gx in (g1, g2):
        sub += f'<rect x="{n(gx - 3.5 * ss)}" y="{n(sub_y - 12 * ss)}" width="{n(7 * ss)}" height="{n(7 * ss)}" fill="{GOLD}" transform="rotate(45 {n(gx)} {n(sub_y - 8.5 * ss)})"/>'
    b.append(f'<g clip-path="url(#{p}c1)">{sub}</g>')
    # chips
    chips, cx_ = "", tx
    for label, col, dot in [("Core online", MINT, True), ("Python", VIOLET, False), ("AI brain", CYAN, False), ("Evolving", MAGENTA, False)]:
        fsz, tl_ = 14 * ss, len(label) * 7.4 * ss
        cw_, ch_ = tl_ + (48 if dot else 30) * ss, 30 * ss
        chips += (f'<rect x="{n(cx_)}" y="{n(chip_y)}" width="{n(cw_)}" height="{n(ch_)}" rx="{n(ch_ / 2)}" fill="{PANEL}" fill-opacity=".9" stroke="{col}" stroke-opacity=".65" stroke-width="1.2"/>')
        if dot:
            chips += (f'<circle cx="{n(cx_ + 17 * ss)}" cy="{n(chip_y + ch_ / 2)}" r="{n(4 * ss)}" fill="{col}"/>'
                      f'<circle cx="{n(cx_ + 17 * ss)}" cy="{n(chip_y + ch_ / 2)}" r="{n(4 * ss)}" stroke="{col}" stroke-width="1.4">{animate("r", [4 * ss, 11 * ss], 1.8)}{animate("stroke-opacity", [.9, 0], 1.8)}</circle>')
        chips += text(cx_ + (34 if dot else 15) * ss, chip_y + ch_ / 2 + fsz * 0.35, label, fsz, FROST, "sans", 600, tl=tl_)
        cx_ += cw_ + 12 * ss
    b.append(f'<g opacity="0">{chips}{animate("opacity", [0, 0, 1, 1, 0, 0], C, kt=[0, 4.4 / C, 5.0 / C, E0 / C, (E0 + .4) / C, 1])}</g>')

    if hud:
        hx = W - 262
        ht = ""
        for i, (k_, v_) in enumerate([("core", "online"), ("brain", "synced"), ("evolution", "active")]):
            ht += text(hx, 60 + i * 19, k_, 12, VIOLET, "mono", 400) + text(hx + 82, 60 + i * 19, v_, 12, LAV, "mono", 400)
        b.append(f'<g opacity="0">{ht}{animate("opacity", [0, 0, .9, .9, 0, 0], C, kt=[0, 4.0 / C, 4.8 / C, E0 / C, (E0 + .4) / C, 1])}</g>')
        bars = ""
        base = H - 50
        for i, hh in enumerate([16, 28, 42, 58, 76]):
            fv, fk = pulse_track([0.9 * i], 1.2, 5.0, hi=1.0, lo=.55)
            bars += (f'<rect x="{n(W - 214 + i * 30)}" y="{n(base - hh)}" width="16" height="{hh}" rx="3" fill="url(#{p}bar)" fill-opacity=".6">'
                     f'{animate("fill-opacity", fv, 5.0, kt=fk)}</rect>')
        b.append(f'<g>{bars}</g>')

    b.append(f'<rect x="-170" width="170" height="{H}" fill="url(#{p}bm)">{animate_t("translate", ["0 0", "0 0", f"{W + 340} 0", f"{W + 340} 0"], 11, kt=[0, .45, .75, 1])}</rect>')
    b.append(f'<rect x="1" y="1" width="{W - 2}" height="{H - 2}" stroke="{VIOLET}" stroke-opacity=".3" stroke-width="2"/>')
    b.append(f'<rect width="{W}" height="2.4" fill="url(#{p}top)">{animate("opacity", [.45, 1, .45], 4)}</rect>')
    b.append(f'<line x1="0" y1="{H - 1.5}" x2="{W}" y2="{H - 1.5}" stroke="{GOLD}" stroke-width="2.4" stroke-linecap="round" stroke-dasharray="140 {W}">{animate("stroke-dashoffset", [0, -(W + 140)], 5)}</line>')
    for (px, py, sx, sy) in [(16, 16, 1, 1), (W - 16, 16, -1, 1), (16, H - 16, 1, -1), (W - 16, H - 16, -1, -1)]:
        b.append(f'<path d="M{px},{py + 30 * sy}V{py}H{px + 30 * sx}" stroke="{GOLD}" stroke-width="2.2" stroke-linecap="square" stroke-opacity=".8">{animate("stroke-opacity", [.35, .95, .35], 3)}</path>')
    return doc(W, H, "".join(b), "".join(d), ttl, dsc)


def build_banner():
    return hero(1280, 400, dict(em=(50, 31, .66), om=(420, 54, .40), ti=(420, 112, 1.14), sub_y=268, chip_y=296, ss=1.0),
                seed=11, p="b", ttl="OMEGA NEXUS PRIME banner",
                dsc="Animated banner for OMEGA NEXUS PRIME: AI core, AI brain and evolution.")


def build_social():
    return hero(1280, 640, dict(em=(748, 105, .84), om=(70, 206, .34), ti=(70, 252, .88), sub_y=384, chip_y=408, ss=.88),
                seed=5, p="s", hud=False, ttl="OMEGA NEXUS PRIME social preview",
                dsc="Social preview card for OMEGA NEXUS PRIME.")


def build_wordmark():
    W, H = 800, 250
    ed, eb = emblem("we")
    od, ob, oW, _ = stroke_text("wo", "OMEGA", 268, 40, .32, GOLD_STOPS, 16, .3, .1, .6, track=40, shimmer=((5.0, 6.2), (10.0, 11.2)), glitch=())
    td, tb, tW, _ = stroke_text("wt", "NEXUS PRIME", 268, 90, .72, BRAND_STOPS, 16, 1.1, .15, .75)
    Wt = tW * .72
    body = (f'<g transform="translate(14 13) scale(.4375)">{eb}</g>' + ob + tb
            + text(268, 90 + 72 + 36, "AI core", 17, LAV, "sans", 700, tl=70)
            + f'<rect x="352" y="{90 + 72 + 24}" width="6" height="6" fill="{GOLD}" transform="rotate(45 355 {90 + 72 + 27})"/>'
            + text(372, 90 + 72 + 36, "AI brain", 17, LAV, "sans", 700, tl=80)
            + f'<rect x="466" y="{90 + 72 + 24}" width="6" height="6" fill="{GOLD}" transform="rotate(45 469 {90 + 72 + 27})"/>'
            + text(486, 90 + 72 + 36, "Evolution", 17, LAV, "sans", 700, tl=90))
    return doc(W, H, body, ed + od + td, "OMEGA NEXUS PRIME logo with wordmark", "Horizontal OMEGA NEXUS PRIME lockup.")

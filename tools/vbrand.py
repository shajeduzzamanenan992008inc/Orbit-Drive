"""Brand assets: logo, wordmark, favicon, banner, social preview."""
from vcommon import *
from vletters import stroke_text
from vemblem import emblem, favicon_svg, flame, flame_defs


def build_logo():
    d, b = emblem("L")
    return doc(512, 512, b, d, "VYRON-X logo", "Animated VYRON-X emblem: a wheel with a flame in its hub; an AI reticle locks on and water jets put the fire out.")


def build_favicon():
    d, b = favicon_svg()
    return doc(64, 64, b, d, "VYRON-X favicon", "Animated favicon: flickering flame with AI target brackets.")


def _ic_eye():
    return f'<path d="M-13,0Q0,-10 13,0Q0,10 -13,0Z"/><circle r="3.6" fill="currentColor">{animate("r", [3.6, 2.2, 3.6], 2)}</circle>'


def _ic_aim():
    return '<circle r="9"/><path d="M0,-14V-6M0,6V14M-14,0H-6M6,0H14"/>'


def _ic_drop():
    return '<path d="M0,-13C6,-5 9,-1 9,4A9,9 0 0 1 -9,4C-9,-1 -6,-5 0,-13Z"/>'


def hero(W, H, L, seed, p, side=True, ttl="", dsc=""):
    rng = random.Random(seed)
    C, E0 = 16.0, 13.8
    ex, ey, es = L["em"]
    tx, ty, ts = L["ti"]
    k = L.get("k", 1.0)
    ed, eb = emblem(p + "e")
    td, tb, tW, tH = stroke_text(p + "t", "VYRON-X", tx, ty, ts, BRAND_STOPS, C, .6, .16, .75, glitch=(7.1, 7.3, 10.7))
    Wt = tW * ts
    st_y, rule_y, tag_y, chip_y = L["st_y"], L["rule_y"], L["tag_y"], L["chip_y"]

    def wipe(a, b_, e0, e1, hi):
        return [0, 0, hi, hi, 0, 0], [0, a / C, b_ / C, e0 / C, e1 / C, 1]

    d = [ed, td, lin(f"{p}bg", 0, 0, W, H, [(0, "#070303"), (0.5, "#180706"), (1, "#070303")]),
         rad(f"{p}gl", ex + 170 * es / .66 * .66, ey + 170 * es / .66 * .66, 380 * es / .66, [(0, ORANGE, .30), (1, ORANGE, 0)]),
         rad(f"{p}gr", W * .9, H * .85, 420, [(0, CYAN, .10), (1, CYAN, 0)]),
         f'<pattern id="{p}sl" width="4" height="4" patternUnits="userSpaceOnUse"><rect width="4" height="1" fill="#fff" fill-opacity=".05"/></pattern>',
         f'<pattern id="{p}hz" width="28" height="28" patternUnits="userSpaceOnUse" patternTransform="rotate(45)"><rect width="14" height="28" fill="{GOLD}"/><rect x="14" width="14" height="28" fill="#140808"/></pattern>',
         f'<clipPath id="{p}hc"><rect x="{n(tx)}" y="{n(st_y)}" width="{n(Wt)}" height="{n(10 * k)}" rx="2"/></clipPath>',
         f'<clipPath id="{p}hb"><rect x="0" y="{H - 8}" width="{W}" height="8"/></clipPath>',
         lin(f"{p}bm", 0, 0, 170, 0, [(0, ORANGE, 0), (0.88, ORANGE, .13), (1, WHITE, .5)]), lin(f"{p}top", 0, 0, W, 0, [(0, RED, 0), (0.5, ORANGE, 1), (1, GOLD, 0)]),
         lin(f"{p}ln", tx, 0, tx + Wt, 0, [(0, RED, .9), (0.5, ORANGE, .5), (1, GOLD, 0)]), glow_filter(f"{p}f", 2.2)]
    v, kk = wipe(3.6, 4.8, E0 + .1, E0 + .6, Wt)
    d.append(f'<clipPath id="{p}c1"><rect x="{n(tx)}" y="{n(tag_y - 22 * k)}" width="{n(Wt)}" height="{n(30 * k)}">{animate("width", [n(x) for x in v], C, kt=kk)}</rect></clipPath>')

    b = [f'<rect width="{W}" height="{H}" fill="url(#{p}bg)"/>', f'<rect width="{W}" height="{H}" fill="url(#{p}gl)"/><rect width="{W}" height="{H}" fill="url(#{p}gr)"/>',
         particles(rng, 40, W, H, [ORANGE, GOLD, RED, WHITE], dy=(-90, -200), dur=(5, 11), r=(.8, 2.2), op=(.3, .9), y0=.3),
         f'<g transform="translate({n(ex)} {n(ey)}) scale({n(es, 4)})">{eb}</g>', tb,
         f'<g clip-path="url(#{p}hc)"><rect x="{n(tx - 40)}" y="{n(st_y)}" width="{n(Wt + 80)}" height="{n(10 * k)}" fill="url(#{p}hz)" opacity=".9">{animate_t("translate", ["0 0", "39.6 0"], 1.4)}</rect></g>']
    vr, kr = wipe(3.4, 4.2, E0 + .1, E0 + .5, Wt)
    b.append(f'<rect x="{n(tx)}" y="{n(rule_y)}" height="1.6" width="{n(Wt)}" fill="url(#{p}ln)">{animate("width", [n(x) for x in vr], C, kt=kr)}</rect>')
    tsp = f'<tspan fill="{CYAN}">AI-POWERED</tspan><tspan fill="{GOLD}"> FIRE FIGHTING CAR</tspan>'
    b.append(f'<g clip-path="url(#{p}c1)">' + text(tx, tag_y, "", 19 * k, GOLD, "sans", 700, tl=Wt, inner=tsp) + '</g>')
    chips, cx_ = "", tx
    for label, col, dot in [("System ready", MINT, True), ("AI-powered", CYAN, False), ("Fire fighting", ORANGE, False), ("Robot car", GOLD, False)]:
        fsz, tl_ = 14 * k, len(label) * 7.3 * k
        cw_, ch_ = tl_ + (48 if dot else 30) * k, 30 * k
        chips += f'<rect x="{n(cx_)}" y="{n(chip_y)}" width="{n(cw_)}" height="{n(ch_)}" rx="{n(ch_ / 2)}" fill="{PANEL}" fill-opacity=".9" stroke="{col}" stroke-opacity=".65" stroke-width="1.2"/>'
        if dot:
            chips += (f'<circle cx="{n(cx_ + 17 * k)}" cy="{n(chip_y + ch_ / 2)}" r="{n(4 * k)}" fill="{col}"/>'
                      f'<circle cx="{n(cx_ + 17 * k)}" cy="{n(chip_y + ch_ / 2)}" r="{n(4 * k)}" stroke="{col}" stroke-width="1.4">{animate("r", [4 * k, 11 * k], 1.8)}{animate("stroke-opacity", [.9, 0], 1.8)}</circle>')
        chips += text(cx_ + (34 if dot else 15) * k, chip_y + ch_ / 2 + fsz * .35, label, fsz, FROST, "sans", 600, tl=tl_)
        cx_ += cw_ + 10 * k
    b.append(f'<g opacity="0">{chips}{animate("opacity", [0, 0, 1, 1, 0, 0], C, kt=[0, 5.0 / C, 5.6 / C, E0 / C, (E0 + .4) / C, 1])}</g>')
    if side:
        cxs, ys = 1196, [96, 196, 296]
        col = ""
        for i, (yy, lab, ic, cc) in enumerate(zip(ys, ["Detect", "Aim", "Extinguish"], [_ic_eye, _ic_aim, _ic_drop], [CYAN, GOLD, ORANGE])):
            fv, fk = pulse_track([i * 1.2], 1.2, 4.0, hi=1, lo=.45)
            col += (f'<rect x="{cxs - 28}" y="{yy - 28}" width="56" height="56" rx="16" fill="{PANEL}" fill-opacity=".92"/>'
                    f'<rect x="{cxs - 28}" y="{yy - 28}" width="56" height="56" rx="16" stroke="{cc}" stroke-width="2" stroke-opacity=".5">{animate("stroke-opacity", fv, 4.0, kt=fk)}</rect>'
                    f'<g transform="translate({cxs} {yy})" stroke="{cc}" color="{cc}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" fill="none">{ic()}</g>'
                    + text(cxs, yy + 46, lab, 14, FROST, "sans", 700, anchor="middle"))
        for i, (c1, c2) in enumerate([(CYAN, GOLD), (GOLD, ORANGE)]):
            y1, y2 = ys[i] + 30, ys[i + 1] - 30
            col += (f'<line x1="{cxs}" y1="{y1 + 18}" x2="{cxs}" y2="{y2 - 8}" stroke="{EDGE}" stroke-width="2"/>'
                    f'<line x1="{cxs}" y1="{y1 + 18}" x2="{cxs}" y2="{y2 - 8}" stroke="{c2}" stroke-width="2.2" stroke-dasharray="4 7" stroke-linecap="round">{animate("stroke-dashoffset", [0, -11], .6)}</line>')
        b.append(f'<g opacity="0">{col}{animate("opacity", [0, 0, 1, 1, 0, 0], C, kt=[0, 4.2 / C, 5.0 / C, E0 / C, (E0 + .4) / C, 1])}</g>')
    b.append(f'<rect width="{W}" height="{H}" fill="url(#{p}sl)"/>')
    b.append(f'<g clip-path="url(#{p}hb)"><rect x="-40" y="{H - 8}" width="{W + 80}" height="8" fill="url(#{p}hz)" opacity=".8">{animate_t("translate", ["0 0", "39.6 0"], 1.6)}</rect></g>')
    b.append(f'<rect x="-170" width="170" height="{H}" fill="url(#{p}bm)">{animate_t("translate", ["0 0", "0 0", f"{W + 340} 0", f"{W + 340} 0"], 11, kt=[0, .45, .75, 1])}</rect>')
    b.append(f'<rect x="1" y="1" width="{W - 2}" height="{H - 9}" stroke="{ORANGE}" stroke-opacity=".3" stroke-width="2"/>')
    b.append(f'<rect width="{W}" height="2.4" fill="url(#{p}top)">{animate("opacity", [.45, 1, .45], 4)}</rect>')
    for (px, py, sx_, sy_) in [(16, 16, 1, 1), (W - 16, 16, -1, 1), (16, H - 24, 1, -1), (W - 16, H - 24, -1, -1)]:
        b.append(f'<path d="M{px},{py + 30 * sy_}V{py}H{px + 30 * sx_}" stroke="{GOLD}" stroke-width="2.2" stroke-linecap="square" stroke-opacity=".8">{animate("stroke-opacity", [.35, .95, .35], 3)}</path>')
    return doc(W, H, "".join(b), "".join(d), ttl, dsc)


def build_banner():
    return hero(1280, 400, dict(em=(50, 31, .66), ti=(420, 96, 1.25), st_y=60, rule_y=248, tag_y=276, chip_y=300, k=1.0), seed=4, p="b",
                ttl="VYRON-X banner", dsc="Animated banner: VYRON-X, an AI-powered fire fighting car.")


def build_social():
    return hero(1280, 640, dict(em=(748, 105, .84), ti=(70, 226, 1.0), st_y=190, rule_y=368, tag_y=396, chip_y=420, k=.88), seed=6, p="s", side=False,
                ttl="VYRON-X social preview", dsc="Social preview card for VYRON-X.")


def build_wordmark():
    W, H = 820, 250
    ed, eb = emblem("we")
    td, tb, tW, _ = stroke_text("wt", "VYRON-X", 268, 60, .95, BRAND_STOPS, 16, .6, .16, .75, glitch=(7.1, 7.3, 10.7))
    tsp = f'<tspan fill="{CYAN}">AI-POWERED</tspan><tspan fill="{GOLD}"> FIRE FIGHTING CAR</tspan>'
    body = f'<g transform="translate(14 13) scale(.4375)">{eb}</g>' + tb + text(268, 186, "", 16, GOLD, "sans", 700, tl=tW * .95, inner=tsp)
    return doc(W, H, body, ed + td, "VYRON-X logo with wordmark", "Horizontal VYRON-X lockup.")

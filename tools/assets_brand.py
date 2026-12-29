"""Brand assets: logo, wordmark, favicon, banner, social preview."""
from common import *
from letters import title
from emblem import emblem


# ------------------------------------------------------------------ logo
def build_logo():
    d, b = emblem("L")
    return doc(512, 512, b, d, "T.A.R.M.S. logo",
               "Animated T.A.R.M.S. emblem: rotating HUD rings, radar sweep, hexagon core and an Android phone showing a T.")


# ------------------------------------------------------------------ favicon
def build_favicon():
    defs = lin("fg", 8, 8, 56, 56, BRAND_STOPS) + rad("fp", 32, 18, 50, [(0, "#14306B"), (1, "#050A16")])
    hp, _ = hexagon(32, 32, 21)
    body = (f'<rect width="64" height="64" rx="15" fill="url(#fp)"/>'
            f'<rect x="1" y="1" width="62" height="62" rx="14" stroke="url(#fg)" stroke-opacity=".55" stroke-width="2"/>'
            f'<path d="{hp}" stroke="url(#fg)" stroke-width="3.6" stroke-linejoin="round">'
            f'{animate("stroke-opacity", [0.7, 1, 0.7], 2.4)}</path>'
            f'<path d="M23.5,25H40.5M32,25V43" stroke="{CYAN}" stroke-width="4.6" stroke-linecap="round">'
            f'{animate("stroke-opacity", [1, 0.65, 1], 2.4)}</path>'
            f'<g><circle cx="32" cy="5.6" r="3.4" fill="{GREEN}"/>{spin(32, 32, 4)}</g>')
    return doc(64, 64, body, defs, "T.A.R.M.S. favicon", "Animated T.A.R.M.S. favicon: hexagon, T and an orbiting dot.")


# ------------------------------------------------------------------ hero scene (banner + social preview)
def hero(W, H, em, tpos, ts, seed=11, cycle=16.0, p="b", hud=True, ttl="", dsc=""):
    rng = random.Random(seed)
    ex, ey, es = em
    tx, ty = tpos
    C = cycle
    E0 = C - 2.35                      # erase start (matches letters.title)
    td, tb, TW, TH = title(p + "t", tx, ty, ts, cycle=C)
    ed, eb = emblem(p + "e")

    sub_y = ty + ts * 174
    div_y = ty + ts * 194
    tag_y = ty + ts * 230
    chip_y = ty + ts * 254
    sub_fs, tag_fs = 26 * ts, 22 * ts
    TWs = TW * ts

    d = [td, ed,
         lin(f"{p}bg", 0, 0, W, H, [(0, "#050914"), (0.5, "#0A1530"), (1, "#050914")]),
         rad(f"{p}gl", ex + 170 * es * 2 / 2, ey + 170 * es * 2 / 2, 380 * es / 0.66,
             [(0, BLUE, .30), (1, BLUE, 0)]),
         rad(f"{p}gr", W * 0.88, H * 0.28, 430, [(0, GREEN, .15), (1, GREEN, 0)]),
         f'<pattern id="{p}gd" width="40" height="40" patternUnits="userSpaceOnUse">'
         f'<path d="M40,0H0V40" stroke="#3A63B5" stroke-opacity=".30" stroke-width="1"/></pattern>',
         rad(f"{p}mg", W / 2, H / 2, W * 0.58, [(0, "#fff", .95), (0.6, "#fff", .45), (1, "#fff", 0)]),
         f'<mask id="{p}mk"><rect width="{W}" height="{H}" fill="url(#{p}mg)"/></mask>',
         lin(f"{p}bm", 0, 0, 170, 0, [(0, CYAN, 0), (0.88, CYAN, .13), (1, WHITE, .5)]),
         lin(f"{p}sg", tx, 0, tx + TWs, 0, BRAND_STOPS),
         lin(f"{p}eq", W - 230, 0, W - 40, 0, BRAND_STOPS),
         lin(f"{p}ln", tx, 0, tx + TWs, 0, [(0, BLUE, 0.9), (0.5, CYAN, .5), (1, GREEN, 0)]),
         lin(f"{p}top", 0, 0, W, 0, [(0, BLUE, 0), (0.5, CYAN, 1), (1, GREEN, 0)])]

    def reveal(a, b, e0, e1, hi):
        return [0, 0, hi, hi, 0, 0], [0, a / C, b / C, e0 / C, e1 / C, 1]

    # clip rects (typewriter-style wipes)
    v, k = reveal(3.2, 4.3, E0 + 0.3, E0 + 0.8, TWs)
    d.append(f'<clipPath id="{p}c1"><rect x="{n(tx)}" y="{n(sub_y - 30 * ts)}" width="{n(TWs)}" height="{n(40 * ts)}">'
             f'{animate("width", [n(x) for x in v], C, kt=k)}</rect></clipPath>')
    tagw = 500 * ts
    v2, k2 = reveal(4.3, 5.9, E0 + 0.1, E0 + 0.6, tagw)
    d.append(f'<clipPath id="{p}c2"><rect x="{n(tx)}" y="{n(tag_y - 24 * ts)}" width="{n(tagw)}" height="{n(34 * ts)}">'
             f'{animate("width", [n(x) for x in v2], C, kt=k2)}</rect></clipPath>')

    b = []
    b.append(f'<rect width="{W}" height="{H}" fill="url(#{p}bg)"/>')
    b.append(f'<rect width="{W}" height="{H}" fill="url(#{p}gl)"/><rect width="{W}" height="{H}" fill="url(#{p}gr)"/>')
    # scrolling grid
    b.append(f'<g mask="url(#{p}mk)"><rect x="-40" y="-40" width="{W + 80}" height="{H + 80}" fill="url(#{p}gd)">'
             f'{animate_t("translate", ["0 0", "40 40"], 4)}</rect></g>')
    # big HUD rings (right)
    rx, ry = W - 100, H * 0.52
    ring = ""
    for r_, dur, cw, dash in [(150, 60, True, "2 9"), (112, 40, False, "46 18"), (74, 26, True, "18 12")]:
        ring += (f'<circle cx="{n(rx)}" cy="{n(ry)}" r="{r_}" stroke="{BLUE}" stroke-opacity=".20" stroke-width="1.4" '
                 f'stroke-dasharray="{dash}">{spin(rx, ry, dur, cw)}</circle>')
    b.append(f'<g>{ring}</g>')
    # particles
    b.append(particles(rng, 34 if W > 1000 else 20, W, H, [BLUE, CYAN, GREEN, WHITE]))
    # emblem
    b.append(f'<g transform="translate({n(ex)} {n(ey)}) scale({n(es, 4)})">{eb}</g>')
    # title
    b.append(tb)
    # subtitle
    b.append(f'<g clip-path="url(#{p}c1)">'
             + text(tx, sub_y, "REMOTE DEVICE MANAGEMENT", sub_fs, f"url(#{p}sg)", "sans", 800, tl=TWs) + '</g>')
    # rule under subtitle
    vr, kr = reveal(3.0, 3.9, E0 + 0.2, E0 + 0.6, TWs)
    b.append(f'<rect x="{n(tx)}" y="{n(div_y)}" height="{n(1.6 * ts, 2)}" width="{n(TWs)}" fill="url(#{p}ln)">'
             f'{animate("width", [n(x) for x in vr], C, kt=kr)}</rect>')
    b.append(f'<circle cy="{n(div_y + 0.8 * ts)}" r="{n(2.6 * ts)}" fill="{WHITE}" cx="{n(tx)}">'
             f'{animate("cx", [n(tx), n(tx + TWs)], 3.4)}'
             f'{animate("opacity", [0, 1, 1, 0], 3.4, kt=[0, .1, .85, 1])}</circle>')
    # tagline + cursor
    b.append(f'<g clip-path="url(#{p}c2)">'
             + text(tx, tag_y, "Telegram-Powered Android Management Platform", tag_fs, "#CFE3FA", "sans", 400, tl=tagw) + '</g>')
    cur_x = [n(tx + x) for x in v2]
    b.append(f'<rect y="{n(tag_y - 20 * ts)}" width="{n(3 * ts)}" height="{n(26 * ts)}" fill="{CYAN}" x="{n(tx)}">'
             f'{animate("x", cur_x, C, kt=k2)}'
             f'{animate("opacity", [1, 0], 0.9, calc="discrete")}</rect>')
    # chips
    chips = []
    cx_ = tx
    for label, col, dot in [("Online", GREEN, True), ("Telegram", BLUE, False), ("Android", GREEN, False), ("Remote control", CYAN, False)]:
        fs = 14 * ts
        tl_ = len(label) * 7.4 * ts
        cw_ = tl_ + (48 if dot else 30) * ts
        ch_ = 30 * ts
        g = (f'<rect x="{n(cx_)}" y="{n(chip_y)}" width="{n(cw_)}" height="{n(ch_)}" rx="{n(ch_ / 2)}" fill="{PANEL}" '
             f'fill-opacity=".85" stroke="{col}" stroke-opacity=".6" stroke-width="1.2"/>')
        tx0 = cx_ + (34 if dot else 15) * ts
        if dot:
            g += (f'<circle cx="{n(cx_ + 17 * ts)}" cy="{n(chip_y + ch_ / 2)}" r="{n(4 * ts)}" fill="{col}"/>'
                  f'<circle cx="{n(cx_ + 17 * ts)}" cy="{n(chip_y + ch_ / 2)}" r="{n(4 * ts)}" stroke="{col}" stroke-width="1.4">'
                  f'{animate("r", [4 * ts, 11 * ts], 1.8)}{animate("stroke-opacity", [0.9, 0], 1.8)}</circle>')
        g += text(tx0, chip_y + ch_ / 2 + fs * 0.35, label, fs, FROST, "sans", 600, tl=tl_)
        chips.append(g)
        cx_ += cw_ + 12 * ts
    cv, ck = [0, 0, 1, 1, 0, 0], [0, 5.8 / C, 6.4 / C, E0 / C, (E0 + 0.4) / C, 1]
    b.append(f'<g opacity="0">{"".join(chips)}{animate("opacity", cv, C, kt=ck)}</g>')

    # HUD readout (top right) + equaliser
    if hud:
        hx = W - 212
        hud_t = ""
        for i, (k_, v_) in enumerate([("uplink", "telegram bot api"), ("target", "android devices"), ("mode", "remote management")]):
            yy = 62 + i * 19
            hud_t += text(hx, yy, k_, 12, BLUE, "mono", 400) + text(hx + 62, yy, v_, 12, "#B9CCE6", "mono", 400)
        hv, hk = [0, 0, 0.9, 0.9, 0, 0], [0, 5.0 / C, 5.8 / C, E0 / C, (E0 + 0.4) / C, 1]
        b.append(f'<g opacity="0">{hud_t}{animate("opacity", hv, C, kt=hk)}</g>')
        eq = ""
        base = H - 34
        for i in range(14):
            hmax = rng.uniform(16, 44)
            hmin = rng.uniform(4, 9)
            dur = rng.uniform(1.1, 2.4)
            vals = [rng.uniform(hmin, hmax) for _ in range(4)]
            vals.append(vals[0])
            ys = [n(base - x) for x in vals]
            hs = [n(x) for x in vals]
            eq += (f'<rect x="{n(W - 230 + i * 14)}" width="8" rx="2" fill="url(#{p}eq)" fill-opacity=".85" '
                   f'y="{ys[0]}" height="{hs[0]}">{animate("height", hs, dur, begin=-i * 0.17)}'
                   f'{animate("y", ys, dur, begin=-i * 0.17)}</rect>')
        b.append(f'<g>{eq}</g>')

    # scan beam
    b.append(f'<rect x="-170" width="170" height="{H}" fill="url(#{p}bm)">'
             f'{animate_t("translate", ["0 0", "0 0", f"{W + 340} 0", f"{W + 340} 0"], 11, kt=[0, .45, .75, 1])}</rect>')
    # frame: border, running light, corner brackets
    b.append(f'<rect x="1" y="1" width="{W - 2}" height="{H - 2}" stroke="{BLUE}" stroke-opacity=".28" stroke-width="2"/>')
    b.append(f'<rect x="0" y="0" width="{W}" height="2.4" fill="url(#{p}top)">{animate("opacity", [0.45, 1, 0.45], 4)}</rect>')
    b.append(f'<line x1="0" y1="{H - 1.5}" x2="{W}" y2="{H - 1.5}" stroke="{CYAN}" stroke-width="2.4" stroke-linecap="round" '
             f'stroke-dasharray="140 {W}">{animate("stroke-dashoffset", [0, -(W + 140)], 5)}</line>')
    for (px, py, sx, sy) in [(16, 16, 1, 1), (W - 16, 16, -1, 1), (16, H - 16, 1, -1), (W - 16, H - 16, -1, -1)]:
        b.append(f'<path d="M{px},{py + 30 * sy}V{py}H{px + 30 * sx}" stroke="{CYAN}" stroke-width="2.2" '
                 f'stroke-linecap="square" stroke-opacity=".8">{animate("stroke-opacity", [0.35, 0.95, 0.35], 3)}</path>')
    return doc(W, H, "".join(b), "".join(d), ttl, dsc)


def build_banner():
    return hero(1280, 400, em=(50, 31, 0.66), tpos=(420, 64), ts=1.0, p="b",
                ttl="T.A.R.M.S. banner",
                dsc="Animated banner: T.A.R.M.S. Remote Device Management, a Telegram-powered Android management platform.")


def build_social():
    return hero(1280, 640, em=(748, 105, 0.84), tpos=(70, 178), ts=1.0, p="s", hud=False, seed=5,
                ttl="T.A.R.M.S. social preview",
                dsc="Social preview card for T.A.R.M.S. Remote Device Management.")


# ------------------------------------------------------------------ wordmark (horizontal lockup)
def build_wordmark():
    W, H = 780, 250
    ts = 0.70
    td, tb, TW, TH = title("w", 270, 54, ts, cycle=16.0)
    ed, eb = emblem("we")
    TWs = TW * ts
    defs = td + ed + lin("wsg", 270, 0, 270 + TWs, 0, BRAND_STOPS)
    body = (f'<g transform="translate(14 13) scale(.4375)">{eb}</g>' + tb
            + text(270, 54 + TH * ts + 34, "REMOTE DEVICE MANAGEMENT", 18, "url(#wsg)", "sans", 800, tl=TWs)
            + text(270, 54 + TH * ts + 62, "Telegram-Powered Android Management Platform", 15, "#CFE3FA", "sans", 400, tl=TWs * 0.9))
    return doc(W, H, body, defs, "T.A.R.M.S. logo with wordmark",
               "Horizontal T.A.R.M.S. lockup: animated emblem, wordmark and subtitle.")

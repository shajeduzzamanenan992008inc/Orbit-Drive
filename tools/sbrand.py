"""Brand assets: logo, wordmark, favicon, banner, social preview."""
from scommon import *
from sletters import stroke_text
from semblem import emblem, favicon_svg


def build_logo():
    d, b = emblem("L")
    return doc(512, 512, b, d, "NEX-ORA SMS Reader logo",
               "Animated NEX-ORA SMS Reader emblem: a shield holding an SMS bubble that is scanned, a payment coin and a lock.")


def build_favicon():
    d, b = favicon_svg()
    return doc(64, 64, b, d, "NEX-ORA SMS Reader favicon", "Animated favicon: shield, SMS bubble and payment coin with an orbiting dot.")


def rain(rng, W, H, cols):
    out = ""
    for _ in range(cols):
        x = rng.uniform(20, W - 20)
        dur = rng.uniform(9, 16)
        bg = -rng.uniform(0, dur)
        tsp = "".join(f'<tspan x="{n(x)}" dy="{16 if i else 0}">{rng.choice("01")}</tspan>' for i in range(7))
        out += (f'<text x="{n(x)}" y="0" class="mono" font-size="13" fill="{EMERALD}" opacity="0" text-anchor="middle">{tsp}'
                f'{animate_t("translate", ["0 -120", f"0 {H + 140}"], dur, begin=bg)}{animate("opacity", [0, .22, .22, 0], dur, kt=[0, .1, .8, 1], begin=bg)}</text>')
    return out


def _icon_sms():
    return '<path d="M-13,-10H13V6H-2L-9,12V6H-13Z"/><path d="M-7,-4H7M-7,1H3" stroke-width="1.8"/>'


def _icon_lock():
    return '<path d="M-6,-1V-6A6,6 0 0 1 6,-6V-1"/><rect x="-10" y="-1" width="20" height="14" rx="3.5"/><circle cy="6" r="1.8" fill="currentColor"/>'


def _icon_coin():
    return '<circle r="12"/><path d="M-5,0L-1,4L6,-4"/>'


def hero(W, H, L, seed, p, side=True, ttl="", dsc=""):
    rng = random.Random(seed)
    C, E0 = 16.0, 13.8
    ex, ey, es = L["em"]
    ox, oy, os_ = L["om"]
    tx, ty, ts = L["ti"]
    sx, sy, ss_ = L["sm"]
    k = L.get("k", 1.0)
    ed, eb = emblem(p + "e")
    od, ob, oW, _ = stroke_text(p + "o", "OMEGA", ox, oy, os_, GOLD_STOPS, C, .3, .1, .6, track=40, shimmer=((5.0, 6.2), (10.0, 11.2)), glitch=())
    td, tb, tW, _ = stroke_text(p + "t", "NEX-ORA", tx, ty, ts, BRAND_STOPS, C, 1.0, .14, .75)
    sd, sb, sW, _ = stroke_text(p + "s", "SMS READER", sx, sy, ss_, [(0, CYAN), (1, EMERALD)], C, 2.2, .08, .5, track=14, space=44, shimmer=((6.0, 7.0), (11.0, 12.0)), glitch=())
    Wt = tW * ts
    tag_y, chip_y = L["tag_y"], L["chip_y"]

    def wipe(a, b_, e0, e1, hi):
        return [0, 0, hi, hi, 0, 0], [0, a / C, b_ / C, e0 / C, e1 / C, 1]

    d = [ed, od, td, sd,
         lin(f"{p}bg", 0, 0, W, H, [(0, "#030B0E"), (0.5, "#07202A"), (1, "#030B0E")]),
         rad(f"{p}gl", ex + 170 * es / .66 * .66, ey + 170 * es / .66 * .66, 380 * es / .66, [(0, EMERALD, .26), (1, EMERALD, 0)]),
         rad(f"{p}gr", W * .88, H * .3, 420, [(0, GOLD, .12), (1, GOLD, 0)]),
         f'<pattern id="{p}dt" width="26" height="26" patternUnits="userSpaceOnUse"><circle cx="13" cy="13" r="1.1" fill="{CYAN}" fill-opacity=".38"/></pattern>',
         rad(f"{p}mg", W / 2, H / 2, W * .6, [(0, "#fff", .95), (0.6, "#fff", .4), (1, "#fff", 0)]),
         f'<mask id="{p}mk"><rect width="{W}" height="{H}" fill="url(#{p}mg)"/></mask>',
         lin(f"{p}bm", 0, 0, 170, 0, [(0, CYAN, 0), (0.88, CYAN, .13), (1, WHITE, .5)]),
         lin(f"{p}top", 0, 0, W, 0, [(0, CYAN, 0), (0.5, EMERALD, 1), (1, GOLD, 0)]),
         lin(f"{p}sg", tx, 0, tx + Wt, 0, BRAND_STOPS), lin(f"{p}ln", tx, 0, tx + Wt, 0, [(0, CYAN, .9), (0.5, EMERALD, .5), (1, GOLD, 0)])]
    v, kk = wipe(3.6, 4.8, E0 + .1, E0 + .6, Wt)
    d.append(f'<clipPath id="{p}c1"><rect x="{n(tx)}" y="{n(tag_y - 22 * k)}" width="{n(Wt)}" height="{n(30 * k)}">{animate("width", [n(x) for x in v], C, kt=kk)}</rect></clipPath>')

    b = [f'<rect width="{W}" height="{H}" fill="url(#{p}bg)"/>', f'<rect width="{W}" height="{H}" fill="url(#{p}gl)"/><rect width="{W}" height="{H}" fill="url(#{p}gr)"/>',
         f'<g mask="url(#{p}mk)"><rect x="-26" y="-26" width="{W + 52}" height="{H + 52}" fill="url(#{p}dt)">{animate_t("translate", ["0 0", "26 26"], 7)}</rect></g>',
         rain(rng, W, H, 10), particles(rng, 20, W, H, [CYAN, EMERALD, GOLD, WHITE]),
         f'<g transform="translate({n(ex)} {n(ey)}) scale({n(es, 4)})">{eb}</g>', ob, tb, sb]
    # identity line + rule
    vr, kr = wipe(3.4, 4.2, E0 + .1, E0 + .5, Wt)
    b.append(f'<rect x="{n(tx)}" y="{n(tag_y - 30 * k)}" height="1.6" width="{n(Wt)}" fill="url(#{p}ln)">{animate("width", [n(x) for x in vr], C, kt=kr)}</rect>')
    b.append(f'<g clip-path="url(#{p}c1)">' + text(tx, tag_y, "SMS & PAYMENT INTELLIGENCE", 18 * k, LAV, "sans", 600, tl=Wt) + '</g>')
    # chips
    chips, cx_ = "", tx
    for label, col, dot in [("Reader online", EMERALD, True), ("End-to-end encrypted", GOLD, False), ("Android", CYAN, False), ("SMS & payments", SAPPHIRE, False)]:
        fsz, tl_ = 14 * k, len(label) * 7.3 * k
        cw_, ch_ = tl_ + (48 if dot else 30) * k, 30 * k
        chips += f'<rect x="{n(cx_)}" y="{n(chip_y)}" width="{n(cw_)}" height="{n(ch_)}" rx="{n(ch_ / 2)}" fill="{PANEL}" fill-opacity=".9" stroke="{col}" stroke-opacity=".65" stroke-width="1.2"/>'
        if dot:
            chips += (f'<circle cx="{n(cx_ + 17 * k)}" cy="{n(chip_y + ch_ / 2)}" r="{n(4 * k)}" fill="{col}"/>'
                      f'<circle cx="{n(cx_ + 17 * k)}" cy="{n(chip_y + ch_ / 2)}" r="{n(4 * k)}" stroke="{col}" stroke-width="1.4">{animate("r", [4 * k, 11 * k], 1.8)}{animate("stroke-opacity", [.9, 0], 1.8)}</circle>')
        chips += text(cx_ + (34 if dot else 15) * k, chip_y + ch_ / 2 + fsz * .35, label, fsz, FROST, "sans", 600, tl=tl_)
        cx_ += cw_ + 10 * k
    b.append(f'<g opacity="0">{chips}{animate("opacity", [0, 0, 1, 1, 0, 0], C, kt=[0, 5.0 / C, 5.6 / C, E0 / C, (E0 + .4) / C, 1])}</g>')

    if side:   # SMS -> encrypted -> payment column
        cxs, ys = 1140, [96, 200, 304]
        col = ""
        for i, (yy, lab, ic, cc) in enumerate(zip(ys, ["SMS", "Encrypted", "Payment"], [_icon_sms, _icon_lock, _icon_coin], [CYAN, EMERALD, GOLD])):
            fv, fk = pulse_track([i * 1.2], 1.2, 4.0, hi=1, lo=.45)
            col += (f'<rect x="{cxs - 31}" y="{yy - 31}" width="62" height="62" rx="18" fill="{PANEL}" fill-opacity=".92"/>'
                    f'<rect x="{cxs - 31}" y="{yy - 31}" width="62" height="62" rx="18" stroke="{cc}" stroke-width="2" stroke-opacity=".5">{animate("stroke-opacity", fv, 4.0, kt=fk)}</rect>'
                    f'<g transform="translate({cxs} {yy})" stroke="{cc}" color="{cc}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" fill="none">{ic()}</g>'
                    + text(cxs + 44, yy + 5, lab, 15, FROST, "sans", 700))
        for i, (c1, c2) in enumerate([(CYAN, EMERALD), (EMERALD, GOLD)]):
            y1, y2 = ys[i] + 33, ys[i + 1] - 33
            col += (f'<line x1="{cxs}" y1="{y1}" x2="{cxs}" y2="{y2}" stroke="{EDGE}" stroke-width="2"/>'
                    f'<line x1="{cxs}" y1="{y1}" x2="{cxs}" y2="{y2}" stroke="{c2}" stroke-width="2.2" stroke-dasharray="4 7" stroke-linecap="round">{animate("stroke-dashoffset", [0, -11], .6)}</line>'
                    f'<circle r="3.6" fill="{c1}" filter="url(#{p}f)" opacity="0">{motion(f"M{cxs},{y1}L{cxs},{y2}", 1.6, begin=-i * .8)}{animate("fill", [c1, c2], 1.6, begin=-i * .8)}{animate("opacity", [0, 1, 1, 0], 1.6, kt=[0, .15, .8, 1], begin=-i * .8)}</circle>')
        b.append(f'<g opacity="0">{col}{animate("opacity", [0, 0, 1, 1, 0, 0], C, kt=[0, 4.2 / C, 5.0 / C, E0 / C, (E0 + .4) / C, 1])}</g>')
        d.append(glow_filter(f"{p}f", 2.2))

    b.append(f'<rect x="-170" width="170" height="{H}" fill="url(#{p}bm)">{animate_t("translate", ["0 0", "0 0", f"{W + 340} 0", f"{W + 340} 0"], 11, kt=[0, .45, .75, 1])}</rect>')
    b.append(f'<rect x="1" y="1" width="{W - 2}" height="{H - 2}" stroke="{EMERALD}" stroke-opacity=".3" stroke-width="2"/>')
    b.append(f'<rect width="{W}" height="2.4" fill="url(#{p}top)">{animate("opacity", [.45, 1, .45], 4)}</rect>')
    b.append(f'<line x1="0" y1="{H - 1.5}" x2="{W}" y2="{H - 1.5}" stroke="{GOLD}" stroke-width="2.4" stroke-linecap="round" stroke-dasharray="140 {W}">{animate("stroke-dashoffset", [0, -(W + 140)], 5)}</line>')
    for (px, py, sx_, sy_) in [(16, 16, 1, 1), (W - 16, 16, -1, 1), (16, H - 16, 1, -1), (W - 16, H - 16, -1, -1)]:
        b.append(f'<path d="M{px},{py + 30 * sy_}V{py}H{px + 30 * sx_}" stroke="{GOLD}" stroke-width="2.2" stroke-linecap="square" stroke-opacity=".8">{animate("stroke-opacity", [.35, .95, .35], 3)}</path>')
    return doc(W, H, "".join(b), "".join(d), ttl, dsc)


def build_banner():
    return hero(1280, 400, dict(em=(50, 31, .66), om=(420, 40, .34), ti=(420, 88, 1.2), sm=(420, 232, .40), tag_y=312, chip_y=334, k=1.0),
                seed=7, p="b", ttl="NEX-ORA SMS Reader banner", dsc="Animated banner: OMEGA NEX-ORA SMS Reader, SMS and payment intelligence, end-to-end encrypted.")


def build_social():
    return hero(1280, 640, dict(em=(748, 105, .84), om=(70, 160, .32), ti=(70, 206, 1.0), sm=(70, 332, .44), tag_y=432, chip_y=458, k=.9),
                seed=3, p="s", side=False, ttl="NEX-ORA SMS Reader social preview", dsc="Social preview card for NEX-ORA SMS Reader.")


def build_wordmark():
    W, H = 820, 250
    ed, eb = emblem("we")
    od, ob, oW, _ = stroke_text("wo", "OMEGA", 268, 30, .28, GOLD_STOPS, 16, .3, .1, .6, track=40, shimmer=((5.0, 6.2), (10.0, 11.2)), glitch=())
    td, tb, tW, _ = stroke_text("wt", "NEX-ORA", 268, 70, .85, BRAND_STOPS, 16, 1.0, .14, .75)
    sd, sb, sW, _ = stroke_text("ws", "SMS READER", 268, 164, .34, [(0, CYAN), (1, EMERALD)], 16, 2.2, .08, .5, track=14, space=44, shimmer=((6.0, 7.0), (11.0, 12.0)), glitch=())
    body = (f'<g transform="translate(14 13) scale(.4375)">{eb}</g>' + ob + tb + sb
            + text(268, 226, "SMS & PAYMENT INTELLIGENCE", 14, LAV, "sans", 600, tl=tW * .85))
    return doc(W, H, body, ed + od + td + sd, "NEX-ORA SMS Reader logo with wordmark", "Horizontal lockup of the NEX-ORA SMS Reader emblem and wordmark.")

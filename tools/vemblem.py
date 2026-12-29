"""VYRON-X emblem: a wheel whose hub holds a flame; AI reticle locks on, water jets put the fire out."""
from vcommon import *

FL_A = "M0,-166C8,-120 62,-98 62,-44C62,-14 40,0 0,0C-40,0 -62,-14 -62,-44C-62,-74 -46,-92 -34,-108C-30,-92 -18,-84 -8,-86C-14,-114 -12,-140 0,-166Z"
FL_B = "M6,-172C14,-124 64,-100 62,-46C60,-16 38,0 0,0C-40,0 -62,-12 -60,-42C-58,-72 -50,-96 -30,-112C-28,-94 -14,-86 -6,-90C-10,-118 -6,-146 6,-172Z"
FL_C = "M-4,-160C4,-118 58,-94 60,-42C62,-14 42,0 0,0C-42,0 -64,-16 -62,-46C-60,-76 -44,-90 -36,-104C-34,-90 -20,-82 -10,-84C-16,-112 -14,-138 -4,-160Z"


def flame_defs(p):
    return (lin(f"{p}fo", 0, 0, 0, -170, [(0, RED), (1, ORANGE)]) + lin(f"{p}fm", 0, 0, 0, -130, [(0, ORANGE), (1, GOLD)])
            + lin(f"{p}fc", 0, 0, 0, -90, [(0, GOLD), (1, WHITE)]))


def flame(p, dur=1.0, embers=6, seed=1, glow=None):
    """flame layers in local coordinates (origin = base centre, tip at about y=-166)"""
    rng = random.Random(seed)
    vals = [FL_A, FL_B, FL_C, FL_A]
    out = ""
    for fill, sc, d_ in ((f"url(#{p}fo)", 1.0, dur), (f"url(#{p}fm)", .72, dur * .85), (f"url(#{p}fc)", .42, dur * .7)):
        out += f'<path d="{FL_A}" fill="{fill}" transform="scale({sc})">{animate("d", vals, d_)}</path>'
    if glow:
        out = f'<g filter="url(#{glow})">{out}</g>'
    for _ in range(embers):
        x0, dx, dur_ = rng.uniform(-40, 40), rng.uniform(-16, 16), rng.uniform(1.4, 2.8)
        out += (f'<circle cx="{n(x0)}" cy="-60" r="{n(rng.uniform(1.2, 2.8))}" fill="{rng.choice([GOLD, ORANGE, WHITE])}" opacity="0">'
                f'{animate_t("translate", ["0 0", f"{n(dx)} -180"], dur_, begin=-rng.uniform(0, dur_))}{animate("opacity", [0, 1, 0], dur_, begin=-rng.uniform(0, dur_), kt=[0, .2, 1])}</circle>')
    return out


def emblem(p, plate=True):
    """returns (defs, body) in a 512x512 box"""
    C = 8.0
    d = [lin(f"{p}g", 70, 70, 442, 442, BRAND_STOPS), lin(f"{p}go", 150, 100, 370, 430, GOLD_STOPS),
         rad(f"{p}pl", 256, 200, 330, [(0, "#3A0E08"), (0.55, "#170604"), (1, "#080303")]),
         rad(f"{p}hb", 256, 256, 130, [(0, "#3A120B"), (1, "#0C0403")]),
         flame_defs(p), glow_filter(f"{p}f1", 7), glow_filter(f"{p}f2", 2.4), glow_filter(f"{p}f3", 5)]
    b = []
    if plate:
        b.append(f'<circle cx="256" cy="256" r="250" fill="url(#{p}pl)"/>')
        b.append(f'<circle cx="256" cy="256" r="249" stroke="url(#{p}g)" stroke-opacity=".55" stroke-width="2"/>')
    circ = 2 * math.pi * 240
    b.append(f'<circle cx="256" cy="256" r="240" stroke="{ORANGE}" stroke-opacity=".5" stroke-width="6" stroke-dasharray="1.6 {n(circ / 120 - 1.6)}">{spin(256, 256, 120)}</circle>')
    # wheel: tyre with tread, rim, spokes
    circ = 2 * math.pi * 218
    spokes = "".join(f"M{n(pol(256, 256, 126, k * 45)[0])},{n(pol(256, 256, 126, k * 45)[1])}L{n(pol(256, 256, 186, k * 45)[0])},{n(pol(256, 256, 186, k * 45)[1])}" for k in range(8))
    b.append(f'<g><circle cx="256" cy="256" r="218" stroke="#1C0906" stroke-width="32"/>'
             f'<circle cx="256" cy="256" r="218" stroke="{ORANGE}" stroke-opacity=".55" stroke-width="24" stroke-dasharray="15 {n(circ / 48 - 15)}"/>'
             f'<g filter="url(#{p}f2)"><circle cx="256" cy="256" r="190" stroke="url(#{p}g)" stroke-width="5"/></g>'
             f'<path d="{spokes}" stroke="{ORANGE}" stroke-opacity=".75" stroke-width="7" stroke-linecap="round"/>{spin(256, 256, 40)}</g>')
    # hub
    b.append(f'<circle cx="256" cy="256" r="124" fill="url(#{p}hb)"/>')
    b.append(f'<g filter="url(#{p}f1)"><circle cx="256" cy="256" r="124" stroke="url(#{p}g)" stroke-width="5"/></g>')
    b.append(f'<circle cx="256" cy="256" r="136" stroke="{CYAN}" stroke-opacity=".6" stroke-width="2" stroke-dasharray="4 10">{spin(256, 256, 14, cw=False)}</circle>')
    sw = ""
    for k in range(8):
        a2, a1 = -k * 6 + .35, -(k + 1) * 6
        x1, y1 = pol(256, 256, 116, a1)
        x2, y2 = pol(256, 256, 116, a2)
        sw += f'<path d="M256,256L{n(x1)},{n(y1)}A116,116 0 0 1 {n(x2)},{n(y2)}Z" fill="{CYAN}" fill-opacity="{n(.22 * (1 - k / 8) ** 1.6, 3)}"/>'
    b.append(f'<g>{sw}<line x1="256" y1="256" x2="372" y2="256" stroke="{CYAN}" stroke-opacity=".6" stroke-width="1.4"/>{spin(256, 256, 4.5)}</g>')
    # flame (shrinks while the jets hit it, then reignites)
    sk = [0, 3.4 / C, 5.4 / C, 5.9 / C, 6.4 / C, 7.4 / C, 1]
    b.append(f'<g transform="translate(256 340)"><g>{animate_t("scale", ["1", "1", ".1", "0", "0", "1", "1"], C, kt=sk)}{flame(p, 1.0, 7, 3, f"{p}f3")}</g></g>')
    # steam
    for k in range(3):
        t0 = 4.4 + k * .5
        kt = [0, t0 / C, (t0 + .4) / C, (t0 + 1.8) / C, 1]
        b.append(f'<circle cx="{256 + (k - 1) * 22}" cy="250" r="12" fill="#BFD6E6" opacity="0">{animate("opacity", [0, 0, .35, 0, 0], C, kt=[0, t0 / C, (t0 + .4) / C, (t0 + 1.8) / C, 1])}'
                 f'{animate("r", [10, 10, 12, 26, 26], C, kt=[0, t0 / C, (t0 + .4) / C, (t0 + 1.8) / C, 1])}{animate_t("translate", ["0 40", "0 40", "0 20", "0 -50", "0 -50"], C, kt=[0, t0 / C, (t0 + .4) / C, (t0 + 1.8) / C, 1])}</circle>')
    # AI reticle
    ck = [0, 1.8 / C, 2.9 / C, 5.9 / C, 6.6 / C, 1]
    br = "".join(f'<path d="M{sx * 88},{sy * 74}V{sy * 100}H{sx * 62}"/>' for sx in (-1, 1) for sy in (-1, 1))
    b.append(f'<g transform="translate(256 256)" fill="none" stroke-width="4.4" stroke-linecap="round" stroke-linejoin="round" stroke="{CYAN}" filter="url(#{p}f2)">'
             f'{animate("stroke", [CYAN, CYAN, MINT, MINT, CYAN, CYAN], C, kt=[0, 5.4 / C, 5.6 / C, 6.5 / C, 6.7 / C, 1])}'
             f'<g opacity=".6">{animate("opacity", [.55, .55, 1, 1, .55, .55], C, kt=ck)}{animate_t("scale", ["1.5", "1.5", "1", "1", "1.5", "1.5"], C, kt=ck, splines=EASE_OUT)}{br}</g></g>')
    # water jets
    jets = ""
    for k, (path, sx, sy) in enumerate((("M98,420Q170,336 236,326", 98, 420), ("M414,420Q342,336 276,326", 414, 420))):
        jets += (f'<path d="{path}" stroke="{CYAN}" stroke-opacity=".25" stroke-width="12" stroke-linecap="round"/>'
                 f'<path d="{path}" stroke="{CYAN}" stroke-width="6" stroke-linecap="round" stroke-dasharray="10 12">{animate("stroke-dashoffset", [0, -22], .5)}</path>'
                 f'<path d="{path}" stroke="{WHITE}" stroke-width="2" stroke-linecap="round" stroke-dasharray="3 19">{animate("stroke-dashoffset", [0, -22], .5)}</path>'
                 + "".join(f'<circle r="3.2" fill="{WHITE}">{motion(path, 1.0, begin=-(k * .5 + j * .25))}</circle>' for j in range(4))
                 + f'<circle cx="{sx}" cy="{sy}" r="9" fill="#0E2630" stroke="{CYAN}" stroke-width="2.4"/>')
    b.append(f'<g opacity="0" filter="url(#{p}f2)">{jets}{animate("opacity", [0, 0, 1, 1, 0, 0], C, kt=[0, 2.9 / C, 3.2 / C, 5.4 / C, 5.8 / C, 1])}</g>')
    return "".join(d), "".join(b)


def favicon_svg():
    defs = (lin("fg", 8, 8, 56, 56, BRAND_STOPS) + rad("fp", 32, 18, 52, [(0, "#3A0E08"), (1, "#080303")]) + flame_defs("k"))
    body = (f'<rect width="64" height="64" rx="15" fill="url(#fp)"/><rect x="1" y="1" width="62" height="62" rx="14" stroke="url(#fg)" stroke-opacity=".6" stroke-width="2"/>'
            f'<g transform="translate(32 51) scale(.2)">{flame("k", 1.0, 0)}</g>'
            f'<path d="M10,22V10H22M54,22V10H42M10,42V54H22M54,42V54H42" stroke="{CYAN}" stroke-width="2.4" stroke-linecap="round" fill="none">{animate("stroke-opacity", [.4, 1, .4], 2.4)}</path>'
            f'<g><circle cx="32" cy="4.6" r="2.4" fill="{CYAN}"/>{spin(32, 32, 4)}</g>')
    return defs, body

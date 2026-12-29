"""OMEGA NEXUS PRIME emblem: a gold Omega holding a living AI core, atomic orbits, five generation nodes."""
from ncommon import *

OM_RING = "M-150,112H-80L-118,62V-50L-70,-98H70L118,-50V62L80,112H150"
OM_FILL = "M-70,-98H70L118,-50V62L80,112H-80L-118,62V-50Z"


def omega_glyph(p, w=13, comet=True):
    out = f'<path d="{OM_FILL}" fill="#07031A" fill-opacity=".88"/>'
    out += (f'<path d="{OM_RING}" fill="none" stroke="url(#{p}go)" stroke-width="{w}" stroke-linejoin="round" stroke-linecap="round" filter="url(#{p}f1)"/>'
            f'<path d="{OM_RING}" fill="none" stroke="{WHITE}" stroke-width="{n(w * 0.34)}" stroke-opacity=".9" stroke-linejoin="round" stroke-linecap="round"/>')
    if comet:
        out += (f'<path d="{OM_RING}" fill="none" stroke="{WHITE}" stroke-width="{n(w * 0.5)}" stroke-linecap="round" stroke-linejoin="round" '
                f'pathLength="1" stroke-dasharray=".09 .91" stroke-opacity=".95">{animate("stroke-dashoffset", [0, -1], 4.2)}</path>')
    return out


def emblem(p, plate=True):
    """returns (defs, body) in a 512x512 box"""
    d = [lin(f"{p}g", 70, 70, 442, 442, BRAND_STOPS),
         lin(f"{p}go", -150, -100, 150, 120, GOLD_STOPS),
         rad(f"{p}pl", 256, 190, 320, [(0, "#2A1470"), (0.5, "#0F0838"), (1, "#04020C")]),
         rad(f"{p}or", 256, 256, 40, [(0, WHITE), (0.28, "#A6F3FF"), (0.62, VIOLET), (1, "#2A1470", 0)]),
         glow_filter(f"{p}f2", 2.4), glow_filter(f"{p}f1", 7)]
    b = []
    if plate:
        b.append(f'<circle cx="256" cy="256" r="250" fill="url(#{p}pl)"/>')
        b.append(f'<circle cx="256" cy="256" r="249" stroke="url(#{p}g)" stroke-opacity=".55" stroke-width="2"/>')
    # faint structure: rays and dotted rings
    rays = "".join(f"M{n(pol(256, 256, 96, k * 10)[0])},{n(pol(256, 256, 96, k * 10)[1])}L{n(pol(256, 256, 244, k * 10)[0])},{n(pol(256, 256, 244, k * 10)[1])}" for k in range(36))
    b.append(f'<path d="{rays}" stroke="{VIOLET}" stroke-opacity=".08" stroke-width="1"/>')
    for r_, dash, dur, cw in ((112, "2 7", 60, True), (168, "1.5 9", 90, False)):
        b.append(f'<circle cx="256" cy="256" r="{r_}" stroke="{VIOLET}" stroke-opacity=".32" stroke-width="1.2" stroke-dasharray="{dash}">{spin(256, 256, dur, cw)}</circle>')

    # five generation nodes
    pts = [pol(256, 256, 228, -90 + 72 * k) for k in range(5)]
    pd = "M" + "L".join(f"{n(x)},{n(y)}" for x, y in pts) + "Z"
    b.append(f'<path d="{pd}" stroke="url(#{p}g)" stroke-opacity=".45" stroke-width="1.6" stroke-linejoin="round"/>')
    for k, (x, y) in enumerate(pts):
        fv, fk = pulse_track([max(0, 1.2 * k - 0.15)], 1.1, 6.0, hi=1.0, lo=0.25)
        col = grad_color(BRAND_STOPS, k / 4)
        b.append(f'<circle cx="{n(x)}" cy="{n(y)}" r="8.5" fill="{VOID}" stroke="{col}" stroke-width="2.4"/>'
                 f'<circle cx="{n(x)}" cy="{n(y)}" r="3.4" fill="{col}">{animate("opacity", fv, 6.0, kt=fk)}</circle>')
    b.append(f'<circle r="3.8" fill="{WHITE}" filter="url(#{p}f2)">{motion(pd, 6.0)}</circle>')

    # sparkles
    rng = random.Random(41)
    for _ in range(16):
        a, r_ = rng.uniform(0, 360), rng.uniform(120, 238)
        x, y = pol(256, 256, r_, a)
        b.append(f'<circle cx="{n(x)}" cy="{n(y)}" r="{n(rng.uniform(.8, 1.9))}" fill="{rng.choice([WHITE, CYAN, GOLD, LAV])}" opacity=".2">'
                 f'{animate("opacity", [.1, 1, .1], rng.uniform(2, 4.5), begin=-rng.uniform(0, 4))}</circle>')

    # atomic orbits
    path = ellipse_path(256, 256, 206, 84)
    for rot, dur_rot, cw, els in [(-30, 70, True, [(11, .22, CYAN), (15, .72, VIOLET)]),
                                  (30, 90, False, [(13, .4, MAGENTA)]),
                                  (90, 110, True, [(17, .55, GOLD), (17, .12, CYAN)])]:
        em = "".join(electron(path, dur, ph, col, r=5.2, trail=4, flt=f"{p}f2") for dur, ph, col in els)
        b.append(f'<g transform="rotate({rot} 256 256)"><g>'
                 f'<ellipse cx="256" cy="256" rx="206" ry="84" stroke="url(#{p}g)" stroke-width="2" stroke-opacity=".6"/>'
                 f'{em}{spin(256, 256, dur_rot, cw)}</g></g>')

    # gold Omega frame
    b.append(f'<g transform="translate(256 252) scale(.94)">{omega_glyph(p)}</g>')

    # living core
    b.append(f'<circle cx="256" cy="256" r="48" stroke="{CYAN}" stroke-width="2" stroke-dasharray="4 9" stroke-opacity=".9">{spin(256, 256, 9)}</circle>')
    b.append(f'<circle cx="256" cy="256" r="60" stroke="{VIOLET}" stroke-width="3" stroke-dasharray="30 24" stroke-linecap="round" stroke-opacity=".9">{spin(256, 256, 14, cw=False)}</circle>')
    for k in range(6):
        ang = -90 + 60 * k
        x1, y1 = pol(256, 256, 66, ang)
        x2, y2 = pol(256, 256, 80, ang)
        x3, y3 = pol(256, 256, 87, ang)
        b.append(f'<line x1="{n(x1)}" y1="{n(y1)}" x2="{n(x2)}" y2="{n(y2)}" stroke="{VIOLET}" stroke-opacity=".6" stroke-width="1.6"/>'
                 f'<circle cx="{n(x3)}" cy="{n(y3)}" r="4.6" fill="{VOID}" stroke="{CYAN}" stroke-width="2">{animate("stroke-opacity", [.4, 1, .4], 2.4, begin=-k * .4)}</circle>'
                 f'<circle r="2.2" fill="{WHITE}" opacity="0">{motion(f"M{n(x1)},{n(y1)}L{n(x2)},{n(y2)}", 2.4, begin=-k * .4)}'
                 f'{animate("opacity", [0, 1, 1, 0], 2.4, kt=[0, .2, .8, 1], begin=-k * .4)}</circle>')
    b.append(f'<circle cx="256" cy="256" r="30" fill="url(#{p}or)">{animate("r", [28, 35, 28], 2.6)}</circle>')
    b.append(f'<circle cx="256" cy="256" r="6.5" fill="{WHITE}" filter="url(#{p}f2)">{animate("opacity", [1, .6, 1], 2.6)}</circle>')
    return "".join(d), "".join(b)


def favicon_svg():
    defs = (lin("fg", 8, 8, 56, 56, BRAND_STOPS) + lin("fo", -150, -100, 150, 120, GOLD_STOPS)
            + rad("fp", 32, 18, 52, [(0, "#2A1470"), (1, "#05030D")]))
    body = (f'<rect width="64" height="64" rx="15" fill="url(#fp)"/>'
            f'<rect x="1" y="1" width="62" height="62" rx="14" stroke="url(#fg)" stroke-opacity=".6" stroke-width="2"/>'
            f'<g transform="translate(32 34) scale(.165)"><path d="{OM_RING}" stroke="url(#fo)" stroke-width="27" stroke-linejoin="round" fill="none">'
            f'{animate("stroke-opacity", [.8, 1, .8], 2.6)}</path></g>'
            f'<circle cx="32" cy="32.5" r="4.6" fill="{CYAN}">{animate("r", [3.6, 5.2, 3.6], 2.2)}</circle>'
            f'<circle cx="32" cy="32.5" r="2" fill="{WHITE}"/>'
            f'<g><circle cx="32" cy="5.4" r="3" fill="{MAGENTA}"/>{spin(32, 32, 4)}</g>')
    return defs, body

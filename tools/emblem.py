"""The T.A.R.M.S. emblem: HUD rings, radar sweep, hexagon core, phone, orbiting devices."""
from common import *


def wedge_slices(cx, cy, r, color, slices=10, span=6.0, peak=0.34, power=1.7):
    out = []
    for k in range(slices):
        a2 = -k * span + 0.35
        a1 = -(k + 1) * span
        x1, y1 = pol(cx, cy, r, a1)
        x2, y2 = pol(cx, cy, r, a2)
        op = peak * ((1 - k / slices) ** power)
        out.append(f'<path d="M{n(cx)},{n(cy)}L{n(x1)},{n(y1)}A{n(r)},{n(r)} 0 0 1 {n(x2)},{n(y2)}Z" '
                   f'fill="{color}" fill-opacity="{n(op, 3)}"/>')
    return "".join(out)


def emblem(p, plate=True):
    """returns (defs, body) in a 512x512 box"""
    d = [lin(f"{p}g", 70, 70, 442, 442, BRAND_STOPS),
         rad(f"{p}pl", 256, 190, 310, [(0, "#14306B"), (0.5, "#091431"), (1, "#04070E")]),
         rad(f"{p}sc", 256, 200, 110, [(0, "#12306A"), (1, "#07122A")]),
         glow_filter(f"{p}f1", 5), glow_filter(f"{p}f2", 2.2),
         f'<clipPath id="{p}cl"><rect x="215" y="181" width="82" height="150" rx="14"/></clipPath>',
         f'<pattern id="{p}ln" width="4" height="4" patternUnits="userSpaceOnUse">'
         f'<rect width="4" height="1" fill="{CYAN}" fill-opacity=".08"/></pattern>']
    b = []
    if plate:
        b.append(f'<circle cx="256" cy="256" r="250" fill="url(#{p}pl)"/>')
        b.append(f'<circle cx="256" cy="256" r="249" stroke="url(#{p}g)" stroke-opacity=".5" stroke-width="2"/>')

    # outer tick ring
    circ = 2 * math.pi * 236
    seg = circ / 120
    b.append(f'<g><circle cx="256" cy="256" r="236" stroke="{BLUE}" stroke-opacity=".6" stroke-width="7" '
             f'stroke-dasharray="1.6 {n(seg - 1.6)}"/>{spin(256, 256, 120)}</g>')

    # HUD arcs
    r = 214
    circ = 2 * math.pi * r
    arc = circ / 4 * 0.68
    gap = circ / 4 - arc
    b.append(f'<g filter="url(#{p}f2)"><circle cx="256" cy="256" r="{r}" stroke="url(#{p}g)" stroke-width="5" '
             f'stroke-linecap="round" stroke-dasharray="{n(arc)} {n(gap)}">{spin(256, 256, 30, cw=False)}</circle></g>')
    b.append(f'<circle cx="256" cy="256" r="203" stroke="{BLUE}" stroke-opacity=".22" stroke-width="1"/>')

    # inner ring + comet
    r = 192
    circ = 2 * math.pi * r
    b.append(f'<circle cx="256" cy="256" r="{r}" stroke="{BLUE}" stroke-opacity=".30" stroke-width="1.5"/>')
    b.append(f'<g filter="url(#{p}f2)"><circle cx="256" cy="256" r="{r}" stroke="{CYAN}" stroke-width="4" '
             f'stroke-linecap="round" stroke-dasharray="{n(circ * 0.07)} {n(circ * 0.93)}">{spin(256, 256, 5.5)}</circle></g>')

    # orbiting devices (spokes + nodes)
    for col, dur, cw, bg in [(BLUE, 18, True, -3), (CYAN, 26, False, -11), (GREEN, 34, True, -19)]:
        b.append(f'<g><line x1="256" y1="256" x2="448" y2="256" stroke="{col}" stroke-opacity=".18" stroke-width="1"/>'
                 f'<circle cx="448" cy="256" r="7.5" fill="{VOID}" stroke="{col}" stroke-width="2.4"/>'
                 f'<circle cx="448" cy="256" r="2.8" fill="{col}"/>'
                 f'<circle cx="448" cy="256" r="7.5" stroke="{col}" stroke-width="1.5">'
                 f'{animate("r", [7.5, 20], 2.6)}{animate("stroke-opacity", [0.8, 0], 2.6)}</circle>'
                 f'{spin(256, 256, dur, cw, begin=bg)}</g>')

    # radar sweep
    b.append(f'<g>{wedge_slices(256, 256, 186, CYAN)}'
             f'<line x1="256" y1="256" x2="442" y2="256" stroke="{CYAN}" stroke-opacity=".75" stroke-width="1.6"/>'
             f'{spin(256, 256, 6)}</g>')

    # hexagon core
    hp, pts = hexagon(256, 256, 148)
    hp2, _ = hexagon(256, 256, 134)
    b.append(f'<path d="{hp}" fill="#06112A" fill-opacity=".5"/>')
    b.append(f'<g filter="url(#{p}f2)"><path d="{hp}" stroke="url(#{p}g)" stroke-width="5.5" stroke-linejoin="round">'
             f'{animate("stroke-opacity", [0.78, 1, 0.78], 3.2)}</path></g>')
    b.append(f'<path d="{hp2}" stroke="{BLUE}" stroke-opacity=".38" stroke-width="1.2" stroke-dasharray="3 7" '
             f'stroke-linejoin="round">{animate("stroke-dashoffset", [0, -20], 2.4)}</path>')
    for k, (vx, vy) in enumerate(pts):
        b.append(f'<g><circle cx="{n(vx)}" cy="{n(vy)}" r="7" fill="{VOID}" stroke="url(#{p}g)" stroke-width="3"/>'
                 f'<circle cx="{n(vx)}" cy="{n(vy)}" r="2.6" fill="{CYAN}">'
                 f'{animate("opacity", [0.25, 1, 0.25], 3, begin=-k * 0.5)}</circle></g>')

    # command packets travelling in
    for k in range(6):
        ang = -90 + 60 * k
        x1, y1 = pol(256, 256, 198, ang)
        x2, y2 = pol(256, 256, 112, ang)
        b.append(f'<circle r="3.4" fill="{WHITE}" filter="url(#{p}f2)" opacity="0">'
                 f'{motion(f"M{n(x1)},{n(y1)}L{n(x2)},{n(y2)}", 2.4, begin=-k * 0.4)}'
                 f'{animate("opacity", [0, 1, 1, 0], 2.4, kt=[0, .15, .8, 1], begin=-k * 0.4)}</circle>')

    # phone
    b.append(f'<g filter="url(#{p}f2)"><rect x="206" y="164" width="100" height="184" rx="22" fill="#050B18" '
             f'stroke="url(#{p}g)" stroke-width="5.5"/></g>')
    b.append(f'<rect x="215" y="181" width="82" height="150" rx="14" fill="url(#{p}sc)"/>')
    bars = ""
    for k, (yy, ww) in enumerate([(282, 38), (297, 26), (312, 32)]):
        bars += (f'<rect x="228" y="{yy}" width="{ww}" height="5" rx="2.5" fill="url(#{p}g)">'
                 f'{animate("width", [10, ww, ww, 10], 3.6, kt=[0, .3, .8, 1], begin=k * 0.35)}</rect>')
    b.append(f'<g clip-path="url(#{p}cl)"><rect x="215" y="181" width="82" height="150" fill="url(#{p}ln)"/>'
             f'<rect x="215" y="150" width="82" height="30" fill="{CYAN}" fill-opacity=".10">'
             f'{animate("y", [150, 331], 3.2)}</rect>'
             f'{neon_path("M236,216H276M256,216V262", f"url(#{p}g)", w=7)}{bars}</g>')
    b.append(f'<rect x="243" y="169.5" width="26" height="5" rx="2.5" fill="{CYAN}" fill-opacity=".55"/>')
    b.append(f'<rect x="240" y="337" width="32" height="3" rx="1.5" fill="{CYAN}" fill-opacity=".35"/>')
    return "".join(d), "".join(b)

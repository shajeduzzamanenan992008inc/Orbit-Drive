"""NEX-ORA SMS Reader emblem: a glowing shield holding an SMS bubble that gets scanned, a payment coin and a lock."""
from scommon import *

SHIELD = "M256,92L378,128V250C378,330 330,386 256,424C182,386 134,330 134,250V128Z"
BUBBLE = "M208,150H304A22,22 0 0 1 326,172V228A22,22 0 0 1 304,250H232L206,276V250H208A22,22 0 0 1 186,228V172A22,22 0 0 1 208,150Z"


def emblem(p, plate=True):
    """returns (defs, body) in a 512x512 box"""
    C = 6.0
    d = [lin(f"{p}g", 70, 70, 442, 442, BRAND_STOPS), lin(f"{p}go", 150, 100, 370, 430, GOLD_STOPS),
         rad(f"{p}pl", 256, 190, 320, [(0, "#0D3A47"), (0.5, "#07202A"), (1, "#030A0D")]),
         lin(f"{p}bm", 186, 0, 326, 0, [(0, CYAN, 0), (0.5, WHITE, .95), (1, CYAN, 0)]),
         glow_filter(f"{p}f1", 6), glow_filter(f"{p}f2", 2.4),
         f'<clipPath id="{p}bc"><path d="{BUBBLE}"/></clipPath>']
    b = []
    if plate:
        b.append(f'<circle cx="256" cy="256" r="250" fill="url(#{p}pl)"/>')
        b.append(f'<circle cx="256" cy="256" r="249" stroke="url(#{p}g)" stroke-opacity=".55" stroke-width="2"/>')
    # tick ring (+ gold major ticks)
    circ = 2 * math.pi * 236
    b.append(f'<g><circle cx="256" cy="256" r="236" stroke="{CYAN}" stroke-opacity=".55" stroke-width="7" stroke-dasharray="1.6 {n(circ / 120 - 1.6)}"/>'
             f'<circle cx="256" cy="256" r="236" stroke="{GOLD}" stroke-opacity=".9" stroke-width="13" stroke-dasharray="3 {n(circ / 12 - 3)}"/>{spin(256, 256, 120)}</g>')
    # arc ring
    circ = 2 * math.pi * 214
    per = circ / 6
    b.append(f'<g filter="url(#{p}f2)"><circle cx="256" cy="256" r="214" stroke="url(#{p}g)" stroke-width="5" stroke-linecap="round" stroke-dasharray="{n(per * .62)} {n(per * .38)}">{spin(256, 256, 34, cw=False)}</circle></g>')
    b.append(f'<circle cx="256" cy="256" r="176" stroke="{CYAN}" stroke-opacity=".22" stroke-width="1.2" stroke-dasharray="2 8">{spin(256, 256, 70)}</circle>')
    # cipher blocks orbiting (plain cyan -> secured emerald -> paid gold)
    orb = "M468,256A212,212 0 1 1 44,256A212,212 0 1 1 468,256Z"
    for k in range(4):
        dur, bg = 18, -k * 4.5
        b.append(f'<rect x="-4.5" y="-4.5" width="9" height="9" rx="1.5" fill="{CYAN}" filter="url(#{p}f2)">'
                 f'{motion(orb, dur, begin=bg, rotate="auto")}{animate("fill", [CYAN, EMERALD, GOLD, EMERALD, CYAN], dur, begin=bg)}</rect>')
    # shield
    b.append(f'<path d="{SHIELD}" fill="#06161C" fill-opacity=".88"/>')
    b.append(f'<path d="{SHIELD}" stroke="url(#{p}g)" stroke-width="8" stroke-linejoin="round" filter="url(#{p}f1)"/>')
    b.append(f'<path d="{SHIELD}" stroke="{WHITE}" stroke-width="2.4" stroke-opacity=".85" stroke-linejoin="round" stroke-linecap="round" pathLength="1" stroke-dasharray=".1 .9">{animate("stroke-dashoffset", [0, -1], 4.4)}</path>')
    b.append(f'<g transform="translate(256 258) scale(.9) translate(-256 -258)"><path d="{SHIELD}" stroke="{CYAN}" stroke-opacity=".25" stroke-width="1.4" stroke-linejoin="round" stroke-dasharray="4 7"/></g>')
    # SMS bubble with three text lines
    b.append(f'<path d="{BUBBLE}" fill="#0B2C36" fill-opacity=".95"/>')
    amt = animate("fill", [FROST, FROST, GOLD, GOLD, FROST, FROST], C, kt=[0, 1.3 / C, 1.5 / C, 5.4 / C, 5.8 / C, 1])
    b.append(f'<rect x="204" y="172" width="96" height="7" rx="3.5" fill="{FROST}" fill-opacity=".75"/>'
             f'<rect x="204" y="192" width="100" height="9" rx="4.5" fill="{FROST}" fill-opacity=".95">{amt}</rect>'
             f'<rect x="204" y="214" width="68" height="7" rx="3.5" fill="{FROST}" fill-opacity=".75"/>')
    bk = [0, .4 / C, (.5) / C, 2.3 / C, 2.5 / C, 1]
    b.append(f'<g clip-path="url(#{p}bc)"><rect x="186" y="150" width="140" height="3" fill="url(#{p}bm)" opacity="0">'
             f'{animate("y", [150, 150, 150, 246, 246, 246], C, kt=bk)}{animate("opacity", [0, 0, 1, 1, 0, 0], C, kt=bk)}</rect>'
             f'<rect x="186" y="141" width="140" height="18" fill="{CYAN}" fill-opacity=".14" opacity="0">'
             f'{animate("y", [141, 141, 141, 237, 237, 237], C, kt=bk)}{animate("opacity", [0, 0, 1, 1, 0, 0], C, kt=bk)}</rect></g>')
    b.append(f'<path d="{BUBBLE}" stroke="url(#{p}g)" stroke-width="4.5" stroke-linejoin="round"/>')
    # bits travelling from bubble to lock
    for k in range(3):
        bg = -k * .7
        b.append(f'<rect x="-4" y="-4" width="8" height="8" rx="1.5" fill="{CYAN}" opacity="0">{motion("M256,284L256,336", 2.1, begin=bg)}'
                 f'{animate("fill", [CYAN, EMERALD, GOLD], 2.1, begin=bg)}{animate("opacity", [0, 1, 1, 0], 2.1, kt=[0, .15, .8, 1], begin=bg)}</rect>')
    # payment coin
    ck = [0, 2.4 / C, 2.7 / C, 2.9 / C, 5.4 / C, 5.8 / C, 1]
    b.append(f'<g transform="translate(318 268)"><circle r="34" stroke="{GOLD}" stroke-width="2" opacity="0">'
             f'{animate("r", [34, 34, 34, 74, 74], C, kt=[0, 2.4 / C, 2.45 / C, 3.4 / C, 1])}{animate("opacity", [0, 0, .7, 0, 0], C, kt=[0, 2.4 / C, 2.45 / C, 3.4 / C, 1])}</circle>'
             f'<g opacity="0">{animate("opacity", [0, 0, 1, 1, 1, 0, 0], C, kt=ck)}{animate_t("scale", ["0", "0", "1.18", "1", "1", "0", "0"], C, kt=ck)}'
             f'<circle r="34" fill="#2A1C05" stroke="url(#{p}go)" stroke-width="5" filter="url(#{p}f2)"/>'
             f'<circle r="26" stroke="{GOLD}" stroke-opacity=".5" stroke-width="1.4" stroke-dasharray="3 5">{spin(0, 0, 8)}</circle>'
             f'<path d="M-12,1L-4,9L13,-9" stroke="{WHITE}" stroke-width="5.5" stroke-linecap="round" stroke-linejoin="round"/></g></g>')
    # lock (end-to-end encryption)
    b.append(f'<g transform="translate(256 364)"><circle r="30" stroke="{EMERALD}" stroke-opacity=".7" stroke-width="1.6" stroke-dasharray="3 6">{spin(0, 0, 9)}</circle>'
             f'<path d="M-9,-4V-12A9,9 0 0 1 9,-12V-4" stroke="url(#{p}go)" stroke-width="3.6" stroke-linecap="round"/>'
             f'<rect x="-17" y="-4" width="34" height="27" rx="7" fill="#0B2C36" stroke="url(#{p}go)" stroke-width="3.6" filter="url(#{p}f2)">{animate("stroke-opacity", [.75, 1, .75], 2.4)}</rect>'
             f'<circle cy="8" r="3.4" fill="{GOLD}"/><path d="M0,8V15" stroke="{GOLD}" stroke-width="2.6" stroke-linecap="round"/></g>')
    # sparkles
    rng = random.Random(17)
    for _ in range(14):
        a, r_ = rng.uniform(0, 360), rng.uniform(150, 240)
        x, y = pol(256, 256, r_, a)
        b.append(f'<circle cx="{n(x)}" cy="{n(y)}" r="{n(rng.uniform(.8, 1.8))}" fill="{rng.choice([WHITE, CYAN, GOLD, EMERALD])}" opacity=".2">'
                 f'{animate("opacity", [.1, 1, .1], rng.uniform(2, 4.5), begin=-rng.uniform(0, 4))}</circle>')
    return "".join(d), "".join(b)


def favicon_svg():
    defs = (lin("fg", 8, 8, 56, 56, BRAND_STOPS) + lin("fgl", 70, 70, 442, 442, BRAND_STOPS) + lin("fol", 150, 100, 370, 430, GOLD_STOPS) + rad("fp", 32, 16, 52, [(0, "#0D3A47"), (1, "#030A0D")]))
    body = (f'<rect width="64" height="64" rx="15" fill="url(#fp)"/>'
            f'<rect x="1" y="1" width="62" height="62" rx="14" stroke="url(#fg)" stroke-opacity=".6" stroke-width="2"/>'
            f'<g transform="translate(32 33) scale(.152) translate(-256 -258)">'
            f'<path d="{SHIELD}" fill="#06161C" stroke="url(#fgl)" stroke-width="20" stroke-linejoin="round">{animate("stroke-opacity", [.75, 1, .75], 2.6)}</path>'
            f'<path d="{BUBBLE}" stroke="{CYAN}" stroke-width="17" stroke-linejoin="round"/>'
            f'<path d="M204,176H300M204,200H304" stroke="{FROST}" stroke-width="15" stroke-linecap="round" opacity=".9"/>'
            f'<circle cx="320" cy="270" r="40" fill="#2A1C05" stroke="url(#fol)" stroke-width="16"/>'
            f'<path d="M303,271L315,283L338,258" stroke="{WHITE}" stroke-width="13" stroke-linecap="round" stroke-linejoin="round"/></g>'
            f'<g><circle cx="32" cy="5.2" r="2.8" fill="{GOLD}"/>{spin(32, 32, 4)}</g>')
    return defs, body

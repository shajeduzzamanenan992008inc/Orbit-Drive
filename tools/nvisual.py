"""Hero visuals: AI core reactor, AI brain, evolution timeline."""
from ncommon import *
from nemblem import OM_RING


# ------------------------------------------------------------------ AI core
def build_ai_core():
    W = H = 640
    c = 320
    rng = random.Random(9)
    d = [lin("cg", 40, 40, 600, 600, BRAND_STOPS), lin("cgo", 200, 200, 440, 440, GOLD_STOPS),
         rad("cp", 320, 260, 380, [(0, "#27126A"), (0.55, "#0C0630"), (1, "#04020B")]),
         rad("co", 320, 320, 70, [(0, WHITE), (0.25, "#B7F5FF"), (0.6, VIOLET), (1, "#2A1470", 0)]),
         glow_filter("cf", 3), glow_filter("cf2", 6)]
    b = [f'<circle cx="{c}" cy="{c}" r="304" fill="url(#cp)"/>',
         f'<circle cx="{c}" cy="{c}" r="303" stroke="url(#cg)" stroke-opacity=".55" stroke-width="2"/>']
    # tick ring
    circ = 2 * math.pi * 288
    b.append(f'<g><circle cx="{c}" cy="{c}" r="288" stroke="{VIOLET}" stroke-opacity=".6" stroke-width="8" stroke-dasharray="1.4 {n(circ / 180 - 1.4)}"/>'
             f'<circle cx="{c}" cy="{c}" r="288" stroke="{GOLD}" stroke-opacity=".9" stroke-width="14" stroke-dasharray="3 {n(circ / 12 - 3)}"/>{spin(c, c, 120)}</g>')
    # ring A: thick segments
    circ = 2 * math.pi * 262
    per = circ / 8
    b.append(f'<g filter="url(#cf)"><circle cx="{c}" cy="{c}" r="262" stroke="url(#cg)" stroke-width="7" stroke-linecap="round" stroke-dasharray="{n(per * .72)} {n(per * .28)}">{spin(c, c, 36)}</circle></g>')
    # ring B: thin ring + comets
    circ = 2 * math.pi * 236
    b.append(f'<circle cx="{c}" cy="{c}" r="236" stroke="{VIOLET}" stroke-opacity=".35" stroke-width="1.4"/>'
             f'<g filter="url(#cf)"><circle cx="{c}" cy="{c}" r="236" stroke="{CYAN}" stroke-width="4" stroke-linecap="round" stroke-dasharray="60 {n(circ / 3 - 60)}">{spin(c, c, 8, cw=False)}</circle></g>')
    b.append(f'<circle cx="{c}" cy="{c}" r="208" stroke="{VIOLET}" stroke-opacity=".5" stroke-width="2" stroke-dasharray="2 10">{spin(c, c, 50)}</circle>')
    # evolution gauge
    circ = 2 * math.pi * 176
    b.append(f'<g transform="rotate(-90 {c} {c})"><circle cx="{c}" cy="{c}" r="176" stroke="{GOLD}" stroke-opacity=".18" stroke-width="3"/>'
             f'<circle cx="{c}" cy="{c}" r="176" stroke="url(#cgo)" stroke-width="3.4" stroke-linecap="round" stroke-dasharray="0 {n(circ)}">'
             f'{animate("stroke-dasharray", [f"0 {n(circ)}", f"{n(circ * .75)} {n(circ * .25)}", f"{n(circ * .75)} {n(circ * .25)}", f"0 {n(circ)}"], 9, kt=[0, .5, .88, 1])}</circle></g>')
    # energy beams
    for k in range(36):
        x1, y1 = pol(c, c, 112, k * 10)
        x2, y2 = pol(c, c, 196, k * 10)
        col = (CYAN, VIOLET, MAGENTA)[k % 3]
        b.append(f'<line x1="{n(x1)}" y1="{n(y1)}" x2="{n(x2)}" y2="{n(y2)}" stroke="{col}" stroke-opacity=".6" stroke-width="1.6" stroke-dasharray="5 11" stroke-linecap="round">'
                 f'{animate("stroke-dashoffset", [0, -16], rng.uniform(.9, 1.7), begin=-rng.uniform(0, 1))}</line>')
    # core housing
    hp = "M" + "L".join(f"{n(x)},{n(y)}" for x, y in [pol(c, c, 100, -90 + 60 * k) for k in range(6)]) + "Z"
    hp2 = "M" + "L".join(f"{n(x)},{n(y)}" for x, y in [pol(c, c, 88, -90 + 60 * k) for k in range(6)]) + "Z"
    b.append(f'<path d="{hp}" fill="#07031A" fill-opacity=".85"/>')
    b.append(f'<g filter="url(#cf)"><path d="{hp}" stroke="url(#cgo)" stroke-width="5" stroke-linejoin="round">{animate("stroke-opacity", [.75, 1, .75], 3)}</path></g>')
    b.append(f'<path d="{hp2}" stroke="{CYAN}" stroke-opacity=".5" stroke-width="1.4" stroke-dasharray="3 7" stroke-linejoin="round">{spin(c, c, 30, cw=False)}</path>')
    for x, y in [pol(c, c, 100, -90 + 60 * k) for k in range(6)]:
        b.append(f'<circle cx="{n(x)}" cy="{n(y)}" r="5.5" fill="{VOID}" stroke="{GOLD}" stroke-width="2.4"/>')
    # hexagram
    t1 = "M" + "L".join(f"{n(x)},{n(y)}" for x, y in [pol(c, c, 74, -90 + 120 * k) for k in range(3)]) + "Z"
    t2 = "M" + "L".join(f"{n(x)},{n(y)}" for x, y in [pol(c, c, 74, 90 + 120 * k) for k in range(3)]) + "Z"
    b.append(f'<path d="{t1}" stroke="{CYAN}" stroke-opacity=".85" stroke-width="1.8" stroke-linejoin="round">{spin(c, c, 16)}</path>')
    b.append(f'<path d="{t2}" stroke="{MAGENTA}" stroke-opacity=".85" stroke-width="1.8" stroke-linejoin="round">{spin(c, c, 16, cw=False)}</path>')
    # atomic orbits
    path = ellipse_path(c, c, 150, 58)
    for rot, dur_r, cw, els in [(0, 40, True, [(8, .3, CYAN)]), (60, 55, False, [(10, .6, MAGENTA)]), (120, 70, True, [(12, .15, GOLD)])]:
        em = "".join(electron(path, dur, ph, col, r=4.6, trail=4, flt="cf") for dur, ph, col in els)
        b.append(f'<g transform="rotate({rot} {c} {c})"><g><ellipse cx="{c}" cy="{c}" rx="150" ry="58" stroke="url(#cg)" stroke-width="1.4" stroke-opacity=".55"/>{em}{spin(c, c, dur_r, cw)}</g></g>')
    # orb
    b.append(f'<circle cx="{c}" cy="{c}" r="36" fill="url(#co)">{animate("r", [34, 42, 34], 2.6)}</circle>')
    b.append(f'<circle cx="{c}" cy="{c}" r="8" fill="{WHITE}" filter="url(#cf)">{animate("opacity", [1, .6, 1], 2.6)}</circle>')
    return doc(W, H, "".join(b), "".join(d), "AI core",
               "Animated AI core: a reactor with rotating rings, energy beams, atomic orbits and a pulsing orb.")


# ------------------------------------------------------------------ AI brain
def build_ai_brain():
    W, H = 760, 560
    cx, cy, rx, ry, gap = 380, 282, 112, 196, 8
    rng = random.Random(21)

    def loop(sign, scale, amp, m, ph, k=150):
        hx = cx + sign * (gap / 2 + rx)
        pts = []
        for i in range(k):
            th = 2 * math.pi * i / k
            rr = scale * (1 + amp * math.sin(m * th + ph) + amp * 0.5 * math.sin((m + 4) * th + 2 * ph))
            c_, s_ = math.cos(th), math.sin(th)
            ex, ey = math.copysign(abs(c_) ** 0.82, c_), math.copysign(abs(s_) ** 0.82, s_)
            medial = max(0.0, -sign * c_)
            xs = 1 - 0.16 * medial
            pts.append((hx + rx * rr * ex * xs, cy + ry * rr * ey))
        return pts

    def poly(pts):
        return "M" + "L".join(f"{n(x, 1)},{n(y, 1)}" for x, y in pts) + "Z"

    outL, outR = loop(-1, 1, .038, 11, .6), loop(1, 1, .038, 11, 2.1)
    d = [lin("bg", 0, 0, W, 0, [(0, MAGENTA), (0.5, VIOLET), (1, CYAN)]),
         lin("bl", 0, 0, 0, H, [(0, MAGENTA), (1, VIOLET)]), lin("br", 0, 0, 0, H, [(0, CYAN), (1, VIOLET)]),
         rad("bc", W / 2, H / 2, 460, [(0, "#1B0E52"), (1, "#06031A")]),
         rad("ba", W / 2, H / 2, 300, [(0, VIOLET, .30), (1, VIOLET, 0)]),
         lin("scan", 0, 0, 0, 90, [(0, WHITE, 0), (0.55, CYAN, .30), (1, WHITE, 0)]),
         f'<clipPath id="kr"><path d="{poly(outR)}"/></clipPath>',
         f'<clipPath id="kb"><path d="{poly(outL)}"/><path d="{poly(outR)}"/></clipPath>',
         glow_filter("bf", 3)]
    b = [f'<rect x="1" y="1" width="{W - 2}" height="{H - 2}" rx="28" fill="url(#bc)" stroke="{EDGE}" stroke-width="2"/>',
         f'<ellipse cx="{cx}" cy="{cy}" rx="330" ry="262" fill="url(#ba)"/>']
    # organic hemisphere (left)
    inner = [(.84, .05, 9, 1.0), (.67, .07, 13, 2.2), (.50, .09, 7, 3.1), (.32, .10, 15, .4)]
    for i, (s, a, m, ph) in enumerate(inner):
        pts = loop(-1, s, a, m, ph)
        dd = poly(pts)
        b.append(f'<path d="{dd}" stroke="url(#bl)" stroke-opacity=".34" stroke-width="1.5" stroke-linejoin="round"/>')
        if i in (0, 1, 3):
            b.append(f'<path d="{dd}" stroke="{WHITE}" stroke-width="2.2" stroke-linejoin="round" stroke-linecap="round" pathLength="1" stroke-dasharray=".07 .93">'
                     f'{animate("stroke-dashoffset", [0, -1], 3 + i * 1.3, begin=-i * 1.1)}</path>')
        if i in (1, 2):
            for q in range(0, len(pts), 15):
                x, y = pts[q]
                b.append(f'<circle cx="{n(x)}" cy="{n(y)}" r="2.6" fill="{MAGENTA if q % 30 else VIOLET}">{animate("opacity", [.25, 1, .25], rng.uniform(1.6, 3.4), begin=-rng.uniform(0, 3))}</circle>')
    b.append(f'<path d="{poly(outL)}" stroke="url(#bl)" stroke-width="3.2" stroke-linejoin="round" filter="url(#bf)"/>')
    # digital hemisphere (right): circuit traces
    hxR = cx + gap / 2 + rx
    traces = ""
    sigs = ""
    for t in range(30):
        while True:
            x, y = rng.uniform(hxR - rx, hxR + rx), rng.uniform(cy - ry, cy + ry)
            if ((x - hxR) / rx) ** 2 + ((y - cy) / ry) ** 2 < .9:
                break
        pts = [(x, y)]
        dr = rng.randrange(8)
        for _ in range(rng.randint(3, 6)):
            L_ = rng.choice([22, 33, 44, 55])
            ax, ay = math.cos(dr * math.pi / 4), math.sin(dr * math.pi / 4)
            x, y = x + L_ * (1 if abs(ax) > .3 and ax > 0 else -1 if abs(ax) > .3 else 0), y + L_ * (1 if abs(ay) > .3 and ay > 0 else -1 if abs(ay) > .3 else 0)
            pts.append((x, y))
            dr = (dr + rng.choice([-2, -1, 1, 2])) % 8
        dd = "M" + "L".join(f"{n(px, 1)},{n(py, 1)}" for px, py in pts)
        traces += f'<path d="{dd}" stroke="{CYAN}" stroke-opacity=".32" stroke-width="1.4" stroke-linejoin="round"/>'
        traces += f'<circle cx="{n(pts[0][0], 1)}" cy="{n(pts[0][1], 1)}" r="2.6" fill="{VOID}" stroke="{CYAN}" stroke-width="1.4"/><circle cx="{n(pts[-1][0], 1)}" cy="{n(pts[-1][1], 1)}" r="2.6" fill="{VOID}" stroke="{CYAN}" stroke-width="1.4"/>'
        if t % 2 == 0:
            sigs += (f'<path d="{dd}" stroke="{WHITE}" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" pathLength="1" stroke-dasharray=".12 .88">'
                     f'{animate("stroke-dashoffset", [0, -1], rng.uniform(1.6, 3.4), begin=-rng.uniform(0, 3))}</path>')
    b.append(f'<g clip-path="url(#kr)">{traces}{sigs}</g>')
    b.append(f'<path d="{poly(outR)}" stroke="url(#br)" stroke-width="3.2" stroke-linejoin="round" filter="url(#bf)"/>')
    # fissure + signals crossing it
    b.append(f'<line x1="{cx}" y1="{cy - ry + 10}" x2="{cx}" y2="{cy + ry - 10}" stroke="{GOLD}" stroke-opacity=".5" stroke-width="1.6"/>'
             f'<line x1="{cx}" y1="{cy - ry + 10}" x2="{cx}" y2="{cy + ry - 10}" stroke="{PALEGOLD}" stroke-width="2.4" stroke-linecap="round" stroke-dasharray="40 {2 * ry}">{animate("stroke-dashoffset", [0, -(2 * ry + 40)], 3.4)}</line>')
    for k, yy in enumerate(range(cy - 150, cy + 151, 60)):
        sgn = 1 if k % 2 == 0 else -1
        b.append(f'<line x1="{cx - 34}" y1="{yy}" x2="{cx + 34}" y2="{yy}" stroke="{GOLD}" stroke-opacity=".35" stroke-width="1.2"/>'
                 f'<circle cy="{yy}" r="3.2" fill="{PALEGOLD}" filter="url(#bf)" opacity="0">{animate("cx", [cx - 34 * sgn, cx + 34 * sgn], 2.2, begin=-k * .5)}{animate("opacity", [0, 1, 1, 0], 2.2, kt=[0, .15, .85, 1], begin=-k * .5)}</circle>')
    # scan band confined to the brain
    b.append(f'<g clip-path="url(#kb)"><rect x="0" width="{W}" height="90" y="-90" fill="url(#scan)">{animate_t("translate", ["0 0", f"0 {H + 100}"], 5)}</rect></g>')
    # orbiting data satellites
    orb = ellipse_path(cx, cy, 340, 268)
    b.append("".join(electron(orb, 26, ph, col, r=3.4, trail=3, flt="bf") for ph, col in [(.15, CYAN), (.4, MAGENTA), (.65, GOLD), (.9, VIOLET)]))
    return doc(W, H, "".join(b), "".join(d), "AI brain",
               "Animated AI brain: an organic left hemisphere and a circuit-board right hemisphere with signals running through both.")


# ------------------------------------------------------------------ evolution timeline
def _bez(p0, p1, p2, p3, t):
    u = 1 - t
    return (u ** 3 * p0[0] + 3 * u * u * t * p1[0] + 3 * u * t * t * p2[0] + t ** 3 * p3[0],
            u ** 3 * p0[1] + 3 * u * u * t * p1[1] + 3 * u * t * t * p2[1] + t ** 3 * p3[1])


def build_evolution():
    W, H = 1200, 400
    xs = [130, 365, 600, 835, 1070]
    ys = [250, 226, 196, 158, 116]
    rs = [34, 40, 46, 52, 60]
    names = ["Seed", "Learn", "Adapt", "Evolve", "Omega"]
    descs = ["Starts small", "Takes in data", "Adjusts to change", "Improves itself", "Reaches its prime"]
    cols = [CYAN, "#5FA8FF", VIOLET, MAGENTA, GOLD]
    T, TRAVEL = 10.0, 7.0
    # path + arrival fractions
    seg, cum = [], [0.0]
    path = f"M{xs[0]},{ys[0]}"
    for i in range(4):
        p0, p3 = (xs[i], ys[i]), (xs[i + 1], ys[i + 1])
        p1, p2 = (p0[0] + 110, p0[1]), (p3[0] - 110, p3[1])
        path += f"C{p1[0]},{p1[1]} {p2[0]},{p2[1]} {p3[0]},{p3[1]}"
        ln, prev = 0.0, p0
        for s in range(1, 121):
            q = _bez(p0, p1, p2, p3, s / 120)
            ln += math.hypot(q[0] - prev[0], q[1] - prev[1])
            prev = q
        cum.append(cum[-1] + ln)
    fr = [v / cum[-1] for v in cum]
    d = [lin("eg", 130, 0, 1070, 0, [(0, CYAN), (0.5, VIOLET), (0.8, MAGENTA), (1, GOLD)]),
         lin("go", -150, -100, 150, 120, GOLD_STOPS), glow_filter("ef", 3),
         rad("ebg", 600, 120, 700, [(0, "#1B0E52", .9), (1, "#05030D", 0)])]
    b = [f'<rect width="{W}" height="{H}" fill="url(#ebg)"/>']
    b.append(f'<path d="{path}" stroke="{EDGE}" stroke-width="3" stroke-linecap="round"/>')
    b.append(f'<path d="{path}" stroke="url(#eg)" stroke-width="2.4" stroke-dasharray="5 10" stroke-linecap="round">{animate("stroke-dashoffset", [0, -15], .8)}</path>')
    b.append(f'<circle r="11" fill="{WHITE}" fill-opacity=".18" opacity="0">{motion(path, T, kp=[0, 1, 1], kt=[0, TRAVEL / T, 1])}{animate("opacity", [0, 1, 1, 0, 0], T, kt=[0, .02, TRAVEL / T, TRAVEL / T + .03, 1])}</circle>'
             f'<circle r="5" fill="{WHITE}" filter="url(#ef)" opacity="0">{motion(path, T, kp=[0, 1, 1], kt=[0, TRAVEL / T, 1])}{animate("opacity", [0, 1, 1, 0, 0], T, kt=[0, .02, TRAVEL / T, TRAVEL / T + .03, 1])}</circle>')
    for i in range(5):
        x, y, r_, col = xs[i], ys[i], rs[i], cols[i]
        t_i = fr[i] * TRAVEL
        kt = [0, max(t_i - .25, .01) / T, (t_i + .25) / T, 9.2 / T, 9.8 / T, 1]
        lit = animate("opacity", [.4, .4, 1, 1, .4, .4], T, kt=kt)
        pop = animate_t("scale", ["1", "1", "1.14", "1", "1", "1"], T, kt=[0, max(t_i - .25, .01) / T, (t_i + .1) / T, (t_i + .6) / T, 9.8 / T, 1])
        hexp = "M" + "L".join(f"{n(px)},{n(py)}" for px, py in [pol(0, 0, r_, -90 + 60 * k) for k in range(6)]) + "Z"
        icon = {0: _ev_seed, 1: _ev_learn, 2: _ev_adapt, 3: _ev_evolve, 4: _ev_omega}[i](col)
        b.append(f'<g transform="translate({x} {y})"><g opacity=".4">{pop}{lit}'
                 f'<path d="{hexp}" fill="#0A0624" fill-opacity=".92" stroke="{col}" stroke-width="3" stroke-linejoin="round" filter="url(#ef)"/>'
                 f'<circle r="{r_ + 9}" stroke="{col}" stroke-opacity=".5" stroke-width="1.2" stroke-dasharray="3 7">{spin(0, 0, 14 + i * 3, i % 2 == 0)}</circle>'
                 f'{icon}</g></g>')
        b.append(text(x, y + r_ + 38, names[i], 21, FROST, "sans", 700, anchor="middle")
                 + text(x, y + r_ + 60, descs[i], 14.5, MIST, "sans", 400, anchor="middle"))
    return doc(W, H, "".join(b), "".join(d), "Evolution timeline",
               "Animated evolution timeline from Seed through Learn, Adapt and Evolve to Omega.")


def _node(x, y, r, col, fill=VOID):
    return f'<circle cx="{n(x)}" cy="{n(y)}" r="{r}" fill="{fill}" stroke="{col}" stroke-width="2"/>'


def _ev_seed(col):
    return (f'<circle r="7" fill="{col}">{animate("r", [6, 9, 6], 2.4)}</circle>'
            f'<circle r="12" stroke="{col}" stroke-width="1.6" opacity=".7">{animate("r", [10, 24], 2.4)}{animate("opacity", [.8, 0], 2.4)}</circle>')


def _ev_learn(col):
    pts = [pol(0, 0, 17, -90 + 120 * k) for k in range(3)]
    tri = "M" + "L".join(f"{n(x)},{n(y)}" for x, y in pts) + "Z"
    return (f'<g><path d="{tri}" stroke="{col}" stroke-width="1.8" stroke-linejoin="round"/>' + "".join(_node(x, y, 4.4, col) for x, y in pts)
            + f'<circle r="2.6" fill="{col}"/>{spin(0, 0, 12)}</g>')


def _ev_adapt(col):
    pts = [pol(0, 0, 22, -90 + 60 * k) for k in range(6)]
    ln = "".join(f"M0,0L{n(x)},{n(y)}" for x, y in pts) + "M" + "L".join(f"{n(x)},{n(y)}" for x, y in pts) + "Z"
    return (f'<g><path d="{ln}" stroke="{col}" stroke-width="1.5" stroke-opacity=".8" stroke-linejoin="round"/>' + "".join(_node(x, y, 3.8, col) for x, y in pts)
            + f'<circle r="5" fill="{col}"/>{spin(0, 0, 16, False)}</g>')


def _ev_evolve(col):
    outer = [pol(0, 0, 28, -90 + 45 * k) for k in range(8)]
    inner = [pol(0, 0, 12, -45 + 90 * k) for k in range(4)]
    ln = "M" + "L".join(f"{n(x)},{n(y)}" for x, y in outer) + "Z"
    for i, (x, y) in enumerate(outer):
        ix, iy = inner[(i // 2) % 4]
        ln += f"M{n(x)},{n(y)}L{n(ix)},{n(iy)}"
    ln += "M" + "L".join(f"{n(x)},{n(y)}" for x, y in inner) + "Z"
    return (f'<g><path d="{ln}" stroke="{col}" stroke-width="1.3" stroke-opacity=".85" stroke-linejoin="round"/>'
            + "".join(_node(x, y, 3.4, col) for x, y in outer) + "".join(f'<circle cx="{n(x)}" cy="{n(y)}" r="3.2" fill="{col}"/>' for x, y in inner)
            + f'{spin(0, 0, 22)}</g>')


def _ev_omega(col):
    return (f'<g transform="scale(.27) translate(0 -6)"><path d="{OM_RING}" stroke="url(#go)" stroke-width="30" stroke-linejoin="round" stroke-linecap="round"/></g>'
            f'<circle cy="2" r="6" fill="{CYAN}">{animate("r", [5, 8, 5], 2.2)}</circle>')

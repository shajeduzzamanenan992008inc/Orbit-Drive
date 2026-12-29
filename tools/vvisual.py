"""Explainers: car scene, AI vision, architecture, features, telemetry."""
from vcommon import *
from vemblem import flame, flame_defs


# ------------------------------------------------------------------ hero demo: the car puts a fire out
def _wheel(wx, C):
    spokes = "".join(f"M0,0L{n(pol(0, 0, 14, a)[0])},{n(pol(0, 0, 14, a)[1])}" for a in range(0, 360, 72))
    return (f'<g transform="translate({wx} -21)"><circle r="21" fill="#140706" stroke="#3A1A12" stroke-width="4"/>'
            f'<g><circle r="13" stroke="{ORANGE}" stroke-width="2.4"/><path d="{spokes}" stroke="{ORANGE}" stroke-width="2.2" stroke-linecap="round"/><circle r="4" fill="{ORANGE}"/>'
            f'{animate_t("rotate", ["0", "0", "720", "720"], C, kt=[0, .4 / C, 3.8 / C, 1])}</g></g>')


def build_car_scene():
    W, H, C, GY = 1000, 420, 13.0, 332
    rng = random.Random(8)
    d = [lin("sky", 0, 0, 0, GY, [(0, "#060303"), (0.7, "#150806"), (1, "#2A0E08")]), rad("fg", 800, 300, 380, [(0, ORANGE, .40), (1, ORANGE, 0)]),
         lin("rd", 0, GY, 0, H, [(0, "#1A0C0A"), (1, "#080404")]), lin("bd", 0, -52, 0, -14, [(0, "#E8502D"), (1, "#8E1F12")]),
         lin("gl", 0, -74, 0, -52, [(0, "#7FE0FF"), (1, "#1A4A66")]), lin("bm", 98, 0, 330, 0, [(0, GOLD, .5), (1, GOLD, 0)]),
         flame_defs("c"), glow_filter("cf", 3), glow_filter("cf2", 6)]
    b = [f'<rect width="{W}" height="{H}" fill="url(#sky)"/>']
    for _ in range(46):
        b.append(f'<circle cx="{n(rng.uniform(0, W))}" cy="{n(rng.uniform(0, 200))}" r="{n(rng.uniform(.5, 1.4))}" fill="{WHITE}" opacity=".2">{animate("opacity", [.1, .8, .1], rng.uniform(2, 5), begin=-rng.uniform(0, 5))}</circle>')
    x = 0
    while x < 760:
        bw, bh = rng.randint(40, 84), rng.randint(60, 170)
        b.append(f'<rect x="{x}" y="{GY - bh}" width="{bw}" height="{bh}" fill="#130808"/>')
        for _ in range(rng.randint(2, 6)):
            wx, wy = x + rng.randint(6, bw - 10), GY - rng.randint(14, bh - 8)
            b.append(f'<rect x="{wx}" y="{wy}" width="4" height="6" fill="{GOLD}" opacity="{rng.choice([.1, .35, .6])}"/>')
        x += bw + rng.randint(4, 14)
    b.append(f'<rect width="{W}" height="{H}" fill="url(#fg)"/><rect y="{GY}" width="{W}" height="{H - GY}" fill="url(#rd)"/><line x1="0" y1="{GY}" x2="{W}" y2="{GY}" stroke="{EDGE}" stroke-width="2"/>')
    b.append(f'<line x1="0" y1="{GY + 40}" x2="{W}" y2="{GY + 40}" stroke="{GOLD}" stroke-opacity=".4" stroke-width="3" stroke-dasharray="40 32"/>')
    # fire cluster
    fk = [0, 6.2 / C, 9.4 / C, 11.4 / C, 12.4 / C, 1]
    for fx, sc, dur, sd in ((800, 1.25, .9, 1), (734, .7, .8, 2), (864, .62, .95, 3)):
        b.append(f'<g transform="translate({fx} {GY})"><g>{animate_t("scale", [str(sc), str(sc), str(round(sc * .06, 3)), str(round(sc * .06, 3)), str(sc), str(sc)], C, kt=fk)}{flame("c", dur, 5, sd, "cf2")}</g></g>')
    for k in range(4):
        b.append(f'<circle cx="{800 + k * 12 - 18}" cy="{GY - 210}" r="26" fill="#3A2420" opacity="0">{animate_t("translate", ["0 0", f"{20 + k * 8} -90"], 5, begin=-k * 1.2)}{animate("opacity", [0, .22, 0], 5, begin=-k * 1.2)}</circle>')
    for k in range(6):
        t0 = 6.6 + k * .6
        kk = [0, t0 / C, (t0 + .5) / C, (t0 + 2.0) / C, 1]
        b.append(f'<circle cx="{790 + (k % 3) * 14}" cy="{GY - 120}" r="12" fill="#CFE6F2" opacity="0">{animate("opacity", [0, 0, .4, 0, 0], C, kt=kk)}{animate("r", [10, 10, 14, 30, 30], C, kt=kk)}{animate_t("translate", ["0 30", "0 30", "0 10", "0 -80", "0 -80"], C, kt=kk)}</circle>')
    # the car
    wheels = _wheel(-62, C) + _wheel(64, C)
    nz = f'<rect x="0" y="-5" width="60" height="10" rx="5" fill="#C9D3DB"/><rect x="54" y="-8" width="14" height="16" rx="3" fill="#8FA3B3"/>'
    car = (f'<ellipse cx="0" cy="2" rx="118" ry="7" fill="#000" opacity=".45"/>'
           f'<path d="M48,-30L130,-30L130,-30Z" fill="none"/><path d="M98,-30L330,-86L330,-4Z" fill="url(#bm)" opacity="0">{animate("opacity", [0, 0, .9, .9, 0, 0], C, kt=[0, .4 / C, .9 / C, 4.0 / C, 4.6 / C, 1])}</path>'
           f'<g transform="translate(68 -61)" opacity="0"><g>{animate_t("rotate", ["-16", "-16", "10", "-16", "-16"], C, kt=[0, 3.9 / C, 4.4 / C, 4.9 / C, 1])}<path d="M0,0L250,-56A256,256 0 0 1 250,48Z" fill="{CYAN}" fill-opacity=".24"/></g>{animate("opacity", [0, 0, 1, 1, 0, 0], C, kt=[0, 3.9 / C, 4.1 / C, 4.8 / C, 5.0 / C, 1])}</g>'
           f'<path d="M-102,-22V-44Q-102,-52 -94,-52H66L96,-38Q104,-34 104,-26V-22Z" fill="url(#bd)" stroke="{ORANGE}" stroke-width="1.6"/><path d="M-102,-22H104V-14H-102Z" fill="#1A0B08"/>'
           f'<rect x="-98" y="-86" width="58" height="36" rx="18" fill="#B3261E" stroke="{RED}" stroke-width="1.6"/><path d="M-84,-86V-50M-66,-86V-50M-48,-86V-50" stroke="#FFD2C9" stroke-opacity=".45" stroke-width="3"/>'
           f'<path d="M-30,-52V-66Q-30,-74 -22,-74H20Q28,-74 31,-66L38,-52Z" fill="url(#gl)" stroke="{ORANGE}" stroke-width="1.6"/>'
           f'<rect x="46" y="-72" width="46" height="22" rx="11" fill="#0E0505" stroke="{CYAN}" stroke-width="1.8"/><rect x="54" y="-64" width="30" height="6" rx="3" fill="{CYAN}" opacity=".35"/>'
           f'<rect x="56" y="-65" width="9" height="8" rx="2" fill="{WHITE}" filter="url(#cf)">{animate("x", [56, 74, 56], 1.6)}</rect>'
           f'<rect x="-8" y="-84" width="16" height="9" rx="3" fill="{RED}" filter="url(#cf2)">{animate("fill", [RED, CYAN, RED], .6, calc="discrete", kt=[0, .5, 1])}</rect>'
           f'<g transform="translate(6 -80)"><rect x="-9" y="-2" width="18" height="8" rx="3" fill="#3A1A12" stroke="{MT if False else "#6C7F8A"}"/><g>{animate_t("rotate", ["-6", "-6", "-26", "-26", "-6", "-6"], C, kt=[0, 4.9 / C, 5.5 / C, 9.8 / C, 10.4 / C, 1])}{nz}</g></g>'
           + wheels)
    b.append(f'<g transform="translate(0 {GY})" opacity="0">{animate("opacity", [0, 1, 1, 0, 0], C, kt=[0, .4 / C, 11.2 / C, 11.8 / C, 1])}'
             f'<g>{animate_t("translate", ["40 0", "40 0", "330 0", "330 0", "40 0", "40 0"], C, kt=[0, .4 / C, 3.8 / C, 11.8 / C, 11.81 / C, 1], splines=EASE_OUT)}{car}</g></g>')
    # AI reticle on the fire
    br = "".join(f'<path d="M{sx * 104},{sy * 80}V{sy * 112}H{sx * 72}"/>' for sx in (-1, 1) for sy in (-1, 1))
    rk = [0, 4.4 / C, 5.1 / C, 10.8 / C, 11.3 / C, 1]
    b.append(f'<g transform="translate(800 {GY - 112})" opacity="0" fill="none" stroke-width="4" stroke-linecap="round" stroke-linejoin="round" stroke="{CYAN}" filter="url(#cf)">'
             f'{animate("stroke", [CYAN, CYAN, MINT, MINT], C, kt=[0, 9.3 / C, 9.6 / C, 1])}{animate("opacity", [0, 0, 1, 1, 0, 0], C, kt=rk)}'
             f'<g>{animate_t("scale", ["1.7", "1.7", "1", "1", "1", "1"], C, kt=rk, splines=EASE_OUT)}{br}</g></g>')
    b.append(f'<g opacity="0">{text(700, GY - 218, "FIRE 97%", 15, ORANGE, "mono", 700)}{animate("opacity", [0, 0, 1, 1, 0, 0], C, kt=[0, 4.8 / C, 5.1 / C, 9.3 / C, 9.5 / C, 1])}</g>')
    b.append(f'<g opacity="0">{text(700, GY - 218, "FIRE OUT", 15, MINT, "mono", 700)}{animate("opacity", [0, 0, 1, 1, 0, 0], C, kt=[0, 9.6 / C, 9.9 / C, 11.0 / C, 11.3 / C, 1])}</g>')
    # water jet
    jp = "M395,223Q620,110 788,258"
    jets = (f'<path d="{jp}" stroke="{CYAN}" stroke-opacity=".25" stroke-width="14" stroke-linecap="round"/><path d="{jp}" stroke="{CYAN}" stroke-width="6" stroke-linecap="round" stroke-dasharray="12 12">{animate("stroke-dashoffset", [0, -24], .45)}</path>'
            f'<path d="{jp}" stroke="{WHITE}" stroke-width="2" stroke-linecap="round" stroke-dasharray="3 21">{animate("stroke-dashoffset", [0, -24], .45)}</path>'
            + "".join(f'<circle r="3.4" fill="{WHITE}">{motion(jp, 1.1, begin=-j * .22)}</circle>' for j in range(5)))
    b.append(f'<g opacity="0" filter="url(#cf)">{jets}{animate("opacity", [0, 0, 1, 1, 0, 0], C, kt=[0, 5.6 / C, 5.9 / C, 9.5 / C, 9.9 / C, 1])}</g>')
    b.append(f'<rect x="1" y="1" width="{W - 2}" height="{H - 2}" rx="20" stroke="{ORANGE}" stroke-opacity=".3" stroke-width="2"/>')
    return doc(W, H, "".join(b), "".join(d), "VYRON-X in action", "Animated scene: the fire fighting car drives up, its AI locks on to the fire, aims the nozzle and puts the flames out.")


# ------------------------------------------------------------------ AI vision HUD
def build_ai_vision():
    W, H = 800, 480
    VX, VY, VW, VH = 24, 72, 752, 384
    d = [lin("tc", 0, 0, 0, 1, [(0, "#0B0A2A"), (1, "#240A22")], units="objectBoundingBox"), rad("c1", 200, 160, 230, [(0, "#4B2BFF", .32), (1, "#4B2BFF", 0)]), rad("c2", 640, 380, 210, [(0, "#8A1FA2", .30), (1, "#8A1FA2", 0)]),
         rad("w1", 520, 262, 240, [(0, "#C2185B", .45), (1, "#C2185B", 0)]), rad("h1", 520, 262, 150, [(0, RED, .7), (1, RED, 0)]), rad("h2", 520, 262, 96, [(0, ORANGE, .9), (1, ORANGE, 0)]),
         rad("h3", 520, 262, 56, [(0, GOLD, 1), (1, GOLD, 0)]), rad("h4", 520, 262, 26, [(0, WHITE, 1), (1, WHITE, 0)]), rad("h5", 230, 340, 60, [(0, ORANGE, .6), (1, ORANGE, 0)]),
         lin("scn", 0, 0, 0, 70, [(0, CYAN, 0), (.85, CYAN, .22), (1, CYAN, .7)]),
         lin("tmp", 0, 0, 0, 1, [(0, WHITE), (.18, GOLD), (.4, ORANGE), (.62, RED), (.82, "#7A1FA2"), (1, "#2A1B6B")], units="objectBoundingBox"),
         f'<clipPath id="vp"><rect x="{VX}" y="{VY}" width="{VW}" height="{VH}" rx="16"/></clipPath>', glow_filter("vf", 2.4),
         '<pattern id="gr" width="40" height="40" patternUnits="userSpaceOnUse"><path d="M40,0H0V40" stroke="#fff" stroke-opacity=".05"/></pattern>']
    b = [f'<rect x="1" y="1" width="{W - 2}" height="{H - 2}" rx="24" fill="#0E0606" stroke="{EDGE}" stroke-width="2"/>',
         f'<circle cx="46" cy="36" r="6" fill="{RED}">{animate("opacity", [1, .2, 1], 1.2)}</circle>', text(64, 42, "AI vision", 18, FROST, "sans", 700),
         f'<rect x="690" y="20" width="84" height="30" rx="15" fill="{PANEL}" stroke="{CYAN}" stroke-opacity=".6"/>' + text(732, 41, "Live", 14, CYAN, "sans", 700, anchor="middle")]
    vp = (f'<rect x="{VX}" y="{VY}" width="{VW}" height="{VH}" fill="url(#tc)"/>'
          f'<g>{animate_t("translate", ["0 0", "30 -20", "0 0"], 14)}<rect x="0" y="0" width="{W}" height="{H}" fill="url(#c1)"/></g>'
          f'<g>{animate_t("translate", ["0 0", "-26 14", "0 0"], 11)}<rect x="0" y="0" width="{W}" height="{H}" fill="url(#c2)"/></g>'
          f'<rect x="0" y="0" width="{W}" height="{H}" fill="url(#h5)"/><rect x="0" y="0" width="{W}" height="{H}" fill="url(#w1)"/>'
          f'<g><rect width="{W}" height="{H}" fill="url(#h1)">{animate("opacity", [.8, 1, .75, 1, .8], 1.3)}</rect><rect width="{W}" height="{H}" fill="url(#h2)">{animate("opacity", [1, .75, 1, .85, 1], 1.0)}</rect>'
          f'<rect width="{W}" height="{H}" fill="url(#h3)">{animate("opacity", [.8, 1, .85, 1, .8], .8)}</rect><rect width="{W}" height="{H}" fill="url(#h4)"/></g>'
          f'<rect x="{VX}" y="{VY}" width="{VW}" height="{VH}" fill="url(#gr)"/>'
          f'<rect x="{VX}" y="{VY - 70}" width="{VW}" height="70" fill="url(#scn)">{animate_t("translate", ["0 0", f"0 {VH + 70}"], 4)}</rect>')
    b.append(f'<g clip-path="url(#vp)">{vp}</g>')
    # detection box
    br = "".join(f'<path d="M{sx * 112},{sy * 90}V{sy * 124}H{sx * 76}"/>' for sx in (-1, 1) for sy in (-1, 1))
    b.append(f'<g transform="translate(520 262)" fill="none" stroke="{CYAN}" stroke-width="3.6" stroke-linecap="round" stroke-linejoin="round" filter="url(#vf)"><g>'
             f'{animate_t("translate", ["0 0", "5 -3", "-4 2", "0 0"], 3.2)}{animate_t("scale", ["1", "1.04", "1"], 1.8) if False else ""}{br}'
             f'<rect x="-112" y="-158" width="124" height="28" rx="6" fill="{RED}" stroke="none"/><text x="-102" y="-138" class="mono" font-size="14" font-weight="700" fill="{WHITE}" stroke="none">Fire 97%</text></g></g>')
    b.append(f'<g stroke="{CYAN}" stroke-opacity=".7" stroke-width="1.6" fill="none"><circle cx="400" cy="264" r="26"/><path d="M400,222V244M400,284V306M358,264H380M420,264H442"/></g>')
    b.append(f'<g clip-path="url(#vp)"><rect x="{VX}" y="{VY + VH - 46}" width="{VW}" height="46" fill="#000" fill-opacity=".5"/>'
             + text(48, VY + VH - 17, "Distance 2.4 m", 14, FROST, "mono", 500) + f'<circle cx="352" cy="{VY + VH - 23}" r="5" fill="{CYAN}">{animate("opacity", [1, .2, 1], 1)}</circle>'
             + text(366, VY + VH - 17, "Target locked", 14, CYAN, "mono", 700) + text(620, VY + VH - 17, "Heat high", 14, ORANGE, "mono", 700) + '</g>')
    b.append(f'<rect x="740" y="96" width="14" height="300" rx="7" fill="url(#tmp)"/><path d="M730,0L742,7L730,14Z" fill="{WHITE}" transform="translate(0 130)">{animate_t("translate", ["0 118", "0 140", "0 112", "0 118"], 2.4)}</path>')
    b.append(text(747, 88, "hot", 12, MIST, "sans", 400, anchor="middle") + text(747, 414, "cool", 12, MIST, "sans", 400, anchor="middle"))
    return doc(W, H, "".join(b), "".join(d), "VYRON-X AI vision", "Animated AI vision view: a thermal image with a hot spot, a locked detection box, scan line and readouts.")


# ------------------------------------------------------------------ architecture
def _i_sensor():
    return f'<path d="M3,22Q22,5 41,22Q22,39 3,22Z"/><circle cx="22" cy="22" r="6" fill="{CYAN}" stroke="none">{animate("r", [6, 4, 6], 2.4)}</circle>'


def _i_ai():
    return ('<path d="M6,14V6H14M38,14V6H30M6,30V38H14M38,30V38H30"/>' f'<path d="M22,12C26,18 29,20 29,25A7,7 0 0 1 15,25C15,20 18,18 22,12Z" fill="{ORANGE}" fill-opacity=".35" stroke-width="2">{animate("fill-opacity", [.2, .6, .2], 1.4)}</path>')


def _i_chip():
    return ('<rect x="11" y="11" width="22" height="22" rx="3"/><path d="M17,11V5M27,11V5M17,33V39M27,33V39M11,17H5M11,27H5M33,17H39M33,27H39"/>'
            f'<rect x="17" y="17" width="10" height="10" rx="2" fill="{CYAN}" fill-opacity=".4" stroke="none">{animate("fill-opacity", [.2, .8, .2], 1.6)}</rect>')


def _i_drive():
    sp = "".join(f"M0,0L{n(pol(0, 0, 9, a)[0])},{n(pol(0, 0, 9, a)[1])}" for a in range(0, 360, 72))
    return (f'<g transform="translate(14 25)"><circle r="12"/><path d="{sp}" stroke-width="1.8">{spin(0, 0, 3)}</path></g>'
            f'<path d="M34,8C38,14 40,16 40,20A6,6 0 0 1 28,20C28,16 30,14 34,8Z" fill="{CYAN}" fill-opacity=".3" stroke="{CYAN}"/>')


def build_architecture():
    W, H, C = 1200, 370, 7.0
    d = [lin("ag", 0, 0, 1200, 0, [(0, CYAN), (.5, ORANGE), (1, RED)]), glow_filter("af", 2.4), rad("abg", 600, 120, 700, [(0, "#2A0E08", .8), (1, "#080404", 0)])]
    NX, NW, NY, NH = [40, 340, 640, 940], 220, 40, 150
    MY = NY + NH / 2
    b = [f'<rect width="{W}" height="{H}" fill="url(#abg)"/>']
    cols = [CYAN, GOLD, ORANGE]
    for k in range(3):
        x1, x2 = NX[k] + NW, NX[k + 1]
        b.append(f'<line x1="{x1}" y1="{MY}" x2="{x2 - 8}" y2="{MY}" stroke="{EDGE}" stroke-width="2"/>'
                 f'<line x1="{x1}" y1="{MY}" x2="{x2 - 8}" y2="{MY}" stroke="{cols[k]}" stroke-width="2.4" stroke-dasharray="5 9" stroke-linecap="round">{animate("stroke-dashoffset", [0, -14], .7)}</line>'
                 f'<path d="M{x2 - 16},{MY - 7}L{x2 - 5},{MY}L{x2 - 16},{MY + 7}" stroke="{cols[k]}" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/>')
    xa, xb, yb = NX[3] + NW / 2, NX[0] + NW / 2, NY + NH
    loop = f"M{xa},{yb}V{yb + 40}Q{xa},{yb + 58} {xa - 18},{yb + 58}H{xb + 18}Q{xb},{yb + 58} {xb},{yb + 40}V{yb + 10}"
    b.append(f'<path d="{loop}" stroke="{EDGE}" stroke-width="2"/><path d="{loop}" stroke="{MINT}" stroke-width="2.4" stroke-dasharray="5 9" stroke-linecap="round">{animate("stroke-dashoffset", [0, -14], .7)}</path>'
             f'<path d="M{xb - 7},{yb + 20}L{xb},{yb + 8}L{xb + 7},{yb + 20}" stroke="{MINT}" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/>')

    def packet(path, start, move, col):
        return (f'<g opacity="0"><circle r="9" fill="{col}" fill-opacity=".25"/><circle r="4.6" fill="{WHITE}" stroke="{col}" stroke-width="2"/>{motion(path, C, begin=start, kp=[0, 1, 1], kt=[0, move / C, 1])}'
                f'{animate("opacity", [0, 1, 1, 0, 0], C, kt=[0, .02, max(move / C - .02, .03), move / C, 1], begin=start)}</g>')
    for k in range(3):
        b.append(packet(f"M{NX[k] + NW},{MY}H{NX[k + 1] - 6}", .2 + .8 * k, .8, cols[k]))
    b.append(packet(loop, 3.4, 2.6, MINT))
    nodes = [("Sensors", "Flame, heat and camera", "look for the fire", _i_sensor), ("AI vision", "Finds the fire and", "decides where to aim", _i_ai),
             ("Controller", "Turns decisions into", "motor and pump signals", _i_chip), ("Drive and pump", "Moves the car and", "sprays the water", _i_drive)]
    flash = [[0.0, 6.0], [1.0], [1.8], [2.6]]
    for i, (ttl, l1, l2, ic) in enumerate(nodes):
        x = NX[i]
        fv, fk = pulse_track(flash[i], .7, C, hi=1.0, lo=.4)
        b.append(f'<g><rect x="{x}" y="{NY}" width="{NW}" height="{NH}" rx="20" fill="{PANEL}" fill-opacity=".92"/>'
                 f'<rect x="{x}" y="{NY}" width="{NW}" height="{NH}" rx="20" stroke="url(#ag)" stroke-width="2" stroke-opacity=".4">{animate("stroke-opacity", fv, C, kt=fk)}</rect>'
                 f'<g transform="translate({x + 24} {NY + 20})" stroke="{CYAN}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" fill="none">{ic()}</g>'
                 + text(x + 24, NY + 96, ttl, 19, FROST, "sans", 700) + text(x + 24, NY + 119, l1, 14, MIST, "sans", 400) + text(x + 24, NY + 137, l2, 14, MIST, "sans", 400) + '</g>')
    b.append(text(NX[0] + NW / 2 + (xa - xb) / 2, yb + 86, "Checks if the fire is out", 15, LAV, "sans", 400, anchor="middle"))
    ly = yb + 138
    b.append(f'<circle cx="470" cy="{ly - 5}" r="5" fill="{ORANGE}"/>' + text(484, ly, "Detect and act", 14, MIST, "sans", 400) + f'<circle cx="640" cy="{ly - 5}" r="5" fill="{MINT}"/>' + text(654, ly, "Check result", 14, MIST, "sans", 400))
    return doc(W, H, "".join(b), "".join(d), "How VYRON-X works", "Diagram: sensors, AI vision, controller and drive-and-pump, with a loop that checks whether the fire is out.")


# ------------------------------------------------------------------ features
def _f_eye(c):
    return f'<path d="M6,28Q28,8 50,28Q28,48 6,28Z"/><circle cx="28" cy="28" r="8" fill="{c}" fill-opacity=".3">{animate("r", [8, 5, 8], 2.4)}</circle>'


def _f_aim(c):
    return f'<g>{spin(28, 28, 10)}<circle cx="28" cy="28" r="14"/><path d="M28,8V18M28,38V48M8,28H18M38,28H48"/></g><circle cx="28" cy="28" r="3" fill="{c}" stroke="none"/>'


def _f_drop(c):
    return (f'<path d="M28,8C37,20 42,26 42,33A14,14 0 0 1 14,33C14,26 19,20 28,8Z"/>'
            f'<path d="M22,34A6,6 0 0 0 28,40" stroke="{WHITE}" stroke-width="2">{animate("stroke-opacity", [1, .2, 1], 2)}</path>')


def _f_wheel(c):
    sp = "".join(f"M28,28L{n(pol(28, 28, 12, a)[0])},{n(pol(28, 28, 12, a)[1])}" for a in range(0, 360, 60))
    return f'<circle cx="28" cy="28" r="19"/><circle cx="28" cy="28" r="4" fill="{c}" stroke="none"/><path d="{sp}" stroke-width="2.2">{spin(28, 28, 3)}</path>'


def _f_safe(c):
    return (f'<path d="M28,8L44,14V28C44,38 36,45 28,48C20,45 12,38 12,28V14Z"/><path d="M28,20V31" stroke-width="3"/><circle cx="28" cy="38" r="1.8" fill="{c}" stroke="none">{animate("opacity", [1, .2, 1], 1.4)}</circle>')


def _f_grow(c):
    return (f'<rect x="9" y="9" width="38" height="38" rx="9"/><path d="M28,19V37M19,28H37">{animate("stroke-opacity", [1, .35, 1], 2.4)}</path>')


def build_features():
    W, H = 1200, 516
    d = [glow_filter("ff", 2.2)]
    feats = [("AI fire detection", ["Spots flames and heat so the", "car knows where to look."], _f_eye), ("Smart targeting", ["Aims the nozzle at the fire", "before it starts to spray."], _f_aim),
             ("Puts the fire out", ["Sprays water on the flames", "until they are gone."], _f_drop), ("Moves to the fire", ["Drives toward the fire on", "its own wheels."], _f_wheel),
             ("Safety first", ["Keeps people away from", "the danger zone."], _f_safe), ("Built to grow", ["Add sensors or upgrade the", "AI whenever you like."], _f_grow)]
    b = []
    cw, chh, gx, gy, mx, my = 360, 214, 30, 28, 30, 30
    for i, (ttl, lines, icon) in enumerate(feats):
        col_, row_ = i % 3, i // 3
        x, y = mx + col_ * (cw + gx), my + row_ * (chh + gy)
        path = rrect(x, y, cw, chh, 18)
        accent = [CYAN, ORANGE, GOLD][col_]
        d.append(rad(f"fc{i}", x + 40, y + 20, 260, [(0, accent, .16), (1, accent, 0)]))
        b.append(f'<path d="{path}" fill="{PANEL}" fill-opacity=".9"/><path d="{path}" fill="url(#fc{i})"/><path d="{path}" stroke="{EDGE}" stroke-width="1.5"/>'
                 + comet_border(path, accent, 2.4, .13, 8, begin=-i * 1.4)
                 + f'<rect x="{x + 26}" y="{y + 26}" width="58" height="58" rx="15" fill="#241009" stroke="{accent}" stroke-opacity=".55" stroke-width="1.4"/>'
                 + f'<g transform="translate({x + 27} {y + 27})" stroke="{accent}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" fill="none" filter="url(#ff)">{icon(accent)}</g>'
                 + text(x + 26, y + 122, ttl, 20, FROST, "sans", 700) + text(x + 26, y + 150, lines[0], 15, MIST, "sans", 400) + text(x + 26, y + 172, lines[1], 15, MIST, "sans", 400))
    return doc(W, H, "".join(b), "".join(d), "VYRON-X features", "Six animated feature cards: AI fire detection, smart targeting, puts the fire out, moves to the fire, safety first, built to grow.")


# ------------------------------------------------------------------ telemetry gauges
def build_telemetry():
    W, H, C = 760, 280, 10.0
    d = [glow_filter("gf", 2.4), lin("gh", 0, 0, 1, 0, [(0, GOLD), (1, RED)], units="objectBoundingBox")]
    L = 2 * math.pi * 58 * .75
    full = 2 * math.pi * 58
    gauges = [("Heat", "Fire detected", RED, [.82, .82, .3, .3, .82], [0, .35, .62, .88, 1]), ("Water", "Tank level", CYAN, [.9, .9, .42, .42, .9], [0, .3, .62, .9, 1]),
              ("Battery", "Power", MINT, [.8, .77, .74, .77, .8], [0, .3, .6, .85, 1]), ("Signal", "Link", GOLD, [.92, .6, .86, .7, .92], [0, .25, .5, .75, 1])]
    b = [f'<rect x="1" y="1" width="{W - 2}" height="{H - 2}" rx="22" fill="#0E0606" stroke="{EDGE}" stroke-width="2"/>']
    for i, (lab, sub, col, vals, kt) in enumerate(gauges):
        cx, cy = 100 + i * 188, 118
        dash = [f"{n(L * v)} {n(full)}" for v in vals]
        icon = ["M0,-10C5,-4 8,0 8,4A8,8 0 0 1 -8,4C-8,0 -5,-4 0,-10Z", "M0,-10C6,-2 9,2 9,6A9,9 0 0 1 -9,6C-9,2 -6,-2 0,-10Z", "M-9,-5H7V5H-9Z M7,-2H10V2H7Z", "M-9,3Q0,-8 9,3 M-5,6Q0,0 5,6"][i]
        b.append(f'<g transform="translate({cx} {cy})"><g transform="rotate(135)"><circle r="58" stroke="{EDGE}" stroke-width="11" stroke-linecap="round" stroke-dasharray="{n(L)} {n(full)}"/>'
                 f'<g filter="url(#gf)"><circle r="58" stroke="{col}" stroke-width="11" stroke-linecap="round" stroke-dasharray="{dash[0]}">{animate("stroke-dasharray", dash, C, kt=kt)}</circle></g></g>'
                 f'<path d="{icon}" stroke="{col}" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round" fill="{col}" fill-opacity=".2"/></g>'
                 + text(cx, cy + 92, lab, 18, FROST, "sans", 700, anchor="middle") + text(cx, cy + 114, sub, 13.5, MIST, "sans", 400, anchor="middle"))
    return doc(W, H, "".join(b), "".join(d), "VYRON-X status gauges", "Animated gauges for heat, water, battery and signal (sample values).")

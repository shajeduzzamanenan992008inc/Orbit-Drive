"""Visual explainers: radar, architecture flow, feature cards, Telegram chat demo."""
from common import *
from emblem import wedge_slices


# ------------------------------------------------------------------ radar
def build_radar():
    W = H = 640
    cx = cy = 320
    d = [lin("rg", 40, 40, 600, 600, BRAND_STOPS),
         rad("rp", 320, 250, 360, [(0, "#102A5C"), (0.55, "#070F24"), (1, "#04070D")]),
         glow_filter("rf", 3), glow_filter("rf2", 6)]
    b = [f'<circle cx="{cx}" cy="{cy}" r="304" fill="url(#rp)"/>',
         f'<circle cx="{cx}" cy="{cy}" r="303" stroke="url(#rg)" stroke-opacity=".6" stroke-width="2"/>']
    for r_, op, w_ in [(60, .30, 1.2), (120, .30, 1.2), (180, .30, 1.2), (240, .30, 1.2), (296, .55, 2)]:
        b.append(f'<circle cx="{cx}" cy="{cy}" r="{r_}" stroke="{BLUE}" stroke-opacity="{op}" stroke-width="{w_}"/>')
    for a in (0, 45, 90, 135):
        x1, y1 = pol(cx, cy, 296, a)
        x2, y2 = pol(cx, cy, 296, a + 180)
        b.append(f'<line x1="{n(x1)}" y1="{n(y1)}" x2="{n(x2)}" y2="{n(y2)}" stroke="{BLUE}" stroke-opacity="{.34 if a % 90 == 0 else .16}" '
                 f'stroke-width="1" {"" if a % 90 == 0 else "stroke-dasharray=\"4 6\""}/>')
    c1 = 2 * math.pi * 291
    b.append(f'<circle cx="{cx}" cy="{cy}" r="291" stroke="{BLUE}" stroke-opacity=".55" stroke-width="8" stroke-dasharray="1.4 {n(c1 / 120 - 1.4)}"/>')
    b.append(f'<circle cx="{cx}" cy="{cy}" r="291" stroke="{CYAN}" stroke-opacity=".8" stroke-width="12" stroke-dasharray="2 {n(c1 / 12 - 2)}"/>')
    for lab, ang in [("E", 0), ("S", 90), ("W", 180), ("N", 270)]:
        x, y = pol(cx, cy, 268, ang)
        b.append(text(x, y + 4, lab, 12, MIST, "mono", 400, anchor="middle"))

    # sweep
    b.append(f'<g>{wedge_slices(cx, cy, 296, CYAN, slices=14, span=5.0, peak=0.38, power=1.9)}'
             f'<line x1="{cx}" y1="{cy}" x2="{cx + 296}" y2="{cy}" stroke="{CYAN}" stroke-opacity=".9" stroke-width="1.8"/>'
             f'{spin(cx, cy, 6)}</g>')

    # centre pings
    for k in range(3):
        b.append(f'<circle cx="{cx}" cy="{cy}" r="22" stroke="{CYAN}" stroke-width="1.6" opacity="0">'
                 f'{animate("r", [22, 296], 4.5, begin=-k * 1.5)}'
                 f'{animate("opacity", [0.6, 0], 4.5, begin=-k * 1.5)}</circle>')

    # devices
    devs = [("Pixel-8", 110, 330), ("Galaxy-A54", 185, 40), ("Redmi-Note", 235, 200),
            ("Tablet-01", 150, 250), ("Phone-05", 255, 300), ("Phone-06", 90, 140)]
    for name, r_, th in devs:
        x, y = pol(cx, cy, r_, th)
        t0 = th / 60.0
        col = GREEN if r_ < 200 else BLUE
        dim = f'{animate("opacity", [1, 0.3, 0.3], 6, kt=[0, 0.55, 1], begin=t0)}'
        b.append(f'<g><circle cx="{n(x)}" cy="{n(y)}" r="5.5" fill="{col}" filter="url(#rf)" opacity=".3">{dim}</circle>'
                 f'<circle cx="{n(x)}" cy="{n(y)}" r="5" stroke="{col}" stroke-width="1.8" opacity="0">'
                 f'{animate("r", [5, 30, 30], 6, kt=[0, .27, 1], begin=t0)}'
                 f'{animate("opacity", [0.95, 0, 0], 6, kt=[0, .27, 1], begin=t0)}</circle>'
                 f'<g opacity=".3">{text(x + 11, y - 9, name, 12, FROST, "mono", 400)}{dim}</g></g>')

    # core
    hp, _ = hexagon(cx, cy, 22)
    b.append(f'<g filter="url(#rf)"><path d="{hp}" fill="#06112A" stroke="url(#rg)" stroke-width="3" stroke-linejoin="round"/>'
             f'<path d="M{cx - 8},{cy - 7}H{cx + 8}M{cx},{cy - 7}V{cy + 9}" stroke="{CYAN}" stroke-width="3.2" stroke-linecap="round">'
             f'{animate("stroke-opacity", [1, .55, 1], 2.4)}</path></g>')
    return doc(W, H, "".join(b), "".join(d), "T.A.R.M.S. device radar",
               "Animated radar sweep that lights up managed Android devices as the beam passes over them.")


# ------------------------------------------------------------------ architecture
def build_architecture():
    W, H = 1200, 350
    C = 6.0
    d = [lin("ag", 0, 0, 1200, 0, BRAND_STOPS), lin("ab", 0, 0, 1200, 0, [(0, BLUE), (1, CYAN)]),
         lin("agr", 0, 0, 1200, 0, [(0, GREEN), (1, CYAN)]),
         glow_filter("af", 2.4), glow_filter("af2", 5),
         rad("abg", 600, 100, 700, [(0, "#0F2147", .8), (1, "#05080F", 0)])]
    NX = [40 + i * 306.67 for i in range(4)]
    NW, NY, NH = 200, 36, 150
    MY = NY + NH / 2
    b = [f'<rect width="{W}" height="{H}" fill="url(#abg)"/>']

    # connectors (outbound)
    for k in range(3):
        x1, x2 = NX[k] + NW, NX[k + 1]
        b.append(f'<line x1="{n(x1)}" y1="{MY}" x2="{n(x2 - 8)}" y2="{MY}" stroke="{EDGE}" stroke-width="2"/>'
                 f'<line x1="{n(x1)}" y1="{MY}" x2="{n(x2 - 8)}" y2="{MY}" stroke="{BLUE}" stroke-width="2.4" stroke-dasharray="5 9" stroke-linecap="round">'
                 f'{animate("stroke-dashoffset", [0, -14], 0.7)}</line>'
                 f'<path d="M{n(x2 - 16)},{MY - 7}L{n(x2 - 5)},{MY}L{n(x2 - 16)},{MY + 7}" stroke="{BLUE}" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/>')
    # return path
    xa, xb = NX[3] + NW / 2, NX[0] + NW / 2
    ret = (f"M{n(xa)},{NY + NH}V{NY + NH + 40}Q{n(xa)},{NY + NH + 58} {n(xa - 18)},{NY + NH + 58}"
           f"H{n(xb + 18)}Q{n(xb)},{NY + NH + 58} {n(xb)},{NY + NH + 40}V{NY + NH + 10}")
    b.append(f'<path d="{ret}" stroke="{EDGE}" stroke-width="2"/>'
             f'<path d="{ret}" stroke="{GREEN}" stroke-width="2.4" stroke-dasharray="5 9" stroke-linecap="round">'
             f'{animate("stroke-dashoffset", [0, -14], 0.7)}</path>'
             f'<path d="M{n(xb - 7)},{NY + NH + 20}L{n(xb)},{NY + NH + 8}L{n(xb + 7)},{NY + NH + 20}" stroke="{GREEN}" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/>')

    # packets
    def packet(path, start, move, col):
        kt = [0, move / C, 1]
        return (f'<g opacity="0"><circle r="9" fill="{col}" fill-opacity=".25"/><circle r="4.6" fill="{WHITE}" stroke="{col}" stroke-width="2"/>'
                f'{motion(path, C, begin=start, kp=[0, 1, 1], kt=kt)}'
                f'{animate("opacity", [0, 1, 1, 0, 0], C, kt=[0, .02, max(move / C - .02, .03), move / C, 1], begin=start)}</g>')
    for k in range(3):
        p_ = f"M{n(NX[k] + NW)},{MY}H{n(NX[k + 1] - 6)}"
        b.append(packet(p_, 0.2 + 0.8 * k, 0.8, BLUE))
    b.append(packet(ret, 3.2, 2.2, GREEN))

    # nodes
    nodes = [("Operator", "You, in Telegram", "Type a command"),
             ("Telegram Bot API", "Receives your message", "and passes it on"),
             ("T.A.R.M.S. core", "Checks who is asking", "and routes the command"),
             ("Android device", "Runs the command", "and reports back")]
    flash = [[5.3], [0.9], [1.7], [2.5]]
    icons = [_ic_chat(), _ic_bot(), _ic_core(), _ic_phone()]
    for i, (ttl, l1, l2) in enumerate(nodes):
        x = NX[i]
        fv, fk = pulse_track(flash[i], 0.7, C, hi=1.0, lo=0.4)
        b.append(f'<g><rect x="{n(x)}" y="{NY}" width="{NW}" height="{NH}" rx="18" fill="{PANEL}" fill-opacity=".92"/>'
                 f'<rect x="{n(x)}" y="{NY}" width="{NW}" height="{NH}" rx="18" stroke="url(#ag)" stroke-width="2" stroke-opacity=".4">'
                 f'{animate("stroke-opacity", fv, C, kt=fk)}</rect>'
                 f'<g transform="translate({n(x + 24)} {NY + 22})" stroke="{CYAN}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" fill="none">{icons[i]}</g>'
                 + text(x + 24, NY + 100, ttl, 18, FROST, "sans", 700)
                 + text(x + 24, NY + 123, l1, 13.5, MIST, "sans", 400)
                 + text(x + 24, NY + 141, l2, 13.5, MIST, "sans", 400) + '</g>')

    # labels + legend
    b.append(text(600, NY + NH + 88, "The result comes back to the same chat", 15, "#B9CCE6", "sans", 400, anchor="middle"))
    ly = NY + NH + 140
    b.append(f'<circle cx="486" cy="{ly - 5}" r="5" fill="{BLUE}"/>' + text(500, ly, "Your command", 14, MIST, "sans", 400)
             + f'<circle cx="650" cy="{ly - 5}" r="5" fill="{GREEN}"/>' + text(664, ly, "The result", 14, MIST, "sans", 400))
    return doc(W, H, "".join(b), "".join(d), "How T.A.R.M.S. works",
               "Flow diagram: operator in Telegram, Telegram Bot API, T.A.R.M.S. core, Android device, and the result returning to the chat.")


def _ic_chat():
    dots = "".join(f'<circle cx="{14 + i * 8}" cy="17" r="1.9" fill="{CYAN}" stroke="none">'
                   f'{animate("opacity", [0.25, 1, 0.25], 1.5, begin=i * 0.25)}</circle>' for i in range(3))
    return f'<path d="M6,6H34a4,4 0 0 1 4,4V24a4,4 0 0 1 -4,4H18L10,35V28H6a4,4 0 0 1 -4,-4V10a4,4 0 0 1 4,-4Z" transform="translate(2 1)"/>' + f'<g transform="translate(2 1)">{dots}</g>'


def _ic_bot():
    return (f'<rect x="6" y="14" width="32" height="24" rx="8"/><path d="M22,14V7"/>'
            f'<circle cx="22" cy="5" r="2.6" fill="{CYAN}" stroke="none">{animate("opacity", [1, .3, 1], 1.6)}</circle>'
            f'<circle cx="15" cy="26" r="2.6" fill="{CYAN}" stroke="none">{animate("r", [2.6, 2.6, .4, 2.6, 2.6], 4, kt=[0, .8, .86, .92, 1])}</circle>'
            f'<circle cx="29" cy="26" r="2.6" fill="{CYAN}" stroke="none">{animate("r", [2.6, 2.6, .4, 2.6, 2.6], 4, kt=[0, .8, .86, .92, 1])}</circle>')


def _ic_core():
    hp, _ = hexagon(22, 22, 19)
    return (f'<path d="{hp}">{animate("stroke-opacity", [1, .5, 1], 2.4)}</path><path d="M14,16H30M22,16V30"/>'
            f'<circle cx="22" cy="22" r="19" stroke-width="1" stroke-opacity=".4" stroke-dasharray="2 6">{spin(22, 22, 12)}</circle>')


def _ic_phone():
    return (f'<rect x="11" y="3" width="22" height="38" rx="6"/><path d="M19,36H25"/>'
            f'<path d="M17,14H27M17,20H25M17,26H23" stroke-width="2" stroke-opacity=".7"/>'
            f'<path d="M37,14Q41,22 37,30" stroke-width="2">{animate("stroke-opacity", [1, .15, 1], 1.8)}</path>'
            f'<path d="M41,10Q47,22 41,34" stroke-width="2">{animate("stroke-opacity", [.15, 1, .15], 1.8)}</path>')


# ------------------------------------------------------------------ features
def build_features():
    W, H = 1200, 516
    d = [lin("fg", 0, 0, 1200, 0, BRAND_STOPS), glow_filter("ff", 2.2)]
    feats = [("Control from Telegram", ["Send a command in chat and your", "Android device runs it."], _f_term),
             ("See device status", ["Check battery, network and last", "seen time whenever you need."], _f_pulse),
             ("Manage many devices", ["Use one bot for every phone you", "look after."], _f_fleet),
             ("Only you can use it", ["Commands from people you have", "not approved are ignored."], _f_shield),
             ("Get alerts in chat", ["Hear about low battery or offline", "devices right away."], _f_bell),
             ("No separate dashboard", ["Your Telegram chat is the control", "panel. Nothing else to open."], _f_chat)]
    b = []
    cw, chh, gx, gy, mx, my = 360, 214, 30, 28, 30, 30
    for i, (ttl, lines, icon) in enumerate(feats):
        col_, row_ = i % 3, i // 3
        x, y = mx + col_ * (cw + gx), my + row_ * (chh + gy)
        path = rrect(x, y, cw, chh, 18)
        accent = [BLUE, CYAN, GREEN][col_]
        d.append(rad(f"fc{i}", x + 40, y + 20, 260, [(0, accent, .16), (1, accent, 0)]))
        b.append(f'<path d="{path}" fill="{PANEL}" fill-opacity=".9"/><path d="{path}" fill="url(#fc{i})"/>'
                 f'<path d="{path}" stroke="{EDGE}" stroke-width="1.5"/>'
                 + comet_border(path, accent, 2.4, 0.13, 8, begin=-i * 1.4)
                 + f'<rect x="{x + 26}" y="{y + 26}" width="58" height="58" rx="15" fill="#0F2147" stroke="{accent}" stroke-opacity=".5" stroke-width="1.4"/>'
                 + f'<g transform="translate({x + 27} {y + 27})" stroke="{accent}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" fill="none" filter="url(#ff)">{icon(accent)}</g>'
                 + text(x + 26, y + 122, ttl, 20, FROST, "sans", 700)
                 + text(x + 26, y + 150, lines[0], 15, MIST, "sans", 400)
                 + text(x + 26, y + 172, lines[1], 15, MIST, "sans", 400))
    return doc(W, H, "".join(b), "".join(d), "T.A.R.M.S. features",
               "Six animated feature cards: control from Telegram, device status, many devices, restricted access, alerts, no dashboard.")


def _f_term(c):
    return (f'<path d="M15,20L25,29L15,38"/><path d="M30,39H43">{animate("opacity", [1, 0, 1], 1.1, calc="discrete", kt=[0, .5, 1])}</path>')


def _f_pulse(c):
    p_ = "M7,30H18L23,17L31,42L36,27H49"
    return (f'<path d="{p_}" stroke-opacity=".45"/>'
            f'<path d="{p_}" stroke="{WHITE}" pathLength="1" stroke-dasharray=".22 .78">{animate("stroke-dashoffset", [0, -1], 2.2)}</path>')


def _f_fleet(c):
    out = ""
    for i, (x, y, h) in enumerate([(8, 19, 22), (22, 12, 30), (36, 19, 22)]):
        out += (f'<rect x="{x}" y="{y}" width="13" height="{h}" rx="3.5"/>'
                f'<circle cx="{x + 6.5}" cy="{y + h - 5}" r="1.6" fill="{c}" stroke="none">{animate("opacity", [.2, 1, .2], 2.4, begin=i * 0.6)}</circle>')
    return out


def _f_shield(c):
    return (f'<path d="M28,8L44,14V28C44,38 36,45 28,48C20,45 12,38 12,28V14Z"/>'
            f'<path d="M21,28L26,33L35,23" pathLength="1" stroke-dasharray="1 2" stroke="{WHITE}">'
            f'{animate("stroke-dashoffset", [1, 0, 0, -1], 3.2, kt=[0, .3, .8, 1])}</path>')


def _f_bell(c):
    return (f'<g>{animate_t("rotate", ["0 28 12", "9 28 12", "-8 28 12", "5 28 12", "0 28 12", "0 28 12"], 3.4, kt=[0, .06, .13, .2, .27, 1])}'
            f'<path d="M16,37V27C16,19 21,14 28,14C35,14 40,19 40,27V37L44,41H12Z"/><path d="M24,45Q28,49 32,45"/></g>'
            f'<path d="M7,22Q4,28 7,34" stroke-width="2">{animate("stroke-opacity", [1, .1, 1], 1.7)}</path>'
            f'<path d="M49,22Q52,28 49,34" stroke-width="2">{animate("stroke-opacity", [1, .1, 1], 1.7)}</path>')


def _f_chat(c):
    dots = "".join(f'<circle cx="{20 + i * 8}" cy="27" r="2" fill="{c}" stroke="none">'
                   f'{animate_t("translate", ["0 0", "0 -4", "0 0"], 1.1, kt=[0, .4, 1], begin=i * 0.18)}</circle>' for i in range(3))
    return f'<path d="M12,13H44a5,5 0 0 1 5,5V35a5,5 0 0 1 -5,5H27L18,48V40H12a5,5 0 0 1 -5,-5V18a5,5 0 0 1 5,-5Z"/>{dots}'


# ------------------------------------------------------------------ telegram chat demo
def build_chat():
    W, H = 760, 700
    C = 22.0
    OUT0, OUT1 = 19.4, 20.2
    d = [lin("cg", 0, 0, 760, 0, BRAND_STOPS),
         lin("cu", 0, 0, 0, 1, [(0, "#34B6F5"), (1, "#1E84D8")], units="objectBoundingBox"),
         lin("cb", 0, 0, 120, 0, [(0, BLUE), (1, CYAN)]),
         rad("cbg", 380, 120, 520, [(0, "#10244D"), (1, "#080F1E")]),
         glow_filter("cf", 2.4)]

    def bpath(x, y, w, h, r=16, tail=None):
        rb = 5 if tail == "br" else r
        lb = 5 if tail == "bl" else r
        return (f"M{n(x + r)},{n(y)}H{n(x + w - r)}A{r},{r} 0 0 1 {n(x + w)},{n(y + r)}V{n(y + h - rb)}"
                f"A{rb},{rb} 0 0 1 {n(x + w - rb)},{n(y + h)}H{n(x + lb)}A{lb},{lb} 0 0 1 {n(x)},{n(y + h - lb)}"
                f"V{n(y + r)}A{r},{r} 0 0 1 {n(x + r)},{n(y)}Z")

    def rev(inner, t_in, dy=14):
        v = [0, 0, 1, 1, 0, 0]
        k = [0, t_in / C, (t_in + 0.45) / C, OUT0 / C, OUT1 / C, 1]
        ty = [f"0 {dy}", f"0 {dy}", "0 0", "0 0", "0 0", "0 0"]
        return (f'<g opacity="0">{inner}{animate("opacity", v, C, kt=k)}'
                f'{animate_t("translate", ty, C, kt=k, splines=EASE_OUT)}</g>')

    def typing(x, y, a, b_):
        dots = "".join(f'<circle cx="{x + 24 + i * 15}" cy="{y + 19}" r="4" fill="{MIST}">'
                       f'{animate_t("translate", ["0 0", "0 -5", "0 0"], 0.9, kt=[0, .4, 1], begin=i * 0.15)}</circle>' for i in range(3))
        v = [0, 0, 1, 1, 0, 0]
        k = [0, a / C, (a + .2) / C, (b_ - .05) / C, b_ / C, 1]
        return (f'<g opacity="0"><path d="{bpath(x, y, 78, 38, 16, "bl")}" fill="#13213F" stroke="#223A6B"/>{dots}'
                f'{animate("opacity", v, C, kt=k)}</g>')

    def user(x, y, w, label, t_in):
        inner = (f'<path d="{bpath(x, y, w, 42, 16, "br")}" fill="url(#cu)"/>'
                 + text(x + 16, y + 27, label, 16, "#FFFFFF", "mono", 500))
        return rev(inner, t_in)

    def botb(x, y, w, h, inner, t_in):
        return rev(f'<path d="{bpath(x, y, w, h, 16, "bl")}" fill="#13213F" stroke="#223A6B"/>{inner}', t_in)

    def battery(x, y, level, col):
        return (f'<rect x="{x}" y="{y}" width="28" height="13" rx="3.5" stroke="{MIST}" stroke-width="1.5"/>'
                f'<rect x="{x + 29.5}" y="{y + 4}" width="2.5" height="5" rx="1" fill="{MIST}"/>'
                f'<rect x="{x + 2.5}" y="{y + 2.5}" width="{n(23 * level)}" height="8" rx="2" fill="{col}"/>')

    b = []
    b.append(f'<rect x="1" y="1" width="758" height="698" rx="22" fill="url(#cbg)" stroke="{EDGE}" stroke-width="2"/>')
    b.append(f'<path d="M1,72V23A22,22 0 0 1 23,1H737A22,22 0 0 1 759,23V72Z" fill="#0E1B37"/>'
             f'<line x1="1" y1="72" x2="759" y2="72" stroke="{EDGE}" stroke-width="1.5"/>'
             f'<rect x="1" y="71" width="758" height="2" fill="url(#cg)" fill-opacity=".55"/>')
    hp, _ = hexagon(44, 36, 21)
    b.append(f'<g filter="url(#cf)"><path d="{hp}" fill="#06112A" stroke="url(#cg)" stroke-width="2.6" stroke-linejoin="round"/>'
             f'<path d="M37,30H51M44,30V43" stroke="{CYAN}" stroke-width="3" stroke-linecap="round"/></g>')
    b.append(text(80, 32, "T.A.R.M.S. bot", 17, FROST, "sans", 700))
    b.append(f'<circle cx="86" cy="51" r="3.6" fill="{GREEN}"/><circle cx="86" cy="51" r="3.6" stroke="{GREEN}" stroke-width="1.2">'
             f'{animate("r", [3.6, 9], 1.8)}{animate("stroke-opacity", [.9, 0], 1.8)}</circle>')
    b.append(text(98, 55, "online", 13, GREEN, "sans", 400))
    b.append("".join(f'<circle cx="722" cy="{28 + i * 8}" r="1.9" fill="{MIST}"/>' for i in range(3)))

    # 1 /devices
    b.append(user(618, 96, 118, "/devices", 0.7))
    # typing + list
    b.append(typing(24, 152, 1.5, 2.8))
    inner = text(20, 31, "3 devices online", 16, FROST, "sans", 700)
    for i, (nm, lv, pc, col) in enumerate([("Pixel-8", .87, "87%", GREEN), ("Galaxy-A54", .54, "54%", GREEN), ("Redmi-Note", .21, "21%", AMBER)]):
        yy = 66 + i * 32
        inner += f'<g transform="translate(20 {yy - 12})">{battery(0, 0, lv, col)}</g>'
        inner += text(64, yy, nm, 15, FROST, "sans", 500) + text(412, yy, pc, 14, MIST, "mono", 400, anchor="end")
    list_inner = f'<g transform="translate(24 152)">{inner}</g>'
    b.append(botb(24, 152, 432, 142, list_inner, 2.8))

    # 2 /status
    b.append(user(540, 316, 196, "/status Pixel-8", 6.2))
    b.append(typing(24, 372, 7.0, 8.3))
    st = (f'<g transform="translate(24 372)">' + text(20, 32, "Pixel-8", 16, FROST, "sans", 700)
          + f'<rect x="368" y="14" width="62" height="25" rx="12.5" fill="{GREEN}" fill-opacity=".14" stroke="{GREEN}" stroke-opacity=".6"/>'
          + text(399, 31, "online", 12.5, GREEN, "sans", 600, anchor="middle")
          + text(20, 72, "Battery", 14, MIST, "sans", 400)
          + f'<rect x="120" y="63" width="240" height="9" rx="4.5" fill="#1A2B50"/>'
          + f'<rect x="120" y="63" width="209" height="9" rx="4.5" fill="url(#cb)">{animate("width", [0, 0, 209, 209], C, kt=[0, 8.4 / C, 9.4 / C, 1])}</rect>'
          + text(372, 72, "87%", 14, FROST, "mono", 400)
          + text(20, 102, "Network", 14, MIST, "sans", 400) + text(120, 102, "Wi-Fi, strong signal", 14, FROST, "sans", 400)
          + text(20, 132, "Last seen", 14, MIST, "sans", 400) + text(120, 132, "just now", 14, FROST, "sans", 400) + '</g>')
    b.append(botb(24, 372, 450, 152, st, 8.3))

    # 3 /ring
    b.append(user(566, 548, 170, "/ring Pixel-8", 12.0))
    b.append(typing(24, 604, 12.8, 13.9))
    rg = (f'<g transform="translate(24 604)"><circle cx="28" cy="24" r="11" stroke="{GREEN}" stroke-width="2"/>'
          f'<path d="M23,24L27,28L34,20" stroke="{GREEN}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" pathLength="1" stroke-dasharray="1 2">'
          f'{animate("stroke-dashoffset", [1, 1, 0, 0], C, kt=[0, 14.0 / C, 14.5 / C, 1])}</path>'
          + text(52, 29, "Ringing Pixel-8 now", 15, FROST, "sans", 500)
          + f'<path d="M286,16Q292,24 286,32" stroke="{CYAN}" stroke-width="2" stroke-linecap="round">{animate("stroke-opacity", [1, .15, 1], 1.4)}</path>'
          + f'<path d="M296,11Q305,24 296,37" stroke="{CYAN}" stroke-width="2" stroke-linecap="round">{animate("stroke-opacity", [.15, 1, .15], 1.4)}</path></g>')
    b.append(botb(24, 604, 330, 48, rg, 13.9))
    return doc(W, H, "".join(b), "".join(d), "T.A.R.M.S. Telegram bot demo",
               "Animated chat: the operator sends /devices, /status and /ring to the T.A.R.M.S. bot and gets replies.")

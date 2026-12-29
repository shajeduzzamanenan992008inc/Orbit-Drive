"""Explainers: SMS stream demo, architecture, feature cards, app preview."""
from scommon import *


# ------------------------------------------------------------------ SMS stream demo
MSGS = [("Wallet", "Money received from 01\u2022\u2022\u2022\u2022\u2022842", "2,500.00", True),
        ("Telecom", "Weekend offer: 20% off recharge", None, False),
        ("Bank", "Payment confirmed. Ref 9F4\u2022\u2022\u2022\u2022", "1,200.00", True),
        ("Courier", "Your parcel is out for delivery", None, False),
        ("Wallet", "Money received from 01\u2022\u2022\u2022\u2022\u2022377", "850.00", True),
        ("Office", "Meeting moved to 4 PM, room 2", None, False),
        ("Bank", "Credit received. Ref 3B8\u2022\u2022\u2022\u2022", "4,300.00", True),
        ("Security", "482913 is your one-time code", None, False)]
CARDS = {0: ("2,500.00", "01\u2022\u2022\u2022\u2022\u2022842", "7K2\u2022\u2022\u2022\u2022\u2022"), 2: ("1,200.00", "Bank", "9F4\u2022\u2022\u2022\u2022\u2022"),
         4: ("850.00", "01\u2022\u2022\u2022\u2022\u2022377", "5Q1\u2022\u2022\u2022\u2022\u2022"), 6: ("4,300.00", "Bank", "3B8\u2022\u2022\u2022\u2022\u2022")}


def _env(col):
    return f'<g transform="translate(34 32)" stroke="{col}" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" fill="none"><path d="M-8,-5H8V5H-8Z"/><path d="M-8,-5L0,2L8,-5"/></g>'


def build_stream():
    W, H, C = 800, 480, 16.0
    LX, LW, VT, VB, SCAN, S, N, Y0 = 28, 400, 80, 456, 262, 78, 8, 301
    SPEED = N * S / C
    d = [lin("sg", 0, 0, W, 0, BRAND_STOPS), glow_filter("sf", 2.6), lin("pbg", 0, 0, 0, H, [(0, "#08202A"), (1, "#041217")]),
         lin("fT", 0, VT, 0, VT + 46, [(0, "#07171D"), (1, "#07171D", 0)]), lin("fB", 0, VB - 46, 0, VB, [(0, "#07171D", 0), (1, "#07171D")]),
         f'<clipPath id="lc"><rect x="{LX}" y="{VT}" width="{LW}" height="{VB - VT}" rx="14"/></clipPath>',
         lin("scG", LX, 0, LX + LW, 0, [(0, CYAN, 0), (.1, CYAN, .95), (.9, CYAN, .95), (1, CYAN, 0)]),
         lin("cdG", 0, 0, 312, 0, [(0, EMERALD), (1, GOLD)])]
    b = [f'<rect x="1" y="1" width="{W - 2}" height="{H - 2}" rx="26" fill="url(#pbg)" stroke="{EDGE}" stroke-width="2"/>',
         f'<path d="M1,56V27A26,26 0 0 1 27,1H{W - 27}A26,26 0 0 1 {W - 1},27V56Z" fill="#0A222B"/><line x1="1" y1="56" x2="{W - 1}" y2="56" stroke="{EDGE}" stroke-width="1.5"/>',
         f'<rect x="1" y="55" width="{W - 2}" height="2" fill="url(#sg)" fill-opacity=".55"/>']
    b.append(f'<g transform="translate(40 28)" stroke="{CYAN}" stroke-width="2" stroke-linecap="round" stroke-linejoin="round" fill="none"><path d="M-10,-7H10V7H-10Z"/><path d="M-10,-7L0,2L10,-7"/></g>')
    b.append(text(64, 34, "Inbox", 17, FROST, "sans", 700))
    b.append(f'<circle cx="640" cy="28" r="4.4" fill="{EMERALD}"/><circle cx="640" cy="28" r="4.4" stroke="{EMERALD}" stroke-width="1.4">{animate("r", [4.4, 12], 1.8)}{animate("stroke-opacity", [.9, 0], 1.8)}</circle>')
    b.append(text(654, 33, "Reader online", 13.5, EMERALD, "sans", 600))
    # scrolling list
    items = ""
    for i in range(-4, 12):
        m = i % N
        sender, snip, amt, pay = MSGS[m]
        y = Y0 + i * S - 32
        tp = (1 + 2 * i) % C
        col = GOLD if pay else CYAN
        fv, fk = pulse_track([tp - .3], .8, C, hi=.95, lo=0)
        g = (f'<g transform="translate({LX} {y})"><rect width="{LW}" height="64" rx="16" fill="#0B2430" stroke="{EDGE}" stroke-width="1.4"/>'
             f'<rect width="{LW}" height="64" rx="16" stroke="{col}" stroke-width="2" stroke-opacity="0">{animate("stroke-opacity", fv, C, kt=fk)}</rect>'
             f'<circle cx="34" cy="32" r="19" fill="#0E3340" stroke="{col}" stroke-opacity=".7" stroke-width="1.6"/>{_env(col)}'
             + text(68, 28, sender, 15, FROST, "sans", 700) + text(68, 49, snip, 12.5, MIST, "sans", 400))
        if pay:
            a, b2, c2, e2 = tp - .15, tp + .2, tp + 2.0, tp + 2.4
            g += (f'<g opacity="0"><rect x="286" y="19" width="94" height="26" rx="13" fill="{GOLD}" fill-opacity=".16" stroke="{GOLD}" stroke-opacity=".65"/>'
                  + text(333, 37, amt, 13, GOLD, "mono", 700, anchor="middle")
                  + f'{animate("opacity", [0, 0, 1, 1, 0, 0], C, kt=[0, a / C, b2 / C, c2 / C, e2 / C, 1])}</g>')
        else:
            a, b2, c2, e2 = tp - .1, tp + .2, tp + .8, min(tp + 1.0, C - .02)
            g += (f'<g opacity="0">' + text(333, 37, "skipped", 12.5, MIST, "sans", 400, anchor="middle")
                  + f'{animate("opacity", [0, 0, 1, 1, 0, 0], C, kt=[0, a / C, b2 / C, c2 / C, e2 / C, 1])}</g>')
        items += g + "</g>"
    b.append(f'<g clip-path="url(#lc)"><g>{items}{animate_t("translate", ["0 0", f"0 {-N * S}"], C)}</g>'
             f'<rect x="{LX}" y="{VT}" width="{LW}" height="46" fill="url(#fT)"/><rect x="{LX}" y="{VB - 46}" width="{LW}" height="46" fill="url(#fB)"/></g>')
    # scan line
    b.append(f'<rect x="{LX}" y="{SCAN - 14}" width="{LW}" height="28" fill="{CYAN}" fill-opacity=".10"/>'
             f'<rect x="{LX}" y="{SCAN - 1.5}" width="{LW}" height="3" fill="url(#scG)" filter="url(#sf)">{animate("opacity", [.7, 1, .7], 1.6)}</rect>'
             f'<path d="M{LX - 14},{SCAN - 7}L{LX - 4},{SCAN}L{LX - 14},{SCAN + 7}Z" fill="{CYAN}"/><path d="M{LX + LW + 14},{SCAN - 7}L{LX + LW + 4},{SCAN}L{LX + LW + 14},{SCAN + 7}Z" fill="{CYAN}"/>')
    # right column: slot + cards
    b.append(text(460, 96, "Detected payment", 13.5, MIST, "sans", 600))
    b.append(f'<rect x="460" y="110" width="312" height="250" rx="22" stroke="{EDGE}" stroke-width="1.6" stroke-dasharray="6 7"/>'
             + text(616, 238, "Payments appear here", 14, MIST, "sans", 400, anchor="middle"))
    for m, (amount, frm, ref) in CARDS.items():
        tp = (1 + 2 * m) % C
        a, e = tp + .3, tp + 2.7
        kt = [0, a / C, (a + .35) / C, (e - .3) / C, e / C, 1]
        cid = f"amt{m}"
        d.append(f'<clipPath id="{cid}"><rect x="28" y="70" width="0" height="50">{animate("width", [0, 0, 0, 230, 230, 0], C, kt=[0, a / C, (a + .15) / C, (a + .65) / C, e / C, 1])}</rect></clipPath>')
        card = (f'<rect width="312" height="250" rx="22" fill="#0A2A2F" stroke="url(#cdG)" stroke-width="2"/>'
                f'<circle cx="38" cy="38" r="17" stroke="{GOLD}" stroke-width="2.4"/><path d="M30,38L36,44L47,32" stroke="{GOLD}" stroke-width="2.8" stroke-linecap="round" stroke-linejoin="round"/>'
                + text(66, 44, "Payment detected", 16, FROST, "sans", 700) + text(28, 78, "Amount", 12.5, MIST, "sans", 400)
                + f'<g clip-path="url(#{cid})">' + text(28, 116, amount, 38, GOLD, "sans", 800) + '</g>'
                + text(28, 156, "From", 13, MIST, "sans", 400) + text(100, 156, frm, 14, FROST, "mono", 400)
                + text(28, 182, "Ref", 13, MIST, "sans", 400) + text(100, 182, ref, 14, FROST, "mono", 400)
                + f'<g transform="translate(36 222)" stroke="{EMERALD}" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" fill="none"><path d="M-5,-1V-5A5,5 0 0 1 5,-5V-1"/><rect x="-8" y="-1" width="16" height="12" rx="3"/></g>'
                + text(58, 227, "Encrypted and sent", 14, EMERALD, "sans", 600)
                + f'<rect x="28" y="238" width="256" height="5" rx="2.5" fill="#12363C"/>'
                + f'<rect x="28" y="238" width="0" height="5" rx="2.5" fill="url(#cdG)">{animate("width", [0, 0, 256, 256, 0, 0], C, kt=[0, (a + .6) / C, (a + 1.7) / C, e / C, (e + .01) / C, 1])}</rect>')
        b.append(f'<g transform="translate(460 110)"><g opacity="0">{card}{animate("opacity", [0, 0, 1, 1, 0, 0], C, kt=kt)}'
                 f'{animate_t("translate", ["26 0", "26 0", "0 0", "0 0", "0 0", "0 0"], C, kt=kt, splines=EASE_OUT)}</g></g>')
        b.append(f'<circle r="3.6" fill="{GOLD}" filter="url(#sf)" opacity="0">{motion(f"M{LX + LW + 18},{SCAN}H456", C, begin=tp + .1, kp=[0, 1, 1], kt=[0, .4 / C, 1])}'
                 f'{animate("opacity", [0, 1, 1, 0, 0], C, kt=[0, .01, .35 / C, .4 / C, 1], begin=tp + .1)}</circle>')
    return doc(W, H, "".join(b), "".join(d), "NEX-ORA SMS Reader in action",
               "Animated demo: SMS messages scroll through the inbox, payment messages are scanned and turned into encrypted payment records.")


# ------------------------------------------------------------------ architecture
def _i_sms():
    return '<path d="M6,8H38V28H20L12,36V28H6Z"/><path d="M13,15H31M13,21H25" stroke-width="2"/>'


def _i_reader():
    return (f'<rect x="12" y="4" width="20" height="36" rx="5"/><path d="M19,35H25"/><path d="M16,22H28" stroke="{EMERALD}">{animate_t("translate", ["0 -9", "0 9", "0 -9"], 2.4)}</path>')


def _i_admin():
    return (f'<rect x="4" y="7" width="36" height="25" rx="4"/><path d="M16,38H28M22,32V38"/>'
            f'<path d="M12,26V21M19,26V15M26,26V19M33,26V13" stroke="{GOLD}" stroke-width="2.2">{animate("stroke-opacity", [1, .35, 1], 2)}</path>')


def build_architecture():
    W, H, C = 1200, 370, 7.0
    d = [lin("ag", 0, 0, 1200, 0, BRAND_STOPS), glow_filter("af", 2.4), rad("abg", 600, 120, 700, [(0, "#0D3A47", .7), (1, "#030B0E", 0)])]
    NX, NW, NY, NH = [70, 480, 890], 240, 44, 150
    MY = NY + NH / 2
    BX = 805
    b = [f'<rect width="{W}" height="{H}" fill="url(#abg)"/>',
         f'<line x1="{BX}" y1="18" x2="{BX}" y2="{H - 56}" stroke="{MIST}" stroke-opacity=".45" stroke-width="1.6" stroke-dasharray="6 7"/>']
    # connectors
    def conn(x1, x2, col, lock=False):
        s = (f'<line x1="{x1}" y1="{MY}" x2="{x2 - 8}" y2="{MY}" stroke="{EDGE}" stroke-width="2"/>'
             f'<line x1="{x1}" y1="{MY}" x2="{x2 - 8}" y2="{MY}" stroke="{col}" stroke-width="2.4" stroke-dasharray="5 9" stroke-linecap="round">{animate("stroke-dashoffset", [0, -14], .7)}</line>'
             f'<path d="M{x2 - 16},{MY - 7}L{x2 - 5},{MY}L{x2 - 16},{MY + 7}" stroke="{col}" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/>')
        return s
    b.append(conn(NX[0] + NW, NX[1], CYAN) + conn(NX[1] + NW, NX[2], EMERALD))
    b.append(f'<circle cx="{BX}" cy="{MY}" r="22" fill="{PANEL}" stroke="{EMERALD}" stroke-width="2"/>'
             f'<g transform="translate({BX} {MY})" stroke="{EMERALD}" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round" fill="none"><path d="M-6,-1V-5A6,6 0 0 1 6,-5V-1"/><rect x="-9" y="-1" width="18" height="13" rx="3.2"/></g>'
             + text(BX, MY + 44, "End-to-end encrypted", 13.5, LAV, "sans", 400, anchor="middle"))
    xa, xb, yb = NX[2] + NW / 2, NX[1] + NW / 2, NY + NH
    key = f"M{xa},{yb}V{yb + 40}Q{xa},{yb + 58} {xa - 18},{yb + 58}H{xb + 18}Q{xb},{yb + 58} {xb},{yb + 40}V{yb + 10}"
    b.append(f'<path d="{key}" stroke="{EDGE}" stroke-width="2"/><path d="{key}" stroke="{GOLD}" stroke-width="2.4" stroke-dasharray="5 9" stroke-linecap="round">{animate("stroke-dashoffset", [0, -14], .7)}</path>'
             f'<path d="M{xb - 7},{yb + 20}L{xb},{yb + 8}L{xb + 7},{yb + 20}" stroke="{GOLD}" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/>'
             + text(BX, yb + 86, "Admin issues a reader key", 14.5, LAV, "sans", 400, anchor="middle"))

    def packet(path, start, move, c1, c2=None):
        c2 = c2 or c1
        return (f'<g opacity="0"><circle r="9" fill="{c1}" fill-opacity=".25"/><circle r="4.6" fill="{WHITE}" stroke="{c1}" stroke-width="2">{animate("stroke", [c1, c2], move, begin=start, repeat="indefinite") if False else ""}</circle>'
                f'{motion(path, C, begin=start, kp=[0, 1, 1], kt=[0, move / C, 1])}'
                f'{animate("opacity", [0, 1, 1, 0, 0], C, kt=[0, .02, max(move / C - .02, .03), move / C, 1], begin=start)}</g>')
    b.append(packet(f"M{NX[0] + NW},{MY}H{NX[1] - 6}", .2, .8, CYAN))
    b.append(packet(f"M{NX[1] + NW},{MY}H{NX[2] - 6}", 1.2, 1.4, EMERALD))
    b.append(packet(key, 3.6, 2.4, GOLD))
    nodes = [("SMS inbox", "Messages arrive", "on the phone", _i_sms, None), ("Reader app", "Reads SMS and finds", "payment details", _i_reader, "Reader repository"),
             ("Admin", "Receives results and", "issues reader keys", _i_admin, "Admin repository")]
    flash = [[0.0], [0.9, 6.0], [2.5]]
    for i, (ttl, l1, l2, ic, tag) in enumerate(nodes):
        x = NX[i]
        fv, fk = pulse_track(flash[i], .7, C, hi=1.0, lo=.4)
        b.append(f'<g><rect x="{x}" y="{NY}" width="{NW}" height="{NH}" rx="20" fill="{PANEL}" fill-opacity=".92"/>'
                 f'<rect x="{x}" y="{NY}" width="{NW}" height="{NH}" rx="20" stroke="url(#ag)" stroke-width="2" stroke-opacity=".4">{animate("stroke-opacity", fv, C, kt=fk)}</rect>'
                 f'<g transform="translate({x + 26} {NY + 22})" stroke="{CYAN}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" fill="none">{ic()}</g>'
                 + text(x + 26, NY + 98, ttl, 19, FROST, "sans", 700) + text(x + 26, NY + 120, l1, 14, MIST, "sans", 400) + text(x + 26, NY + 138, l2, 14, MIST, "sans", 400) + '</g>')
        if tag:
            b.append(f'<rect x="{x + 26}" y="{NY - 30}" width="{len(tag) * 7.2 + 24:.0f}" height="24" rx="12" fill="{PANEL}" stroke="{GOLD}" stroke-opacity=".6"/>'
                     + text(x + 38, NY - 13, tag, 12.5, GOLD, "sans", 600))
    b.append(text(BX, H - 30, "Separate repositories", 13, MIST, "sans", 400, anchor="middle"))
    return doc(W, H, "".join(b), "".join(d), "How NEX-ORA SMS Reader fits together",
               "Diagram: SMS inbox to Reader app, then an end-to-end encrypted link across the repository boundary to the Admin, which issues reader keys.")


# ------------------------------------------------------------------ features
def _f_sms(c):
    return (f'<path d="M10,12H46V36H26L16,45V36H10Z"/><path d="M16,24H40" stroke="{WHITE}" stroke-width="2">{animate_t("translate", ["0 -7", "0 7", "0 -7"], 2.6)}</path>')


def _f_pay(c):
    return (f'<circle cx="28" cy="28" r="17"/><path d="M19,28L26,35L38,21" stroke="{WHITE}" pathLength="1" stroke-dasharray="1 2">{animate("stroke-dashoffset", [1, 0, 0, -1], 3.2, kt=[0, .3, .8, 1])}</path>')


def _f_lock(c):
    return (f'<path d="M19,25V19A9,9 0 0 1 37,19V25"/><rect x="14" y="25" width="28" height="22" rx="6"/>'
            f'<circle cx="28" cy="35" r="3" fill="{c}" stroke="none">{animate("opacity", [1, .3, 1], 1.8)}</circle>')


def _f_key(c):
    return (f'<circle cx="19" cy="28" r="9"/><path d="M28,28H48M42,28V35M48,28V34">{animate("stroke-opacity", [1, .4, 1], 2.4)}</path>')


def _f_phone(c):
    return (f'<rect x="17" y="7" width="22" height="42" rx="6"/><path d="M25,43H31"/><path d="M45,18Q49,28 45,38" stroke-width="2">{animate("stroke-opacity", [1, .15, 1], 1.8)}</path>'
            f'<path d="M11,18Q7,28 11,38" stroke-width="2">{animate("stroke-opacity", [.15, 1, .15], 1.8)}</path>')


def _f_list(c):
    out = ""
    for i, y in enumerate((14, 26, 38)):
        out += (f'<rect x="10" y="{y - 4}" width="36" height="9" rx="4.5"/><circle cx="16" cy="{y}" r="1.8" fill="{c}" stroke="none">{animate("opacity", [.2, 1, .2], 2.4, begin=i * .6)}</circle>')
    return out


def build_features():
    W, H = 1200, 516
    d = [glow_filter("ff", 2.2)]
    feats = [("Reads SMS", ["Picks up new messages as", "they arrive on the phone."], _f_sms), ("Payment intelligence", ["Finds payment messages and", "pulls out the key details."], _f_pay),
             ("End-to-end encrypted", ["Data is protected before it", "leaves the phone."], _f_lock), ("Key-based access", ["Each reader connects with", "its own reader key."], _f_key),
             ("Separate Android app", ["A lightweight APK that runs", "on its own."], _f_phone), ("Clear results", ["See what was found in a", "simple, readable view."], _f_list)]
    b = []
    cw, chh, gx, gy, mx, my = 360, 214, 30, 28, 30, 30
    for i, (ttl, lines, icon) in enumerate(feats):
        col_, row_ = i % 3, i // 3
        x, y = mx + col_ * (cw + gx), my + row_ * (chh + gy)
        path = rrect(x, y, cw, chh, 18)
        accent = [CYAN, EMERALD, GOLD][col_]
        d.append(rad(f"fc{i}", x + 40, y + 20, 260, [(0, accent, .16), (1, accent, 0)]))
        b.append(f'<path d="{path}" fill="{PANEL}" fill-opacity=".9"/><path d="{path}" fill="url(#fc{i})"/><path d="{path}" stroke="{EDGE}" stroke-width="1.5"/>'
                 + comet_border(path, accent, 2.4, .13, 8, begin=-i * 1.4)
                 + f'<rect x="{x + 26}" y="{y + 26}" width="58" height="58" rx="15" fill="#0C2D37" stroke="{accent}" stroke-opacity=".55" stroke-width="1.4"/>'
                 + f'<g transform="translate({x + 27} {y + 27})" stroke="{accent}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" fill="none" filter="url(#ff)">{icon(accent)}</g>'
                 + text(x + 26, y + 122, ttl, 20, FROST, "sans", 700) + text(x + 26, y + 150, lines[0], 15, MIST, "sans", 400) + text(x + 26, y + 172, lines[1], 15, MIST, "sans", 400))
    return doc(W, H, "".join(b), "".join(d), "NEX-ORA SMS Reader features",
               "Six animated feature cards: reads SMS, payment intelligence, end-to-end encryption, key-based access, separate Android app, clear results.")


# ------------------------------------------------------------------ app preview (concept mock)
def build_app_preview():
    W, H, C = 360, 700, 10.0
    d = [lin("ag", 0, 0, 360, 0, BRAND_STOPS), lin("scr", 0, 0, 0, 640, [(0, "#0A2A33"), (1, "#041217")]), glow_filter("pf", 2.6),
         lin("aco", 0, 0, 1, 0, [(0, EMERALD), (1, GOLD)], units="objectBoundingBox"),
         f'<clipPath id="sc"><rect x="34" y="26" width="292" height="648" rx="34"/></clipPath>']
    b = [f'<rect x="20" y="10" width="320" height="680" rx="46" fill="#02080A" stroke="url(#ag)" stroke-width="4"/>',
         f'<rect x="34" y="26" width="292" height="648" rx="34" fill="url(#scr)"/><g clip-path="url(#sc)">']
    b.append(f'<rect x="150" y="38" width="60" height="16" rx="8" fill="#02080A"/>')
    # app bar
    b.append(f'<g transform="translate(62 94) scale(.07) translate(-256 -258)"><path d="M256,92L378,128V250C378,330 330,386 256,424C182,386 134,330 134,250V128Z" stroke="url(#ag)" stroke-width="30" stroke-linejoin="round"/></g>')
    b.append(text(84, 100, "NEX-ORA", 19, "url(#ag)", "sans", 800, ls=1))
    b.append(f'<circle cx="276" cy="94" r="4" fill="{EMERALD}"/><circle cx="276" cy="94" r="4" stroke="{EMERALD}" stroke-width="1.4">{animate("r", [4, 11], 1.8)}{animate("stroke-opacity", [.9, 0], 1.8)}</circle>')
    b.append(text(286, 99, "On", 13, EMERALD, "sans", 600))
    # listening ring
    for k in range(3):
        b.append(f'<circle cx="180" cy="224" r="40" stroke="{CYAN}" stroke-width="2" opacity="0">{animate("r", [40, 104], 3.6, begin=-k * 1.2)}{animate("opacity", [.6, 0], 3.6, begin=-k * 1.2)}</circle>')
    b.append(f'<circle cx="180" cy="224" r="48" fill="#0C3340" stroke="url(#ag)" stroke-width="3" filter="url(#pf)"/>'
             f'<g transform="translate(180 224)" stroke="{CYAN}" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round" fill="none"><path d="M-17,-13H17V9H-2L-11,18V9H-17Z"/>'
             f'<path d="M-9,-5H9" stroke="{WHITE}">{animate_t("translate", ["0 -3", "0 5", "0 -3"], 2.4)}</path></g>')
    b.append(text(180, 316, "Listening for SMS", 15, FROST, "sans", 600, anchor="middle"))
    # stat cards
    for x, lab, val, col in ((52, "SMS read", "128", CYAN), (188, "Payments", "14", GOLD)):
        b.append(f'<rect x="{x}" y="342" width="120" height="64" rx="16" fill="{PANEL}" stroke="{EDGE}" stroke-width="1.4"/>' + text(x + 16, 366, lab, 12.5, MIST, "sans", 400) + text(x + 16, 394, val, 26, col, "sans", 800))
    b.append(text(52, 440, "Recent payments", 14, LAV, "sans", 600))
    rows = [("Received", "01\u2022\u2022\u2022\u2022\u2022842", "2,500.00"), ("Confirmed", "Bank", "1,200.00"), ("Received", "01\u2022\u2022\u2022\u2022\u2022377", "850.00")]
    for i, (t1, t2, amt) in enumerate(rows):
        y = 448 + i * 60
        t = 1.0 + i * .7
        kt = [0, t / C, (t + .5) / C, 8.6 / C, 9.2 / C, 1]
        g = (f'<rect x="52" y="{y}" width="256" height="52" rx="16" fill="#0B2A33" stroke="{EDGE}" stroke-width="1.2"/>'
             f'<circle cx="82" cy="{y + 26}" r="14" stroke="{GOLD}" stroke-width="1.8"/><path d="M75,{y + 26}L80,{y + 31}L89,{y + 21}" stroke="{GOLD}" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"/>'
             + text(108, y + 23, t1, 13.5, FROST, "sans", 700) + text(108, y + 41, t2, 12, MIST, "mono", 400) + text(296, y + 31, amt, 13.5, GOLD, "mono", 700, anchor="end"))
        b.append(f'<g opacity="0">{g}{animate("opacity", [0, 0, 1, 1, 0, 0], C, kt=kt)}{animate_t("translate", ["0 16", "0 16", "0 0", "0 0", "0 0", "0 0"], C, kt=kt, splines=EASE_OUT)}</g>')
    b.append(f'<rect x="52" y="652" width="256" height="0" fill="none"/>')
    b.append('</g>')
    b.append(f'<g transform="translate(112 652)"><rect x="0" y="-14" width="136" height="28" rx="14" fill="{PANEL}" stroke="{EMERALD}" stroke-opacity=".6"/>'
             f'<g transform="translate(20 0)" stroke="{EMERALD}" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" fill="none"><path d="M-4,-1V-4A4,4 0 0 1 4,-4V-1"/><rect x="-6" y="-1" width="12" height="9" rx="2.4"/></g>'
             + text(34, 4.5, "End-to-end encrypted", 0, EMERALD) .replace('font-size="0"', 'font-size="10.5"') + '</g>')
    return doc(W, H, "".join(b), "".join(d), "NEX-ORA SMS Reader app preview",
               "Concept mock of the Android app: listening status, counters and recent detected payments sliding in.")

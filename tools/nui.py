"""Explainers: architecture flow, feature cards, boot-log terminal."""
from ncommon import *


# ------------------------------------------------------------------ architecture
def _i_in():
    return f'<path d="M4,22H26M19,15L26,22L19,29"/><path d="M32,8H38V36H32">{animate("stroke-opacity", [1, .3, 1], 1.6)}</path>'


def _i_eye():
    return (f'<path d="M3,22Q22,5 41,22Q22,39 3,22Z"/><circle cx="22" cy="22" r="5.5" fill="{CYAN}" stroke="none">'
            f'{animate("r", [5.5, 5.5, 1, 5.5, 5.5], 4.5, kt=[0, .82, .88, .94, 1])}</circle>')


def _i_brain():
    return ('<path d="M21,8C9,8 6,21 10,31C13,37 18,36 21,34Z"/><path d="M23,8C35,8 38,21 34,31C31,37 26,36 23,34Z"/>'
            f'<circle cx="15" cy="20" r="2" fill="{CYAN}" stroke="none">{animate("opacity", [.2, 1, .2], 1.8)}</circle>'
            f'<circle cx="29" cy="20" r="2" fill="{CYAN}" stroke="none">{animate("opacity", [1, .2, 1], 1.8)}</circle>')


def _i_core():
    hp, _ = hexagon(22, 22, 19)
    return (f'<path d="{hp}">{animate("stroke-opacity", [1, .5, 1], 2.4)}</path>'
            f'<circle cx="22" cy="22" r="6" fill="{CYAN}" stroke="none">{animate("r", [5, 8, 5], 2.2)}</circle>'
            f'<circle cx="22" cy="22" r="19" stroke-width="1" stroke-opacity=".4" stroke-dasharray="2 6">{spin(22, 22, 12)}</circle>')


def _i_out():
    return f'<path d="M12,8H6V36H12"/><path d="M16,22H38M31,15L38,22L31,29">{animate("stroke-opacity", [1, .3, 1], 1.6)}</path>'


def build_architecture():
    W, H, C = 1200, 350, 7.0
    d = [lin("ag", 0, 0, 1200, 0, BRAND_STOPS), glow_filter("af", 2.4), rad("abg", 600, 100, 700, [(0, "#1B0E52", .8), (1, "#05030D", 0)])]
    NX = [26 + i * 242 for i in range(5)]
    NW, NY, NH = 180, 38, 140
    MY = NY + NH / 2
    b = [f'<rect width="{W}" height="{H}" fill="url(#abg)"/>']
    for k in range(4):
        x1, x2 = NX[k] + NW, NX[k + 1]
        col = grad_color(BRAND_STOPS, (k + .5) / 4)
        b.append(f'<line x1="{x1}" y1="{MY}" x2="{x2 - 8}" y2="{MY}" stroke="{EDGE}" stroke-width="2"/>'
                 f'<line x1="{x1}" y1="{MY}" x2="{x2 - 8}" y2="{MY}" stroke="{col}" stroke-width="2.4" stroke-dasharray="5 9" stroke-linecap="round">{animate("stroke-dashoffset", [0, -14], .7)}</line>'
                 f'<path d="M{x2 - 16},{MY - 7}L{x2 - 5},{MY}L{x2 - 16},{MY + 7}" stroke="{col}" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/>')
    xa, xb = NX[4] + NW / 2, NX[2] + NW / 2
    yb = NY + NH
    loop = f"M{xa},{yb}V{yb + 40}Q{xa},{yb + 58} {xa - 18},{yb + 58}H{xb + 18}Q{xb},{yb + 58} {xb},{yb + 40}V{yb + 10}"
    b.append(f'<path d="{loop}" stroke="{EDGE}" stroke-width="2"/>'
             f'<path d="{loop}" stroke="{GOLD}" stroke-width="2.4" stroke-dasharray="5 9" stroke-linecap="round">{animate("stroke-dashoffset", [0, -14], .7)}</path>'
             f'<path d="M{xb - 7},{yb + 20}L{xb},{yb + 8}L{xb + 7},{yb + 20}" stroke="{GOLD}" stroke-width="2.6" stroke-linecap="round" stroke-linejoin="round"/>')

    def packet(path, start, move, col):
        return (f'<g opacity="0"><circle r="9" fill="{col}" fill-opacity=".25"/><circle r="4.6" fill="{WHITE}" stroke="{col}" stroke-width="2"/>'
                f'{motion(path, C, begin=start, kp=[0, 1, 1], kt=[0, move / C, 1])}'
                f'{animate("opacity", [0, 1, 1, 0, 0], C, kt=[0, .02, max(move / C - .02, .03), move / C, 1], begin=start)}</g>')
    for k in range(4):
        b.append(packet(f"M{NX[k] + NW},{MY}H{NX[k + 1] - 6}", .2 + .7 * k, .7, grad_color(BRAND_STOPS, (k + .5) / 4)))
    b.append(packet(loop, 4.2, 2.2, GOLD))
    nodes = [("Input", "Data and events", "come in here", _i_in), ("Perception", "Cleans and reads", "what arrived", _i_eye),
             ("AI brain", "Reasons and picks", "the next step", _i_brain), ("AI core", "Runs the decision", "and keeps state", _i_core),
             ("Output", "Sends results and", "actions back out", _i_out)]
    flash = [[0.0], [0.8], [1.5], [2.2], [2.9]]
    flash[2].append(6.2)
    for i, (ttl, l1, l2, ic) in enumerate(nodes):
        x = NX[i]
        fv, fk = pulse_track(flash[i], .7, C, hi=1.0, lo=.4)
        b.append(f'<g><rect x="{x}" y="{NY}" width="{NW}" height="{NH}" rx="18" fill="{PANEL}" fill-opacity=".92"/>'
                 f'<rect x="{x}" y="{NY}" width="{NW}" height="{NH}" rx="18" stroke="url(#ag)" stroke-width="2" stroke-opacity=".4">{animate("stroke-opacity", fv, C, kt=fk)}</rect>'
                 f'<g transform="translate({x + 22} {NY + 18})" stroke="{CYAN}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" fill="none">{ic()}</g>'
                 + text(x + 22, NY + 90, ttl, 18, FROST, "sans", 700) + text(x + 22, NY + 112, l1, 13.5, MIST, "sans", 400)
                 + text(x + 22, NY + 129, l2, 13.5, MIST, "sans", 400) + '</g>')
    b.append(text(843, yb + 86, "Learns from every result", 15, LAV, "sans", 400, anchor="middle"))
    ly = yb + 138
    b.append(f'<circle cx="470" cy="{ly - 5}" r="5" fill="{CYAN}"/>' + text(484, ly, "Forward flow", 14, MIST, "sans", 400)
             + f'<circle cx="640" cy="{ly - 5}" r="5" fill="{GOLD}"/>' + text(654, ly, "Learning loop", 14, MIST, "sans", 400))
    return doc(W, H, "".join(b), "".join(d), "How OMEGA NEXUS PRIME thinks",
               "Flow diagram: input, perception, AI brain, AI core and output, with a learning loop from output back to the brain.")


# ------------------------------------------------------------------ features
def _f_core(c):
    return (f'<circle cx="28" cy="28" r="5" fill="{c}" stroke="none">{animate("r", [4, 7, 4], 2.2)}</circle><circle cx="28" cy="28" r="12"/>'
            f'<circle cx="28" cy="28" r="19" stroke-dasharray="3 6">{spin(28, 28, 10)}</circle>')


def _f_brain(c):
    return ('<path d="M27,10C14,10 10,24 15,35C18,42 24,41 27,38Z"/><path d="M29,10C42,10 46,24 41,35C38,42 32,41 29,38Z"/>'
            f'<path d="M20,22H24M32,22H36M20,30H25M31,30H36" stroke-width="2" stroke-opacity=".7">{animate("stroke-opacity", [1, .2, 1], 1.8)}</path>')


def _f_evolve(c):
    p_ = "M8,44H18V34H28V24H38V14H48"
    return (f'<path d="{p_}"/><circle r="3" fill="{WHITE}" stroke="none">{motion(p_, 3)}</circle>')


def _f_code(c):
    return (f'<path d="M20,12C14,12 16,22 12,28C16,34 14,44 20,44"/><path d="M36,12C42,12 40,22 44,28C40,34 42,44 36,44"/>'
            f'<circle cx="28" cy="28" r="2.6" fill="{c}" stroke="none">{animate("opacity", [1, .2, 1], 1.4)}</circle>')


def _f_blocks(c):
    return (f'<rect x="8" y="30" width="16" height="16" rx="3"/><rect x="28" y="30" width="16" height="16" rx="3"/><rect x="8" y="10" width="16" height="16" rx="3"/>'
            f'<rect x="28" y="10" width="16" height="16" rx="3" stroke-dasharray="3 4">{animate("stroke-opacity", [1, .2, 1], 2.4)}</rect>')


def _f_grow(c):
    return (f'<path d="M28,46V26M28,26L16,14M28,26L40,14"/><circle cx="28" cy="46" r="3.2" fill="{c}" stroke="none"/>'
            f'<circle cx="16" cy="14" r="3.2" fill="{VOID}">{animate("stroke-opacity", [.3, 1, .3], 2.4)}</circle>'
            f'<circle cx="40" cy="14" r="3.2" fill="{VOID}">{animate("stroke-opacity", [1, .3, 1], 2.4)}</circle>')


def build_features():
    W, H = 1200, 516
    d = [glow_filter("ff", 2.2)]
    feats = [("AI core", ["One central engine runs and", "coordinates every part."], _f_core),
             ("AI brain", ["Looks at what happened and", "decides what to do next."], _f_brain),
             ("Always evolving", ["Gets better with each cycle", "and adapts to change."], _f_evolve),
             ("Python-first", ["Plain Python you can read,", "run and extend."], _f_code),
             ("Modular parts", ["Add or swap a part without", "touching the rest."], _f_blocks),
             ("Built to grow", ["Clear structure and room", "for new features."], _f_grow)]
    b = []
    cw, chh, gx, gy, mx, my = 360, 214, 30, 28, 30, 30
    for i, (ttl, lines, icon) in enumerate(feats):
        col_, row_ = i % 3, i // 3
        x, y = mx + col_ * (cw + gx), my + row_ * (chh + gy)
        path = rrect(x, y, cw, chh, 18)
        accent = [CYAN, VIOLET, MAGENTA][col_]
        d.append(rad(f"fc{i}", x + 40, y + 20, 260, [(0, accent, .16), (1, accent, 0)]))
        b.append(f'<path d="{path}" fill="{PANEL}" fill-opacity=".9"/><path d="{path}" fill="url(#fc{i})"/><path d="{path}" stroke="{EDGE}" stroke-width="1.5"/>'
                 + comet_border(path, accent, 2.4, .13, 8, begin=-i * 1.4)
                 + f'<rect x="{x + 26}" y="{y + 26}" width="58" height="58" rx="15" fill="#160C3C" stroke="{accent}" stroke-opacity=".55" stroke-width="1.4"/>'
                 + f'<g transform="translate({x + 27} {y + 27})" stroke="{accent}" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" fill="none" filter="url(#ff)">{icon(accent)}</g>'
                 + text(x + 26, y + 122, ttl, 20, FROST, "sans", 700) + text(x + 26, y + 150, lines[0], 15, MIST, "sans", 400) + text(x + 26, y + 172, lines[1], 15, MIST, "sans", 400))
    return doc(W, H, "".join(b), "".join(d), "OMEGA NEXUS PRIME features",
               "Six animated feature cards: AI core, AI brain, always evolving, Python-first, modular parts, built to grow.")


# ------------------------------------------------------------------ boot-log terminal
def build_terminal():
    W, H, C = 860, 330, 13.0
    d = [lin("tg", 0, 0, W, 0, BRAND_STOPS), rad("tbg", 430, 60, 620, [(0, "#1B0E52"), (1, "#07031A")])]
    b = [f'<rect x="1" y="1" width="{W - 2}" height="{H - 2}" rx="18" fill="url(#tbg)" stroke="{EDGE}" stroke-width="2"/>',
         f'<path d="M1,52V19A18,18 0 0 1 19,1H{W - 19}A18,18 0 0 1 {W - 1},19V52Z" fill="#120A33"/><line x1="1" y1="52" x2="{W - 1}" y2="52" stroke="{EDGE}" stroke-width="1.5"/>',
         f'<rect x="1" y="51" width="{W - 2}" height="2" fill="url(#tg)" fill-opacity=".6"/>',
         f'<circle cx="30" cy="27" r="6" fill="{MAGENTA}"/><circle cx="52" cy="27" r="6" fill="{GOLD}"/><circle cx="74" cy="27" r="6" fill="{MINT}"/>',
         text(W / 2, 32, "omega-nexus-prime", 14, MIST, "mono", 400, anchor="middle")]
    lines = [("cmd", "python main.py", None), ("core", "booting AI core", "ok"), ("brain", "loading neural weights", "ok"),
             ("evolution", "generation 7", "ok"), ("nexus", "all systems online", None)]
    E0 = 11.4
    for i, (tag, msg, st) in enumerate(lines):
        y = 100 + i * 42
        t0 = 0.7 + i * 1.15
        clip = (f'<clipPath id="tl{i}"><rect x="0" y="{y - 24}" width="0" height="34">'
                f'{animate("width", [0, 0, W, W, 0, 0], C, kt=[0, t0 / C, (t0 + .6) / C, E0 / C, (E0 + .5) / C, 1])}</rect></clipPath>')
        d.append(clip)
        if tag == "cmd":
            row = text(30, y, "$", 18, GOLD, "mono", 700) + text(54, y, msg, 18, FROST, "mono", 400)
        else:
            cur = (f'<tspan fill="{CYAN}" dx="8">\u2588<animate attributeName="fill-opacity" values="1;0" dur=".9s" calcMode="discrete" repeatCount="indefinite"/></tspan>'
                   if tag == "nexus" else "")
            row = text(30, y, f"[{tag}]", 18, VIOLET if tag != "nexus" else GOLD, "mono", 700) + text(214, y, msg, 18, FROST, "mono", 400, inner=cur)
            if st:
                row += (f'<line x1="470" y1="{y - 5}" x2="770" y2="{y - 5}" stroke="{MIST}" stroke-opacity=".5" stroke-width="2" stroke-dasharray="1.5 7" stroke-linecap="round"/>'
                        + text(796, y, st, 18, MINT, "mono", 700))
        b.append(f'<g clip-path="url(#tl{i})">{row}</g>')
    return doc(W, H, "".join(b), "".join(d), "OMEGA NEXUS PRIME boot log",
               "Animated terminal boot log: the AI core, AI brain and evolution engine come online.")

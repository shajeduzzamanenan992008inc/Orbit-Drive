"""Android launcher icon set (static): adaptive layers, legacy icons, Play Store icon."""
from scommon import *
from semblem import SHIELD, BUBBLE


def _art(mode):
    """Shield + SMS bubble + coin + lock, drawn in the 512 emblem space; mode: 'color' or 'mono'"""
    if mode == "mono":
        sw = WHITE
        return (f'<path d="{SHIELD}" stroke="{sw}" stroke-width="22" stroke-linejoin="round"/>'
                f'<path d="{BUBBLE}" stroke="{sw}" stroke-width="18" stroke-linejoin="round"/>'
                f'<path d="M204,176H300M204,200H304" stroke="{sw}" stroke-width="14" stroke-linecap="round"/>'
                f'<circle cx="322" cy="272" r="38" stroke="{sw}" stroke-width="18"/>'
                f'<path d="M305,273L317,285L340,260" stroke="{sw}" stroke-width="14" stroke-linecap="round" stroke-linejoin="round"/>')
    return (f'<path d="{SHIELD}" fill="#06161C" stroke="url(#g)" stroke-width="20" stroke-linejoin="round"/>'
            f'<path d="{BUBBLE}" fill="#0B2C36" stroke="url(#g)" stroke-width="13" stroke-linejoin="round"/>'
            f'<path d="M204,176H300M204,224H272" stroke="{FROST}" stroke-opacity=".8" stroke-width="10" stroke-linecap="round"/>'
            f'<path d="M204,200H304" stroke="{GOLD}" stroke-width="12" stroke-linecap="round"/>'
            f'<circle cx="322" cy="272" r="38" fill="#2A1C05" stroke="url(#go)" stroke-width="12"/>'
            f'<path d="M305,273L317,285L340,260" stroke="{WHITE}" stroke-width="11" stroke-linecap="round" stroke-linejoin="round"/>'
            f'<g transform="translate(256 366)"><path d="M-9,-4V-12A9,9 0 0 1 9,-12V-4" stroke="url(#go)" stroke-width="7" stroke-linecap="round"/>'
            f'<rect x="-17" y="-4" width="34" height="27" rx="7" fill="#0B2C36" stroke="url(#go)" stroke-width="7"/><circle cy="8" r="3.6" fill="{GOLD}"/></g>')


def layer_svg(kind):
    defs = lin("g", 70, 70, 442, 442, BRAND_STOPS) + lin("go", 150, 100, 370, 430, GOLD_STOPS)
    if kind == "background":
        body = (f'<rect width="432" height="432" fill="url(#bg)"/><rect width="432" height="432" fill="url(#dt)"/>')
        defs = (rad("bg", 216, 150, 340, [(0, "#0D3A47"), (0.55, "#07202A"), (1, "#030A0D")])
                + f'<pattern id="dt" width="24" height="24" patternUnits="userSpaceOnUse"><circle cx="12" cy="12" r="1.2" fill="{CYAN}" fill-opacity=".28"/></pattern>')
    else:
        body = f'<g transform="translate(216 216) scale(.72) translate(-256 -258)" fill="none">{_art("mono" if kind == "monochrome" else "color")}</g>'
    return doc(432, 432, body, defs, f"NEX-ORA SMS Reader launcher {kind}", f"Android adaptive icon {kind} layer.")

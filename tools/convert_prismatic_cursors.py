#!/usr/bin/env python3
"""Deterministic, offline RIFF/ANI & CUR -> PNG Sprite Atlas + JSON Manifest converter.

Designed for Orbit-Drive's Prismatic AI Cursor System (DIM v3.2 - Prismatic theme).
Uses Python 3 standard library only (zero external image-library dependencies).
Does NOT redistribute proprietary assets: writes converted output strictly to the
caller-specified output directory (and optional local ZIP pack for user import via SAF).
"""

from __future__ import annotations

import argparse
import dataclasses
import hashlib
import io
import json
import math
import os
import re
import struct
import sys
import zipfile
import zlib
from pathlib import Path
from typing import Dict, List, Optional, Sequence, Tuple

PNG_SIGNATURE = b"\x89PNG\r\n\x1a\n"
JIFFY_TO_MS = 1000.0 / 60.0
AF_ICON = 0x01
AF_SEQUENCE = 0x02

# Exact Windows registry order from [Scheme.Reg] in [PREMIUM] [PR] (Installer).inf
INF_ROLE_ORDER: List[Tuple[str, str, str]] = [
    ("pointer", "NORMAL_SELECT", "Normal Select"),
    ("help", "HELP_SELECT", "Help Select"),
    ("work", "WORKING_IN_BACKGROUND", "Working In Background"),
    ("busy", "BUSY", "Busy"),
    ("cross", "PRECISION_SELECT", "Precision Select"),
    ("text", "TEXT_SELECT", "Text Select"),
    ("hand", "HANDWRITING", "Handwriting"),
    ("unavailiable", "UNAVAILABLE", "Unavailable"),  # INF spells this key 'unavailiable'
    ("vert", "VERTICAL_RESIZE", "Vertical Resize"),
    ("horz", "HORIZONTAL_RESIZE", "Horizontal Resize"),
    ("dgn1", "DIAGONAL_RESIZE_1", "Diagonal Resize 1"),
    ("dgn2", "DIAGONAL_RESIZE_2", "Diagonal Resize 2"),
    ("move", "MOVE", "Move"),
    ("alternate", "ALTERNATE_SELECT", "Alternate Select"),
    ("link", "LINK_SELECT", "Link Select"),
    ("pin", "LOCATION_SELECT", "Location Select"),
    ("person", "PERSON_SELECT", "Person Select"),
]

# Normalized display-name fragment -> CursorRole wire ID
NAME_TO_ROLE: List[Tuple[str, str]] = [
    ("Working In Background", "WORKING_IN_BACKGROUND"),
    ("Diagonal Resize 1", "DIAGONAL_RESIZE_1"),
    ("Diagonal Resize 2", "DIAGONAL_RESIZE_2"),
    ("Horizontal Resize", "HORIZONTAL_RESIZE"),
    ("Vertical Resize", "VERTICAL_RESIZE"),
    ("Precision Select", "PRECISION_SELECT"),
    ("Alternate Select", "ALTERNATE_SELECT"),
    ("Location Select", "LOCATION_SELECT"),
    ("Person Select", "PERSON_SELECT"),
    ("Normal Select", "NORMAL_SELECT"),
    ("Help Select", "HELP_SELECT"),
    ("Text Select", "TEXT_SELECT"),
    ("Link Select", "LINK_SELECT"),
    ("Handwriting", "HANDWRITING"),
    ("Unavailable", "UNAVAILABLE"),
    ("Busy", "BUSY"),
    ("Move", "MOVE"),
]


class CursorParseError(ValueError):
    """Raised when an ANI, CUR, or INF input is corrupt, truncated, or unsupported."""


@dataclasses.dataclass(frozen=True)
class DecodedImage:
    width: int
    height: int
    hotspot_x: int
    hotspot_y: int
    rgba: bytes  # length == width * height * 4, top-to-bottom RGBA8888
    source_format: str


@dataclasses.dataclass(frozen=True)
class ParsedCursor:
    kind: str  # "animated" or "static"
    frames: List[DecodedImage]
    sequence: List[int]
    durations_jiffies: List[int]
    durations_ms: List[int]
    info_name: str = ""
    info_artist: str = ""
    raw_n_frames: int = 0
    raw_n_steps: int = 0
    raw_flags: int = 0


def sha256_bytes(data: bytes) -> str:
    return hashlib.sha256(data).hexdigest()


def safe_slug(text: str) -> str:
    cleaned = re.sub(r"[^a-zA-Z0-9]+", "_", text.strip().lower()).strip("_")
    return cleaned or "cursor"


def _paeth(a: int, b: int, c: int) -> int:
    p = a + b - c
    pa = abs(p - a)
    pb = abs(p - b)
    pc = abs(p - c)
    if pa <= pb and pa <= pc:
        return a
    if pb <= pc:
        return b
    return c


def decode_png_rgba(data: bytes) -> Tuple[int, int, bytes]:
    """Minimal deterministic stdlib PNG decoder supporting 8-bit RGB/RGBA/Gray/Indexed."""
    if not data.startswith(PNG_SIGNATURE):
        raise CursorParseError("Invalid PNG signature in embedded cursor frame.")
    pos = 8
    width = height = bit_depth = color_type = interlace = 0
    palette: Optional[bytes] = None
    trns: Optional[bytes] = None
    idat_parts: List[bytes] = []
    seen_ihdr = False
    seen_iend = False

    while pos + 8 <= len(data):
        length = struct.unpack_from(">I", data, pos)[0]
        ctype = data[pos + 4 : pos + 8]
        pos += 8
        if pos + length + 4 > len(data):
            raise CursorParseError("Truncated PNG chunk in embedded cursor frame.")
        chunk = data[pos : pos + length]
        pos += length + 4  # skip CRC
        if ctype == b"IHDR":
            if length != 13:
                raise CursorParseError("Malformed PNG IHDR chunk.")
            width, height, bit_depth, color_type, compression, flt, interlace = struct.unpack(
                ">IIBBBBB", chunk
            )
            if compression != 0 or flt != 0:
                raise CursorParseError("Unsupported PNG compression/filter method.")
            if interlace != 0:
                raise CursorParseError("Interlaced PNG cursor frames are unsupported.")
            if width <= 0 or height <= 0 or width > 1024 or height > 1024:
                raise CursorParseError(f"Invalid PNG cursor dimensions: {width}x{height}")
            seen_ihdr = True
        elif ctype == b"PLTE":
            palette = chunk
        elif ctype == b"tRNS":
            trns = chunk
        elif ctype == b"IDAT":
            idat_parts.append(chunk)
        elif ctype == b"IEND":
            seen_iend = True
            break

    if not seen_ihdr or not seen_iend:
        raise CursorParseError("Incomplete PNG stream in embedded cursor frame.")
    if bit_depth != 8:
        raise CursorParseError(f"Unsupported PNG bit depth {bit_depth} (only 8-bit supported).")

    if color_type == 6:
        bpp = 4
    elif color_type == 2:
        bpp = 3
    elif color_type == 3:
        if palette is None:
            raise CursorParseError("Indexed PNG missing PLTE chunk.")
        bpp = 1
    elif color_type == 0:
        bpp = 1
    elif color_type == 4:
        bpp = 2
    else:
        raise CursorParseError(f"Unsupported PNG color type {color_type}.")

    raw = zlib.decompress(b"".join(idat_parts))
    stride = width * bpp
    expected = (stride + 1) * height
    if len(raw) != expected:
        raise CursorParseError(f"Decompressed PNG size mismatch: {len(raw)} != {expected}")

    recon = bytearray(stride * height)
    for y in range(height):
        f_type = raw[y * (stride + 1)]
        row_start = y * (stride + 1) + 1
        dst_start = y * stride
        prev_start = (y - 1) * stride
        for x in range(stride):
            v = raw[row_start + x]
            a = recon[dst_start + x - bpp] if x >= bpp else 0
            b = recon[prev_start + x] if y > 0 else 0
            c = recon[prev_start + x - bpp] if (y > 0 and x >= bpp) else 0
            if f_type == 0:
                out = v
            elif f_type == 1:
                out = (v + a) & 0xFF
            elif f_type == 2:
                out = (v + b) & 0xFF
            elif f_type == 3:
                out = (v + ((a + b) >> 1)) & 0xFF
            elif f_type == 4:
                out = (v + _paeth(a, b, c)) & 0xFF
            else:
                raise CursorParseError(f"Unsupported PNG scanline filter {f_type}.")
            recon[dst_start + x] = out

    if color_type == 6:
        return width, height, bytes(recon)

    rgba = bytearray(width * height * 4)
    for i in range(width * height):
        o = i * 4
        if color_type == 2:
            rgba[o] = recon[i * 3]
            rgba[o + 1] = recon[i * 3 + 1]
            rgba[o + 2] = recon[i * 3 + 2]
            rgba[o + 3] = 255
        elif color_type == 0:
            g = recon[i]
            rgba[o] = rgba[o + 1] = rgba[o + 2] = g
            rgba[o + 3] = 255
        elif color_type == 4:
            g = recon[i * 2]
            rgba[o] = rgba[o + 1] = rgba[o + 2] = g
            rgba[o + 3] = recon[i * 2 + 1]
        elif color_type == 3:
            idx = recon[i]
            assert palette is not None
            if idx * 3 + 3 > len(palette):
                raise CursorParseError("PNG palette index out of bounds.")
            rgba[o] = palette[idx * 3]
            rgba[o + 1] = palette[idx * 3 + 1]
            rgba[o + 2] = palette[idx * 3 + 2]
            rgba[o + 3] = trns[idx] if (trns is not None and idx < len(trns)) else 255
    return width, height, bytes(rgba)


def encode_png_rgba(width: int, height: int, rgba: bytes) -> bytes:
    """Deterministic RGBA8888 PNG encoder (filter=0, zlib level=9, zero metadata timestamps)."""
    if width <= 0 or height <= 0:
        raise ValueError(f"Invalid PNG output dimensions: {width}x{height}")
    stride = width * 4
    if len(rgba) != stride * height:
        raise ValueError(f"RGBA buffer length mismatch: {len(rgba)} != {stride * height}")

    def _chunk(ctype: bytes, payload: bytes) -> bytes:
        crc = zlib.crc32(ctype)
        crc = zlib.crc32(payload, crc) & 0xFFFFFFFF
        return struct.pack(">I", len(payload)) + ctype + payload + struct.pack(">I", crc)

    raw_rows = bytearray((stride + 1) * height)
    for y in range(height):
        raw_rows[y * (stride + 1)] = 0  # filter type None
        src = y * stride
        dst = y * (stride + 1) + 1
        raw_rows[dst : dst + stride] = rgba[src : src + stride]

    ihdr = struct.pack(">IIBBBBB", width, height, 8, 6, 0, 0, 0)
    idat = zlib.compress(bytes(raw_rows), level=9)
    return PNG_SIGNATURE + _chunk(b"IHDR", ihdr) + _chunk(b"IDAT", idat) + _chunk(b"IEND", b"")


def _decode_dib_rgba(payload: bytes, dir_w: int, dir_h: int) -> Tuple[int, int, bytes, str]:
    """Decode Windows CUR/ICO BITMAPINFOHEADER payload (1/4/8/24/32 bpp) into top-down RGBA8888."""
    if len(payload) < 40:
        raise CursorParseError(f"Truncated DIB header ({len(payload)} bytes).")
    bi_size, bi_w, bi_h, planes, bpp, compression, _img_sz, _xp, _yp, clr_used, _clr_imp = (
        struct.unpack_from("<IiiHHIIiiII", payload, 0)
    )
    if bi_size < 40 or bi_size > len(payload):
        raise CursorParseError(f"Invalid BITMAPINFOHEADER size: {bi_size}.")
    if planes != 1:
        raise CursorParseError(f"Unsupported BMP planes count: {planes}.")
    if compression != 0:
        raise CursorParseError(f"Unsupported BMP compression type: {compression}.")

    top_down = bi_h < 0
    width = bi_w if bi_w > 0 else dir_w
    # CUR/ICO stores XOR + AND height combined as 2 * actual height
    dib_h = abs(bi_h)
    if dib_h == 2 * dir_h and dir_h > 0:
        height = dir_h
    elif dib_h % 2 == 0 and dib_h > 0:
        height = dib_h // 2
    else:
        height = dir_h or dib_h

    if width <= 0 or height <= 0 or width > 1024 or height > 1024:
        raise CursorParseError(f"Invalid DIB cursor dimensions: {width}x{height}.")

    pos = bi_size
    palette: List[Tuple[int, int, int]] = []
    if bpp in (1, 4, 8):
        n_colors = clr_used if clr_used > 0 else (1 << bpp)
        if pos + n_colors * 4 > len(payload):
            raise CursorParseError("Truncated DIB color palette.")
        for i in range(n_colors):
            b, g, r, _ = struct.unpack_from("<BBBB", payload, pos + i * 4)
            palette.append((r, g, b))
        pos += n_colors * 4
    elif bpp not in (24, 32):
        raise CursorParseError(f"Unsupported DIB bit depth: {bpp}.")

    xor_row_bytes = ((width * bpp + 31) // 32) * 4
    xor_size = xor_row_bytes * height
    if pos + xor_size > len(payload):
        raise CursorParseError(
            f"Truncated DIB XOR pixel data ({len(payload) - pos} < {xor_size})."
        )
    xor_data = payload[pos : pos + xor_size]
    pos += xor_size

    and_row_bytes = ((width + 31) // 32) * 4
    and_size = and_row_bytes * height
    and_data = payload[pos : pos + and_size] if pos + and_size <= len(payload) else None

    rgba = bytearray(width * height * 4)
    has_nonzero_alpha = False
    if bpp == 32:
        for i in range(0, len(xor_data), 4):
            if xor_data[i + 3] != 0:
                has_nonzero_alpha = True
                break

    for y_out in range(height):
        src_y = y_out if top_down else (height - 1 - y_out)
        xor_row = xor_data[src_y * xor_row_bytes : (src_y + 1) * xor_row_bytes]
        and_row = (
            and_data[src_y * and_row_bytes : (src_y + 1) * and_row_bytes]
            if and_data is not None
            else None
        )
        for x in range(width):
            masked = False
            if and_row is not None:
                masked = bool((and_row[x >> 3] >> (7 - (x & 7))) & 1)
            if bpp == 32:
                b, g, r, a = xor_row[x * 4 : x * 4 + 4]
                if not has_nonzero_alpha:
                    a = 0 if masked else 255
            elif bpp == 24:
                b, g, r = xor_row[x * 3 : x * 3 + 3]
                a = 0 if masked else 255
            elif bpp == 8:
                r, g, b = palette[xor_row[x]]
                a = 0 if masked else 255
            elif bpp == 4:
                byte = xor_row[x >> 1]
                idx = (byte >> 4) if (x & 1) == 0 else (byte & 0x0F)
                r, g, b = palette[idx]
                a = 0 if masked else 255
            else:  # 1 bpp
                idx = (xor_row[x >> 3] >> (7 - (x & 7))) & 1
                r, g, b = palette[idx]
                a = 0 if masked else 255
            dst = (y_out * width + x) * 4
            rgba[dst] = r
            rgba[dst + 1] = g
            rgba[dst + 2] = b
            rgba[dst + 3] = a

    return width, height, bytes(rgba), f"BMP{bpp}"


def parse_cur_or_ico(data: bytes, require_cursor_type: bool = False) -> DecodedImage:
    """Parse a Windows CUR (type=2) or ICO (type=1) binary and decode the best image entry."""
    if len(data) < 6:
        raise CursorParseError("CUR/ICO file is too small for header.")
    reserved, res_type, count = struct.unpack_from("<HHH", data, 0)
    if reserved != 0 or res_type not in (1, 2) or count == 0:
        raise CursorParseError(
            f"Invalid CUR/ICO header: reserved={reserved}, type={res_type}, count={count}."
        )
    if require_cursor_type and res_type != 2:
        raise CursorParseError(f"Expected CUR resource type 2, got {res_type}.")
    if 6 + count * 16 > len(data):
        raise CursorParseError("Truncated CUR/ICO directory table.")

    best_entry: Optional[Tuple[int, int, int, int, int, int, int]] = None
    best_score = -1
    for i in range(count):
        raw_w, raw_h, colors, _rsv, field1, field2, size, offset = struct.unpack_from(
            "<BBBBHHII", data, 6 + i * 16
        )
        w = raw_w or 256
        h = raw_h or 256
        if offset + size > len(data) or size == 0:
            raise CursorParseError(f"CUR/ICO entry {i} points outside file bounds.")
        # For CUR, field1/field2 are hotspot X/Y; for ICO, planes/bpp.
        hx = field1 if res_type == 2 else 0
        hy = field2 if res_type == 2 else 0
        score = w * h * 1000 + size
        if score > best_score:
            best_score = score
            best_entry = (w, h, hx, hy, size, offset, colors)

    assert best_entry is not None
    w, h, hx, hy, size, offset, _colors = best_entry
    payload = data[offset : offset + size]
    if payload.startswith(PNG_SIGNATURE):
        dw, dh, rgba = decode_png_rgba(payload)
        fmt = "PNG"
    else:
        dw, dh, rgba, fmt = _decode_dib_rgba(payload, w, h)

    hx_clamped = max(0, min(dw - 1, hx))
    hy_clamped = max(0, min(dh - 1, hy))
    return DecodedImage(
        width=dw,
        height=dh,
        hotspot_x=hx_clamped,
        hotspot_y=hy_clamped,
        rgba=rgba,
        source_format=fmt,
    )


def _decode_info_text(raw: bytes) -> str:
    return raw.split(b"\x00", 1)[0].decode("ascii", errors="replace").strip()


def parse_ani(data: bytes) -> ParsedCursor:
    """Parse a Windows RIFF/ANI ('ACON') animated cursor preserving sequence, timing & hotspots."""
    if len(data) < 12 or data[:4] != b"RIFF" or data[8:12] != b"ACON":
        raise CursorParseError("Invalid RIFF/ACON header in ANI file.")
    riff_size = struct.unpack_from("<I", data, 4)[0]
    if riff_size + 8 > len(data):
        raise CursorParseError(
            f"Truncated ANI RIFF container (declared {riff_size + 8}, actual {len(data)})."
        )
    end = min(len(data), riff_size + 8)
    pos = 12

    anih: Optional[Tuple[int, ...]] = None
    rates: Optional[List[int]] = None
    seq: Optional[List[int]] = None
    frames: List[DecodedImage] = []
    info_name = ""
    info_artist = ""

    while pos + 8 <= end:
        cid = data[pos : pos + 4]
        sz = struct.unpack_from("<I", data, pos + 4)[0]
        pos += 8
        if pos + sz > end:
            raise CursorParseError(f"Truncated ANI chunk {cid!r} (size {sz}).")
        payload = data[pos : pos + sz]
        pos += sz + (sz & 1)

        if cid == b"anih":
            if len(payload) < 36:
                raise CursorParseError(f"Truncated anih header ({len(payload)} bytes).")
            anih = struct.unpack_from("<9I", payload, 0)
        elif cid == b"rate":
            if sz % 4 != 0:
                raise CursorParseError("Invalid ANI rate chunk length (not a multiple of 4).")
            rates = list(struct.unpack(f"<{sz // 4}I", payload))
        elif cid == b"seq ":
            if sz % 4 != 0:
                raise CursorParseError("Invalid ANI seq chunk length (not a multiple of 4).")
            seq = list(struct.unpack(f"<{sz // 4}I", payload))
        elif cid == b"LIST" and len(payload) >= 4:
            ltype = payload[:4]
            lp = 4
            if ltype == b"fram":
                while lp + 8 <= len(payload):
                    fcid = payload[lp : lp + 4]
                    fsz = struct.unpack_from("<I", payload, lp + 4)[0]
                    lp += 8
                    if lp + fsz > len(payload):
                        raise CursorParseError(f"Truncated ANI frame chunk {fcid!r}.")
                    fpayload = payload[lp : lp + fsz]
                    lp += fsz + (fsz & 1)
                    if fcid == b"icon":
                        frames.append(parse_cur_or_ico(fpayload, require_cursor_type=False))
            elif ltype == b"INFO":
                while lp + 8 <= len(payload):
                    icid = payload[lp : lp + 4]
                    isz = struct.unpack_from("<I", payload, lp + 4)[0]
                    lp += 8
                    if lp + isz > len(payload):
                        break
                    ipayload = payload[lp : lp + isz]
                    lp += isz + (isz & 1)
                    if icid == b"INAM":
                        info_name = _decode_info_text(ipayload)
                    elif icid == b"IART":
                        info_artist = _decode_info_text(ipayload)

    if anih is None:
        raise CursorParseError("ANI file is missing required 'anih' chunk.")
    _cb_size, n_frames, n_steps, _w, _h, _bpp, _planes, default_jiffies, flags = anih
    if not frames:
        raise CursorParseError("ANI file contains zero icon frames.")
    if default_jiffies <= 0:
        default_jiffies = 2

    if seq is not None and len(seq) > 0:
        for idx in seq:
            if idx < 0 or idx >= len(frames):
                raise CursorParseError(
                    f"ANI seq index {idx} out of range for {len(frames)} frames."
                )
        final_seq = seq
    else:
        final_seq = list(range(len(frames)))

    step_count = len(final_seq)
    if rates is not None and len(rates) > 0:
        final_jiffies = [
            rates[i] if i < len(rates) and rates[i] > 0 else default_jiffies
            for i in range(step_count)
        ]
    else:
        final_jiffies = [default_jiffies] * step_count

    final_ms = [max(16, int(round(j * JIFFY_TO_MS))) for j in final_jiffies]
    return ParsedCursor(
        kind="animated",
        frames=frames,
        sequence=final_seq,
        durations_jiffies=final_jiffies,
        durations_ms=final_ms,
        info_name=info_name,
        info_artist=info_artist,
        raw_n_frames=n_frames,
        raw_n_steps=n_steps,
        raw_flags=flags,
    )


def parse_inf_mapping(inf_path: Path) -> Tuple[str, str, Dict[str, str]]:
    """Parse Windows INF installer to extract theme credit, scheme name, and role->filename map."""
    text = inf_path.read_text(encoding="utf-8", errors="replace")
    credit = ""
    for line in text.splitlines():
        s = line.strip()
        if s.startswith(";"):
            credit = s.lstrip(";").strip()
            break

    section = ""
    strings: Dict[str, str] = {}
    for raw_line in text.splitlines():
        line = raw_line.strip()
        if not line or line.startswith(";"):
            continue
        if line.startswith("[") and line.endswith("]"):
            section = line[1:-1].strip().lower()
            continue
        if section == "strings" and "=" in line:
            key, val = line.split("=", 1)
            strings[key.strip().lower()] = val.strip().strip('"')

    if not strings:
        raise CursorParseError(f"INF missing [Strings] section: {inf_path}")
    scheme_name = strings.get("scheme_name", "DIM v3.2 - Prismatic")
    mapping: Dict[str, str] = {}
    for inf_key, role_id, _label in INF_ROLE_ORDER:
        filename = strings.get(inf_key.lower())
        if not filename:
            raise CursorParseError(f"INF missing role mapping for '{inf_key}' ({role_id}).")
        mapping[role_id] = filename
    return credit, scheme_name, mapping


def infer_role_from_filename(filename: str) -> str:
    for fragment, role_id in NAME_TO_ROLE:
        if fragment.lower() in filename.lower():
            return role_id
    raise CursorParseError(f"Could not infer cursor role from filename: {filename}")


def infer_variant_label(filename: str, is_static: bool) -> Tuple[str, str]:
    stem = Path(filename).stem
    label = "Default"
    if " - " in stem:
        label = stem.split(" - ", 1)[1].strip()
    if is_static:
        label = f"Static · {label}" if label != "Default" else "Static"
    variant_id = safe_slug(label)
    return variant_id, label


def build_sprite_atlas(frames: Sequence[DecodedImage], max_cols: int = 16) -> Tuple[bytes, int, int, int, int]:
    """Pack frames deterministically into an RGBA PNG grid atlas.

    Returns (png_bytes, frame_w, frame_h, cols, rows).
    """
    if not frames:
        raise CursorParseError("Cannot build atlas from empty frame list.")
    frame_w = max(f.width for f in frames)
    frame_h = max(f.height for f in frames)
    cols = min(len(frames), max(1, max_cols))
    rows = math.ceil(len(frames) / cols)
    atlas_w = cols * frame_w
    atlas_h = rows * frame_h
    atlas = bytearray(atlas_w * atlas_h * 4)

    for idx, frame in enumerate(frames):
        col = idx % cols
        row = idx // cols
        ox = col * frame_w
        oy = row * frame_h
        # Copy frame top-left aligned (hotspots remain exact pixel offsets in frame space).
        for fy in range(frame.height):
            src_start = fy * frame.width * 4
            dst_start = ((oy + fy) * atlas_w + ox) * 4
            row_len = frame.width * 4
            atlas[dst_start : dst_start + row_len] = frame.rgba[src_start : src_start + row_len]

    png_bytes = encode_png_rgba(atlas_w, atlas_h, bytes(atlas))
    return png_bytes, frame_w, frame_h, cols, rows


def convert_single_cursor(
    src_path: Path,
    role_id: str,
    group: str,
    variant_id: str,
    variant_label: str,
    atlas_dir: Path,
) -> Dict[str, object]:
    raw = src_path.read_bytes()
    src_sha = sha256_bytes(raw)
    suffix = src_path.suffix.lower()
    if suffix == ".ani":
        parsed = parse_ani(raw)
    elif suffix == ".cur":
        img = parse_cur_or_ico(raw, require_cursor_type=True)
        parsed = ParsedCursor(
            kind="static",
            frames=[img],
            sequence=[0],
            durations_jiffies=[0],
            durations_ms=[0],
            raw_n_frames=1,
            raw_n_steps=1,
            raw_flags=AF_ICON,
        )
    else:
        raise CursorParseError(f"Unsupported cursor extension '{suffix}': {src_path}")

    first = parsed.frames[0]
    for idx, f in enumerate(parsed.frames):
        if f.width != first.width or f.height != first.height:
            raise CursorParseError(
                f"Inconsistent frame dimensions in {src_path.name}: frame {idx} is {f.width}x{f.height}, expected {first.width}x{first.height}."
            )

    atlas_bytes, frame_w, frame_h, cols, rows = build_sprite_atlas(parsed.frames)
    asset_id = f"{group}_{role_id.lower()}_{variant_id}"
    atlas_rel = f"atlases/{asset_id}.png"
    atlas_path = atlas_dir / f"{asset_id}.png"
    atlas_path.write_bytes(atlas_bytes)
    atlas_sha = sha256_bytes(atlas_bytes)

    total_duration_ms = sum(parsed.durations_ms)
    return {
        "id": asset_id,
        "role": role_id,
        "group": group,
        "variantId": variant_id,
        "variantLabel": variant_label,
        "kind": parsed.kind,
        "sourceFile": src_path.name,
        "sourceFormat": first.source_format,
        "sourceSha256": src_sha,
        "atlasPath": atlas_rel,
        "atlasSha256": atlas_sha,
        "atlasBytes": len(atlas_bytes),
        "frameWidth": frame_w,
        "frameHeight": frame_h,
        "atlasColumns": cols,
        "atlasRows": rows,
        "uniqueFrameCount": len(parsed.frames),
        "stepCount": len(parsed.sequence),
        "sequence": parsed.sequence,
        "durationsJiffies": parsed.durations_jiffies,
        "durationsMs": parsed.durations_ms,
        "totalDurationMs": total_duration_ms,
        "hotspotX": first.hotspot_x,
        "hotspotY": first.hotspot_y,
        "hotspotNormX": round(first.hotspot_x / float(frame_w), 6),
        "hotspotNormY": round(first.hotspot_y / float(frame_h), 6),
        "perFrameHotspots": [
            {"x": f.hotspot_x, "y": f.hotspot_y} for f in parsed.frames
        ]
        if any((f.hotspot_x != first.hotspot_x or f.hotspot_y != first.hotspot_y) for f in parsed.frames)
        else [],
        "rawAnihFlags": parsed.raw_flags,
        "infoName": parsed.info_name,
        "infoArtist": parsed.info_artist,
    }


def write_deterministic_zip(output_dir: Path, zip_path: Path) -> str:
    zip_path.parent.mkdir(parents=True, exist_ok=True)
    files = sorted(
        p for p in output_dir.rglob("*") if p.is_file() and p.resolve() != zip_path.resolve()
    )
    with zipfile.ZipFile(zip_path, mode="w", compression=zipfile.ZIP_DEFLATED, compresslevel=9) as zf:
        for p in files:
            arcname = p.relative_to(output_dir).as_posix()
            info = zipfile.ZipInfo(filename=arcname, date_time=(1980, 1, 1, 0, 0, 0))
            info.compress_type = zipfile.ZIP_DEFLATED
            info.external_attr = 0o644 << 16
            zf.writestr(info, p.read_bytes())
    return sha256_bytes(zip_path.read_bytes())


def convert_prismatic_theme(
    source_dir: Path,
    output_dir: Path,
    zip_output: Optional[Path] = None,
) -> Dict[str, object]:
    if not source_dir.is_dir():
        raise CursorParseError(f"Source directory does not exist: {source_dir}")

    inf_files = sorted(source_dir.glob("*.inf"))
    if not inf_files:
        raise CursorParseError(f"No .inf installer file found in {source_dir}")
    inf_path = inf_files[0]
    credit, scheme_name, inf_mapping = parse_inf_mapping(inf_path)

    atlas_dir = output_dir / "atlases"
    atlas_dir.mkdir(parents=True, exist_ok=True)

    primary_entries: List[Dict[str, object]] = []
    seen_primary_files = set()
    for _inf_key, role_id, _label in INF_ROLE_ORDER:
        filename = inf_mapping[role_id]
        src_path = source_dir / filename
        if not src_path.is_file():
            raise CursorParseError(f"Primary cursor referenced by INF not found: {src_path}")
        seen_primary_files.add(filename)
        entry = convert_single_cursor(
            src_path=src_path,
            role_id=role_id,
            group="primary",
            variant_id="default",
            variant_label="Default",
            atlas_dir=atlas_dir,
        )
        primary_entries.append(entry)

    bonus_ani_entries: List[Dict[str, object]] = []
    bonus_dir = source_dir / "Bonus"
    if bonus_dir.is_dir():
        for src_path in sorted(p for p in bonus_dir.iterdir() if p.is_file() and p.suffix.lower() == ".ani"):
            role_id = infer_role_from_filename(src_path.name)
            variant_id, variant_label = infer_variant_label(src_path.name, is_static=False)
            bonus_ani_entries.append(
                convert_single_cursor(
                    src_path=src_path,
                    role_id=role_id,
                    group="bonus_ani",
                    variant_id=variant_id,
                    variant_label=variant_label,
                    atlas_dir=atlas_dir,
                )
            )

    bonus_static_entries: List[Dict[str, object]] = []
    statics_dir = bonus_dir / "Statics"
    if statics_dir.is_dir():
        for src_path in sorted(p for p in statics_dir.iterdir() if p.is_file() and p.suffix.lower() == ".cur"):
            role_id = infer_role_from_filename(src_path.name)
            variant_id, variant_label = infer_variant_label(src_path.name, is_static=True)
            bonus_static_entries.append(
                convert_single_cursor(
                    src_path=src_path,
                    role_id=role_id,
                    group="bonus_static",
                    variant_id=variant_id,
                    variant_label=variant_label,
                    atlas_dir=atlas_dir,
                )
            )

    # Verify no primary .ani was silently skipped
    for src_path in sorted(p for p in source_dir.iterdir() if p.is_file() and p.suffix.lower() == ".ani"):
        if src_path.name not in seen_primary_files:
            raise CursorParseError(f"Unmapped primary .ani file in {source_dir}: {src_path.name}")

    all_entries = primary_entries + bonus_ani_entries + bonus_static_entries
    manifest: Dict[str, object] = {
        "schemaVersion": 1,
        "themeId": "prismatic",
        "themeName": scheme_name,
        "credit": credit,
        "licenseNotice": (
            "Third-party Premium cursor pack (DIM v3.2 - Prismatic by TheBlueGuy07). "
            "No public redistribution license was bundled with the source files. "
            "Converted packs are for authorized local user import only."
        ),
        "redistributionApproved": False,
        "infFile": inf_path.name,
        "infSha256": sha256_bytes(inf_path.read_bytes()),
        "primaryRoleCount": len(primary_entries),
        "bonusAnimatedCount": len(bonus_ani_entries),
        "bonusStaticCount": len(bonus_static_entries),
        "totalAssetCount": len(all_entries),
        "totalAtlasBytes": sum(int(e["atlasBytes"]) for e in all_entries),
        "primaryRoles": [e["role"] for e in primary_entries],
        "assets": all_entries,
    }

    manifest_path = output_dir / "manifest.json"
    manifest_bytes = (json.dumps(manifest, indent=2, sort_keys=True) + "\n").encode("utf-8")
    manifest_path.write_bytes(manifest_bytes)
    manifest_sha = sha256_bytes(manifest_bytes)

    result = dict(manifest)
    result["manifestSha256"] = manifest_sha
    if zip_output is not None:
        zip_sha = write_deterministic_zip(output_dir, zip_output)
        result["zipPath"] = str(zip_output)
        result["zipSha256"] = zip_sha
    return result


def main(argv: Optional[Sequence[str]] = None) -> int:
    parser = argparse.ArgumentParser(description="Convert DIM v3.2 Prismatic ANI/CUR cursors to PNG atlases + JSON manifest.")
    parser.add_argument(
        "--input",
        type=Path,
        default=Path("Premium/Prismatic"),
        help="Path to extracted Premium/Prismatic directory.",
    )
    parser.add_argument(
        "--output",
        type=Path,
        default=Path("build/prismatic-cursor-pack"),
        help="Output directory for atlases/ and manifest.json.",
    )
    parser.add_argument(
        "--zip",
        type=Path,
        default=None,
        help="Optional deterministic ZIP pack output for local Android SAF import.",
    )
    args = parser.parse_args(argv)

    try:
        summary = convert_prismatic_theme(args.input, args.output, args.zip)
    except CursorParseError as exc:
        print(f"ERROR: {exc}", file=sys.stderr)
        return 2
    except Exception as exc:  # pragma: no cover - defensive CLI error reporting
        print(f"UNEXPECTED ERROR: {type(exc).__name__}: {exc}", file=sys.stderr)
        return 3

    print(
        f"OK: converted {summary['totalAssetCount']} cursor assets "
        f"({summary['primaryRoleCount']} primary, "
        f"{summary['bonusAnimatedCount']} bonus .ani, "
        f"{summary['bonusStaticCount']} bonus static .cur) | "
        f"atlasBytes={summary['totalAtlasBytes']} | "
        f"manifestSha256={summary['manifestSha256']}"
    )
    if "zipSha256" in summary:
        print(f"ZIP: {summary['zipPath']} | sha256={summary['zipSha256']}")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

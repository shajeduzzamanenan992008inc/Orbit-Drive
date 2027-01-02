#!/usr/bin/env python3
"""Automated unit & integration tests for tools/convert_prismatic_cursors.py."""

from __future__ import annotations

import hashlib
import json
import struct
import tempfile
import unittest
from pathlib import Path

import convert_prismatic_cursors as conv


def _build_dib32_cur(width: int, height: int, hx: int, hy: int, color_bgra: bytes) -> bytes:
    """Build a valid 32-bit BGRA CUR binary with exact hotspot and pixel data."""
    assert len(color_bgra) == 4
    xor = color_bgra * (width * height)
    and_row = ((width + 31) // 32) * 4
    and_mask = b"\x00" * (and_row * height)
    bih = struct.pack(
        "<IiiHHIIiiII",
        40,
        width,
        height * 2,
        1,
        32,
        0,
        len(xor) + len(and_mask),
        0,
        0,
        0,
        0,
    )
    payload = bih + xor + and_mask
    header = struct.pack("<HHH", 0, 2, 1)
    entry = struct.pack("<BBBBHHII", width & 0xFF, height & 0xFF, 0, 0, hx, hy, len(payload), 22)
    return header + entry + payload


def _build_png_cur(width: int, height: int, hx: int, hy: int, rgba: bytes) -> bytes:
    """Build a valid PNG-embedded CUR binary."""
    png = conv.encode_png_rgba(width, height, rgba)
    header = struct.pack("<HHH", 0, 2, 1)
    entry = struct.pack("<BBBBHHII", width & 0xFF, height & 0xFF, 0, 0, hx, hy, len(png), 22)
    return header + entry + png


def _riff_chunk(cid: bytes, payload: bytes) -> bytes:
    pad = b"\x00" if (len(payload) & 1) else b""
    return cid + struct.pack("<I", len(payload)) + payload + pad


def _build_ani(frames: list[bytes], seq: list[int], rates: list[int], default_rate: int = 2) -> bytes:
    flags = conv.AF_ICON | (conv.AF_SEQUENCE if seq else 0)
    anih = struct.pack(
        "<9I", 36, len(frames), len(seq) if seq else len(frames), 0, 0, 0, 1, default_rate, flags
    )
    fram_body = b"fram" + b"".join(_riff_chunk(b"icon", f) for f in frames)
    body = b"ACON" + _riff_chunk(b"anih", anih)
    if rates:
        body += _riff_chunk(b"rate", struct.pack(f"<{len(rates)}I", *rates))
    if seq:
        body += _riff_chunk(b"seq ", struct.pack(f"<{len(seq)}I", *seq))
    body += _riff_chunk(b"LIST", fram_body)
    return b"RIFF" + struct.pack("<I", len(body)) + body


class PrismaticConverterTest(unittest.TestCase):
    def test_bmp32_cur_preserves_hotspot_and_colors(self) -> None:
        raw = _build_dib32_cur(8, 8, hx=5, hy=3, color_bgra=bytes([255, 180, 40, 255]))
        img = conv.parse_cur_or_ico(raw, require_cursor_type=True)
        self.assertEqual(img.width, 8)
        self.assertEqual(img.height, 8)
        self.assertEqual((img.hotspot_x, img.hotspot_y), (5, 3))
        self.assertEqual(img.source_format, "BMP32")
        # BGRA -> RGBA
        self.assertEqual(tuple(img.rgba[:4]), (40, 180, 255, 255))

    def test_png_cur_preserves_hotspot_and_alpha(self) -> None:
        rgba = bytes([12, 240, 190, 128]) * (4 * 4)
        raw = _build_png_cur(4, 4, hx=2, hy=1, rgba=rgba)
        img = conv.parse_cur_or_ico(raw, require_cursor_type=True)
        self.assertEqual((img.width, img.height), (4, 4))
        self.assertEqual((img.hotspot_x, img.hotspot_y), (2, 1))
        self.assertEqual(img.source_format, "PNG")
        self.assertEqual(tuple(img.rgba[:4]), (12, 240, 190, 128))

    def test_ani_preserves_sequence_and_timing(self) -> None:
        f0 = _build_dib32_cur(4, 4, 1, 2, bytes([0, 0, 255, 255]))
        f1 = _build_dib32_cur(4, 4, 1, 2, bytes([255, 0, 0, 255]))
        raw = _build_ani([f0, f1], seq=[0, 1, 0], rates=[3, 6, 9], default_rate=2)
        parsed = conv.parse_ani(raw)
        self.assertEqual(parsed.kind, "animated")
        self.assertEqual(len(parsed.frames), 2)
        self.assertEqual(parsed.sequence, [0, 1, 0])
        self.assertEqual(parsed.durations_jiffies, [3, 6, 9])
        self.assertEqual(parsed.durations_ms, [50, 100, 150])
        self.assertEqual((parsed.frames[0].hotspot_x, parsed.frames[0].hotspot_y), (1, 2))

    def test_corrupt_and_truncated_inputs_fail_cleanly(self) -> None:
        with self.assertRaises(conv.CursorParseError):
            conv.parse_ani(b"NOT_A_RIFF_FILE")
        with self.assertRaises(conv.CursorParseError):
            conv.parse_cur_or_ico(b"\x00\x00\x02\x00")  # truncated header
        # Out-of-bounds seq index
        f0 = _build_dib32_cur(2, 2, 0, 0, bytes([255, 255, 255, 255]))
        bad_seq = _build_ani([f0], seq=[0, 5], rates=[2, 2])
        with self.assertRaises(conv.CursorParseError):
            conv.parse_ani(bad_seq)

    def test_real_prismatic_theme_full_inventory_and_determinism(self) -> None:
        src = Path("Premium/Prismatic")
        if not src.is_dir():
            self.skipTest("Premium/Prismatic directory not present")
        with tempfile.TemporaryDirectory() as d1, tempfile.TemporaryDirectory() as d2:
            out1, out2 = Path(d1) / "pack", Path(d2) / "pack"
            zip1, zip2 = Path(d1) / "pack.zip", Path(d2) / "pack.zip"
            res1 = conv.convert_prismatic_theme(src, out1, zip1)
            res2 = conv.convert_prismatic_theme(src, out2, zip2)

            self.assertEqual(res1["primaryRoleCount"], 17)
            self.assertEqual(res1["bonusAnimatedCount"], 13)
            self.assertEqual(res1["bonusStaticCount"], 16)
            self.assertEqual(res1["totalAssetCount"], 46)
            self.assertFalse(res1["redistributionApproved"])
            self.assertEqual(res1["manifestSha256"], res2["manifestSha256"])
            self.assertEqual(res1["zipSha256"], res2["zipSha256"])

            manifest = json.loads((out1 / "manifest.json").read_text(encoding="utf-8"))
            self.assertEqual(len(manifest["primaryRoles"]), 17)
            # Normal Select has seq chunk (98 unique frames, 99 steps)
            normal = next(
                a for a in manifest["assets"] if a["group"] == "primary" and a["role"] == "NORMAL_SELECT"
            )
            self.assertEqual(normal["uniqueFrameCount"], 98)
            self.assertEqual(normal["stepCount"], 99)
            self.assertEqual((normal["hotspotX"], normal["hotspotY"]), (5, 3))
            # Verify atlas PNG decodes back cleanly and SHA-256 matches
            atlas_bytes = (out1 / normal["atlasPath"]).read_bytes()
            self.assertEqual(hashlib.sha256(atlas_bytes).hexdigest(), normal["atlasSha256"])
            aw, ah, _rgba = conv.decode_png_rgba(atlas_bytes)
            self.assertEqual(aw, normal["atlasColumns"] * normal["frameWidth"])
            self.assertEqual(ah, normal["atlasRows"] * normal["frameHeight"])


if __name__ == "__main__":
    unittest.main()

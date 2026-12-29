"""Record canonical asset hashes and basic image decoding checks."""
from __future__ import annotations

import argparse
import json
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from core.resources import asset_catalog, asset_path


def inspect_assets() -> dict:
    rows = asset_catalog(include_hash=True)
    errors = []
    for row in rows:
        path = asset_path(row["name"], required=True)
        try:
            if row["suffix"] == ".svg":
                ET.parse(path)
                row["check"] = "svg_xml_parsed"
            elif row["suffix"] in (".png", ".jpg", ".jpeg", ".ico", ".gif", ".webp"):
                try:
                    from PIL import Image
                except ImportError:
                    row["check"] = "image_decoder_unavailable"
                    continue
                with Image.open(path) as image:
                    image.verify()
                row["check"] = "image_verified"
            else:
                row["check"] = "cataloged"
        except (OSError, ValueError, ET.ParseError) as exc:
            row["check"] = "failed"
            errors.append({"name": row["name"], "error": str(exc)})
    return {"asset_count": len(rows), "errors": errors, "assets": rows,
            "limitations": ["File checks do not establish visual correctness or platform rendering."]}


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    result = inspect_assets()
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(f"Cataloged {result['asset_count']} assets, {len(result['errors'])} errors")
    if result["errors"]:
        raise SystemExit(1)


if __name__ == "__main__":
    main()

"""Validate local Markdown paths and anchors in Phase VI/VII reports."""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path
from urllib.parse import unquote, urlsplit

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "tools" / "phase_vi_evidence" / "documentation-validation.json"
LINK = re.compile(r"\[[^\]]*\]\(([^)]+)\)")
HEADING = re.compile(r"^\s{0,3}#{1,6}\s+(.+?)\s*#*\s*$", re.M)


def slug(value: str) -> str:
    value = re.sub(r"[`*_~]", "", value).lower().strip()
    value = re.sub(r"[^\w -]", "", value, flags=re.UNICODE)
    return re.sub(r"\s+", "-", value)


def main() -> int:
    docs = sorted((ROOT / "docs" / "reference").glob("phase-vi-*.md"))
    docs += sorted((ROOT / "docs" / "reference").glob("phase-vii-*.md"))
    rows = []
    for source in docs:
        text = source.read_text(encoding="utf-8")
        for match in LINK.finditer(text):
            target = match.group(1).split(maxsplit=1)[0].strip("<>")
            parsed = urlsplit(target)
            if parsed.scheme or parsed.netloc:
                continue
            raw = unquote(parsed.path)
            destination = (source.parent / raw).resolve() if raw else source
            exists = destination.is_file() or destination.is_dir()
            anchor = True
            if parsed.fragment:
                headings = {slug(item) for item in HEADING.findall(
                    destination.read_text(encoding="utf-8", errors="replace"))} if destination.is_file() else set()
                anchor = parsed.fragment in headings
            rows.append({"source": source.relative_to(ROOT).as_posix(),
                         "line": text.count("\n", 0, match.start()) + 1,
                         "target": target, "path_exists": exists, "anchor_valid": anchor})
    result = {"documents_checked": len(docs), "links_checked": len(rows),
              "missing_paths": [r for r in rows if not r["path_exists"]],
              "invalid_anchors": [r for r in rows if not r["anchor_valid"]],
              "links": rows}
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"documents_checked": len(docs), "links_checked": len(rows),
                      "missing_paths": len(result["missing_paths"]),
                      "invalid_anchors": len(result["invalid_anchors"])}))
    return 1 if result["missing_paths"] or result["invalid_anchors"] else 0


if __name__ == "__main__":
    raise SystemExit(main())

"""Validate local Markdown/HTML links in README.md without changing it."""
from __future__ import annotations

import json
import re
import time
from pathlib import Path
from urllib.parse import unquote, urlsplit

ROOT = Path(__file__).resolve().parents[1]
README = ROOT / "README.md"
OUT = ROOT / "tools" / "phase_v_evidence" / "readme_links.json"

MD_LINK = re.compile(r"\[[^\]]*\]\(([^)]+)\)")
REF_LINK = re.compile(r"^\s*\[[^\]]+\]:\s*<?([^\s>]+)", re.MULTILINE)
HTML_LINK = re.compile(r"\b(?:href|src)\s*=\s*['\"]([^'\"]+)['\"]", re.IGNORECASE)
HEADING = re.compile(r"^\s{0,3}#{1,6}\s+(.+?)\s*#*\s*$", re.MULTILINE)


def _slug(value: str) -> str:
    value = re.sub(r"[`*_~]", "", value).lower().strip()
    value = re.sub(r"[^\w -]", "", value, flags=re.UNICODE)
    return re.sub(r"\s+", "-", value)


def main() -> int:
    text = README.read_text(encoding="utf-8")
    links: list[dict] = []
    for pattern in (MD_LINK, REF_LINK, HTML_LINK):
        for match in pattern.finditer(text):
            target = match.group(1).strip()
            if pattern is MD_LINK:
                target = target.split(maxsplit=1)[0].strip("<>")
            parsed = urlsplit(target)
            if parsed.scheme or parsed.netloc:
                continue
            path_text = unquote(parsed.path)
            if not path_text:
                destination = README
            else:
                destination = (ROOT / path_text.lstrip("/\\")).resolve()
            exists = destination.is_file() or destination.is_dir()
            anchor_ok = True
            if parsed.fragment:
                heading_file = destination if destination.is_file() else README
                headings = {_slug(h) for h in HEADING.findall(
                    heading_file.read_text(encoding="utf-8", errors="replace"))} if heading_file.is_file() else set()
                anchor_ok = parsed.fragment in headings
            links.append({
                "line": text.count("\n", 0, match.start()) + 1,
                "target": target,
                "path_exists": exists,
                "anchor_valid": anchor_ok,
            })
    result = {
        "generated_at": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        "source": "README.md",
        "checked": len(links),
        "missing_paths": sum(not row["path_exists"] for row in links),
        "invalid_anchors": sum(not row["anchor_valid"] for row in links),
        "links": links,
    }
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(result, indent=2, ensure_ascii=False), encoding="utf-8")
    print(json.dumps({k: v for k, v in result.items() if k != "links"}, indent=2))
    return 1 if result["missing_paths"] or result["invalid_anchors"] else 0


if __name__ == "__main__":
    raise SystemExit(main())

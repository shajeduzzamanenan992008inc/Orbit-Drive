"""Inventory and validate project assets without modifying source resources."""
from __future__ import annotations

import hashlib
import json
import re
import sys
import time
import wave
import xml.etree.ElementTree as ET
from collections import defaultdict
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import unquote, urlsplit

ROOT = Path(__file__).resolve().parents[1]
OUT = ROOT / "tools" / "phase_v_evidence"
SKIP = {".git", ".venv", ".venv312", ".venv315", "node_modules", "__pycache__", "build", "dist"}
RESOURCE_EXTS = {
    ".png", ".jpg", ".jpeg", ".webp", ".gif", ".ico", ".icns", ".bmp",
    ".svg", ".html", ".htm", ".css", ".qss", ".json", ".js", ".mjs",
    ".wav", ".mp3", ".ogg", ".flac", ".ttf", ".otf", ".woff", ".woff2",
}
IMAGE_EXTS = {".png", ".jpg", ".jpeg", ".webp", ".gif", ".ico", ".icns", ".bmp"}
HTML_EXTS = {".html", ".htm"}


class _Links(HTMLParser):
    def __init__(self) -> None:
        super().__init__(convert_charrefs=True)
        self.urls: list[str] = []

    def handle_starttag(self, tag: str, attrs) -> None:
        attrs = dict(attrs)
        for key in ("src", "href", "poster", "data-src"):
            value = attrs.get(key)
            if value:
                self.urls.append(value)


def _skip(path: Path) -> bool:
    return any(part in SKIP for part in path.parts)


def _resource_roots() -> list[Path]:
    found: set[Path] = set()
    for path in ROOT.rglob("assets"):
        if path.is_dir() and not _skip(path.relative_to(ROOT)):
            found.add(path.resolve())
    for candidate in (
        ROOT / "dashboard" / "static",
        ROOT / "www",
        ROOT / "omega-connect-android" / "app" / "src" / "main" / "res",
    ):
        if candidate.is_dir():
            found.add(candidate.resolve())
    return sorted(found)


def _sha(path: Path) -> str:
    digest = hashlib.sha256()
    with path.open("rb") as stream:
        for chunk in iter(lambda: stream.read(1024 * 1024), b""):
            digest.update(chunk)
    return digest.hexdigest()


def _category(path: Path, asset_root: Path) -> str:
    rel = path.relative_to(asset_root).as_posix()
    suffix = path.suffix.lower()
    if rel.startswith("web_background/"):
        return "web_background"
    if rel.startswith("globe/"):
        return "globe"
    if rel.startswith("radar/"):
        return "radar"
    if rel.startswith("space_cleaner/"):
        return "space_cleaner"
    if asset_root.name == "res":
        return "mobile_native"
    if asset_root == ROOT / "www":
        return "web_static"
    if asset_root == ROOT / "dashboard" / "static":
        return "dashboard"
    if suffix in IMAGE_EXTS or suffix == ".svg":
        return "branding_or_image"
    if suffix in {".wav", ".mp3", ".ogg", ".flac"}:
        return "audio"
    if suffix in {".ttf", ".otf", ".woff", ".woff2"}:
        return "font"
    if suffix in {".qss", ".css"}:
        return "theme"
    if suffix in HTML_EXTS:
        return "web_interface"
    return "resource"


def _local_reference(source: Path, value: str) -> Path | None:
    value = value.strip()
    if not value or value.startswith(("#", "data:", "qrc:", "blob:", "javascript:")):
        return None
    parsed = urlsplit(value)
    if parsed.scheme or parsed.netloc:
        return None
    name = unquote(parsed.path)
    if not name:
        return None
    return (source.parent / name).resolve()


def _served_route(source: Path, value: str) -> bool:
    """Recognize same-origin dashboard routes backed by Python handlers."""
    parsed = urlsplit(value.strip())
    if not parsed.path.startswith("/") or source.parent != ROOT / "dashboard" / "static":
        return False
    server = ROOT / "dashboard" / "server.py"
    text = server.read_text(encoding="utf-8", errors="replace")
    routes = re.findall(r"@app\.(?:get|post|put|delete|websocket)\(\s*['\"]([^'\"]+)", text)
    for route in routes:
        pattern = re.escape(route).replace(r"\{[^/]+:path\}", ".+").replace(r"\{[^/]+\}", "[^/]+")
        if re.fullmatch(pattern, parsed.path):
            return True
    return False


def _active_roots() -> list[Path]:
    candidates = [
        ROOT / "main.py", ROOT / "ui.py", ROOT / "sound_manager.py",
        ROOT / "smart_home_page_new.py", ROOT / "gui", ROOT / "core",
        ROOT / "dashboard", ROOT / "omega-connect-android" / "app" / "src" / "main" / "java",
    ]
    out = []
    for path in candidates:
        if path.is_file():
            out.append(path)
        elif path.is_dir():
            out.extend(path.rglob("*.py" if path.name != "java" else "*.kt"))
    return [p for p in out if p.is_file() and not _skip(p.relative_to(ROOT))]


def _seed_asset_references() -> tuple[set[Path], list[dict]]:
    path_re = re.compile(r"asset_path\(\s*[rRuU]*['\"]([^'\"]+)['\"]")
    code_paths: set[Path] = set()
    all_roots: list[dict] = []
    root_assets = (ROOT / "assets").resolve()
    for source in _active_roots():
        try:
            text = source.read_text(encoding="utf-8", errors="replace")
        except OSError:
            continue
        for match in path_re.finditer(text):
            value = match.group(1).replace("\\", "/")
            candidate = (root_assets / value).resolve()
            try:
                candidate.relative_to(root_assets)
            except ValueError:
                continue
            code_paths.add(candidate)
            all_roots.append({"source": source.relative_to(ROOT).as_posix(), "asset": value})
    return code_paths, all_roots


def _validate_file(path: Path) -> dict:
    row = {"path": path.relative_to(ROOT).as_posix(), "ok": True, "checks": [], "errors": []}
    suffix = path.suffix.lower()
    try:
        if suffix in IMAGE_EXTS:
            from PIL import Image
            with Image.open(path) as image:
                image.verify()
            if suffix == ".gif":
                with Image.open(path) as animation:
                    frames = int(getattr(animation, "n_frames", 1))
                    for frame in range(frames):
                        animation.seek(frame)
                        animation.load()
                row["gif_frames"] = frames
            row["checks"].append("image_decode")
        elif suffix == ".svg":
            ET.parse(path)
            row["checks"].append("xml_parse")
        elif suffix == ".json":
            json.loads(path.read_text(encoding="utf-8"))
            row["checks"].append("json_parse")
        elif suffix == ".wav":
            with wave.open(str(path), "rb") as audio:
                audio.getparams()
            row["checks"].append("wav_header")
        elif suffix in HTML_EXTS:
            parser = _Links()
            parser.feed(path.read_text(encoding="utf-8", errors="replace"))
            missing = []
            for value in parser.urls:
                if _served_route(path, value):
                    continue
                target = _local_reference(path, value)
                if target is not None and not target.is_file():
                    missing.append(value)
            row["checks"].append("html_parse")
            row["local_references"] = len(parser.urls)
            if missing:
                row["errors"].append({"type": "missing_local_reference", "values": missing})
        elif suffix in {".css", ".qss"}:
            text = path.read_text(encoding="utf-8", errors="replace")
            urls = re.findall(r"url\(\s*['\"]?([^'\")]+)", text, re.I)
            urls.extend(re.findall(r"@import\s+['\"]([^'\"]+)", text, re.I))
            missing = []
            for value in urls:
                if _served_route(path, value):
                    continue
                target = _local_reference(path, value)
                if target is not None and not target.is_file():
                    missing.append(value)
            row["checks"].append("stylesheet_parse")
            row["local_references"] = len(urls)
            if missing:
                row["errors"].append({"type": "missing_local_reference", "values": missing})
        elif suffix in {".ttf", ".otf", ".woff", ".woff2", ".mp3", ".ogg", ".flac", ".js", ".mjs"}:
            if path.stat().st_size <= 0:
                row["errors"].append({"type": "empty_resource"})
            else:
                row["checks"].append("non_empty")
        else:
            row["checks"].append("present")
    except Exception as exc:  # noqa: BLE001
        row["errors"].append({"type": type(exc).__name__, "message": str(exc)[:240]})
    row["ok"] = not row["errors"]
    return row


def main() -> int:
    started = time.perf_counter()
    roots = _resource_roots()
    records: list[dict] = []
    by_hash: dict[str, list[str]] = defaultdict(list)
    all_paths: set[Path] = set()
    for asset_root in roots:
        for path in asset_root.rglob("*"):
            if not path.is_file() or _skip(path.relative_to(ROOT)):
                continue
            if path.suffix.lower() not in RESOURCE_EXTS:
                continue
            path = path.resolve()
            if path in all_paths:
                continue
            all_paths.add(path)
            digest = _sha(path)
            by_hash[digest].append(path.relative_to(ROOT).as_posix())
            records.append({
                "path": path.relative_to(ROOT).as_posix(),
                "asset_root": asset_root.relative_to(ROOT).as_posix(),
                "category": _category(path, asset_root),
                "extension": path.suffix.lower(),
                "bytes": path.stat().st_size,
                "sha256": digest,
            })

    seeds, source_refs = _seed_asset_references()
    integrated: set[Path] = set()
    queue = list(seeds)
    root_assets = (ROOT / "assets").resolve()
    while queue:
        current = queue.pop()
        if current in integrated or not current.is_file():
            continue
        try:
            current.relative_to(root_assets)
        except ValueError:
            continue
        integrated.add(current)
        if current.suffix.lower() in HTML_EXTS:
            parser = _Links()
            parser.feed(current.read_text(encoding="utf-8", errors="replace"))
            for value in parser.urls:
                target = _local_reference(current, value)
                if target is not None:
                    try:
                        target.relative_to(root_assets)
                    except ValueError:
                        continue
                    if target.is_file():
                        queue.append(target)

    validation = [_validate_file(path) for path in sorted(all_paths)]
    duplicate_groups = [sorted(paths) for paths in by_hash.values() if len(paths) > 1]
    counts: dict[str, int] = defaultdict(int)
    for row in records:
        counts[row["category"]] += 1

    OUT.mkdir(parents=True, exist_ok=True)
    inventory = {
        "generated_at": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        # Keep evidence portable when the checkout moves between drives.
        "repository": ".",
        "resource_roots": [p.relative_to(ROOT).as_posix() for p in roots],
        "total": len(records),
        "by_category": dict(sorted(counts.items())),
        "root_assets_count": sum(1 for p in (ROOT / "assets").rglob("*") if p.is_file() and p.suffix.lower() in RESOURCE_EXTS),
        "integrated_root_asset_count": sum(1 for p in integrated if p.is_file()),
        "integrated_root_assets": sorted(p.relative_to(ROOT).as_posix() for p in integrated),
        "duplicate_content_groups": duplicate_groups,
        "runtime_asset_path_references": source_refs,
        "assets": sorted(records, key=lambda row: row["path"]),
        "elapsed_seconds": round(time.perf_counter() - started, 3),
    }
    validation_doc = {
        "generated_at": inventory["generated_at"],
        "checked": len(validation),
        "passed": sum(row["ok"] for row in validation),
        "failed": sum(not row["ok"] for row in validation),
        "errors": [row for row in validation if not row["ok"]],
        "assets": validation,
    }
    (OUT / "asset_inventory.json").write_text(json.dumps(inventory, indent=2, ensure_ascii=False), encoding="utf-8")
    (OUT / "asset_validation.json").write_text(json.dumps(validation_doc, indent=2, ensure_ascii=False), encoding="utf-8")
    print(json.dumps({
        "assets": inventory["total"],
        "root_assets": inventory["root_assets_count"],
        "integrated_root_assets": inventory["integrated_root_asset_count"],
        "duplicate_groups": len(duplicate_groups),
        "validated": validation_doc["passed"],
        "failed": validation_doc["failed"],
        "errors": validation_doc["errors"][:12],
        "elapsed_seconds": inventory["elapsed_seconds"],
    }, indent=2, ensure_ascii=False))
    return 1 if validation_doc["failed"] else 0


if __name__ == "__main__":
    raise SystemExit(main())

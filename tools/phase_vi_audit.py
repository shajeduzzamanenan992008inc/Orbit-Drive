"""Create Phase VI repository and architecture evidence without reading secrets."""
from __future__ import annotations

import ast
import hashlib
import json
import os
import re
import subprocess
from collections import Counter, defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
_audit_output = os.environ.get("OMEGA_PHASE_VI_AUDIT_OUT", "")
OUT = (Path(_audit_output) if Path(_audit_output).is_absolute()
       else ROOT / _audit_output) if _audit_output else ROOT / "tools" / "phase_vi_evidence"
SKIP = {".git", "__pycache__", ".pytest_cache", ".mypy_cache", ".ruff_cache",
        "node_modules", ".venv", "venv", "build", "dist", ".gradle"}
SOURCE_EXTS = {".py", ".js", ".jsx", ".ts", ".tsx", ".html", ".css", ".kt", ".java"}
DOC_EXTS = {".md", ".rst", ".txt"}
CONFIG_EXTS = {".json", ".yaml", ".yml", ".toml", ".ini", ".properties"}
def rel(path: Path) -> str:
    return path.relative_to(ROOT).as_posix()


def git(*args: str) -> str:
    try:
        return subprocess.run(["git", *args], cwd=ROOT, check=True, capture_output=True,
                              text=True, encoding="utf-8").stdout.strip()
    except Exception:
        return ""


def files() -> list[Path]:
    found = []
    for base, dirs, names in os.walk(ROOT):
        dirs[:] = sorted(d for d in dirs if d not in SKIP)
        for name in names:
            path = Path(base) / name
            relative = path.relative_to(ROOT).as_posix()
            if (relative.startswith(("tools/phase_vi_evidence/", "tools/phase_vii_evidence/"))
                    or not path.is_file() or path.suffix.lower() in {".pyc", ".pyo"}):
                continue
            found.append(path)
    return sorted(found, key=rel)


def classify(path: Path) -> str:
    p = rel(path).lower()
    ext = path.suffix.lower()
    if p.startswith("tests/") or "/tests/" in p:
        return "test"
    if p.startswith("docs/") or ext in DOC_EXTS:
        return "documentation"
    if p.startswith("assets/") or ext in {".png", ".jpg", ".jpeg", ".gif", ".ico", ".svg",
                                               ".webp", ".woff", ".woff2", ".ttf", ".otf"}:
        return "asset"
    if ext in CONFIG_EXTS:
        return "configuration"
    if ext in SOURCE_EXTS:
        return "source"
    return "resource"


def module_file(module: str) -> str | None:
    stem = module.replace(".", "/").strip("/")
    for candidate in (stem + ".py", stem + "/__init__.py"):
        if (ROOT / candidate).is_file():
            return candidate
    return None


def py_imports(path: Path, text: str) -> tuple[list[str], list[str]]:
    imports, external = [], []
    try:
        tree = ast.parse(text)
    except SyntaxError:
        return imports, external
    current = rel(path).replace("/", ".")
    pkg = current.rsplit(".", 1)[0] if path.name != "__init__.py" else current.rsplit(".", 1)[0]
    for node in ast.walk(tree):
        modules = []
        if isinstance(node, ast.Import):
            modules.extend(alias.name for alias in node.names)
        elif isinstance(node, ast.ImportFrom):
            if node.level:
                parts = pkg.split(".")
                base = ".".join(parts[:max(0, len(parts) - node.level + 1)])
                mod = ".".join(v for v in (base, node.module or "") if v)
            else:
                mod = node.module or ""
            modules.append(mod)
            modules.extend(".".join(v for v in (mod, alias.name) if v)
                           for alias in node.names if alias.name != "*")
        for mod in modules:
            target = module_file(mod) if mod else None
            if target and target != rel(path):
                imports.append(target)
            elif mod:
                external.append(mod.split(".")[0])
    return sorted(set(imports)), sorted(set(external))


def local_refs(path: Path, text: str) -> list[str]:
    refs = []
    candidates = []
    if path.suffix.lower() in {".html", ".css", ".js", ".jsx", ".ts", ".tsx"}:
        candidates += re.findall(r"(?:src|href)\s*=\s*[\"']([^\"']+)", text, re.I)
        candidates += re.findall(r"(?:from|import)\s*[\"']([^\"']+)[\"']", text)
        candidates += re.findall(r"url\(\s*[\"']?([^\"')]+)", text, re.I)
    if path.suffix.lower() in {".md", ".rst"}:
        candidates += re.findall(r"\]\(([^)]+)\)", text)
    if path.suffix.lower() in CONFIG_EXTS:
        candidates += re.findall(r"[\"']([\w./-]+\.[\w]{1,8})(?:#[^\"']*)?[\"']", text)
    for item in candidates:
        item = item.strip().split("#", 1)[0].split("?", 1)[0]
        if not item or item.startswith(("http:", "https:", "data:", "mailto:", "//", "#")):
            continue
        target = (path.parent / item).resolve()
        try:
            rel_target = target.relative_to(ROOT).as_posix()
        except ValueError:
            continue
        if target.is_file():
            refs.append(rel_target)
    return sorted(set(refs))


def status_for(path: Path, role: str, inbound: list[str], source: str) -> tuple[str, str]:
    if role != "source":
        return "NOT_APPLICABLE", "file role is documentation, configuration, test, asset, or resource"
    if not inbound and path.name not in {"main.py", "ui.py", "server.py", "run.py"}:
        return "DISCONNECTED", "no static local imports or references point to this file"
    if re.search(r"\b(TODO|FIXME|NotImplementedError)\b", source, re.I):
        return "PARTIALLY_IMPLEMENTED", "source contains a TODO/FIXME/NotImplemented marker"
    if any(p.startswith("tests/") or "/tests/" in p for p in inbound):
        return "INTEGRATED_NOT_VERIFIED", "static test reference exists; this scan does not prove execution"
    return "INTEGRATED_NOT_VERIFIED", "static caller/entry reference exists; runtime path needs validation"


def main() -> int:
    all_files = files()
    evidence_files_excluded = sum(
        1 for base in (OUT, ROOT / "tools" / "phase_vii_evidence")
        if base.exists() for path in base.rglob("*") if path.is_file())
    status_rows = {}
    for line in git("status", "--short").splitlines():
        if len(line) >= 4:
            status_rows[line[3:].replace("\\", "/")] = line[:2].strip() or "clean"
    tracked = set(git("ls-files").splitlines())
    available = {rel(path) for path in all_files} | tracked
    nodes, edges, inbound = {}, [], defaultdict(list)
    for path in all_files:
        relative = rel(path)
        raw = path.read_bytes()
        digest = hashlib.sha256(raw).hexdigest()
        text = raw.decode("utf-8", errors="replace") if path.suffix.lower() in SOURCE_EXTS | DOC_EXTS | CONFIG_EXTS else ""
        role = classify(path)
        imports, external = py_imports(path, text) if path.suffix.lower() == ".py" else ([], [])
        refs = local_refs(path, text) if text else []
        imports = [target for target in imports if target in available]
        refs = [target for target in refs if target in available]
        for target in sorted(set(imports + refs)):
            edges.append({"from": relative, "to": target,
                          "kind": "python_import" if target in imports else "local_reference"})
            inbound[target].append(relative)
        nodes[relative] = dict(path=relative, role=role, bytes=len(raw), sha256=digest,
                               git_state=status_rows.get(relative, "clean" if relative in tracked else "untracked"),
                               static_status="", status_evidence="",
                               imports=imports, external_import_roots=external,
                               referenced_files=refs, inbound_callers=[])
    # Record tracked files missing from the working tree (including deletions
    # that predate this audit) without restoring or recreating them.
    for relative in sorted(tracked - set(nodes)):
        path = ROOT / relative
        role = classify(path)
        nodes[relative] = dict(path=relative, role=role, bytes=None, sha256=None,
                               git_state=status_rows.get(relative, "missing"),
                               static_status="DISCONNECTED" if role == "source" else "NOT_APPLICABLE",
                               status_evidence="tracked path is absent from the working tree; no restoration attempted",
                               imports=[], external_import_roots=[], referenced_files=[],
                               inbound_callers=[])
    # Populate callers after every node has been discovered.
    for edge in edges:
        nodes[edge["to"]]["inbound_callers"].append(edge["from"])
    for row in nodes.values():
        row["inbound_callers"] = sorted(set(row["inbound_callers"]))
        source_path = ROOT / row["path"]
        source_text = source_path.read_text(encoding="utf-8", errors="replace") \
            if row["role"] == "source" and source_path.is_file() else ""
        row["static_status"], row["status_evidence"] = status_for(
            source_path, row["role"], row["inbound_callers"], source_text)
    counts = Counter(row["static_status"] for row in nodes.values())
    ext_counts = Counter(Path(name).suffix.lower() or "[none]" for name in nodes)
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / "dependency-graph.json").write_text(json.dumps({
        "schema_version": 1, "generated_from": "current working tree",
        "head": git("rev-parse", "HEAD"), "node_count": len(nodes),
        "tracked_file_count": len(tracked),
        "generated_evidence_files_excluded": evidence_files_excluded,
        "tracked_paths_absent": sum(1 for row in nodes.values() if row["bytes"] is None),
        "edge_count": len(edges), "nodes": nodes, "edges": edges,
        "limitations": ["Static references do not capture every dynamic loader, reflection, runtime plugin, or network edge.",
                        "Self-referential generated graph/inventory files are excluded from graph nodes.",
                        "Static status is a triage label, not proof of runtime behavior."],
    }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    relevant = [row for row in nodes.values() if row["role"] in {"source", "configuration", "asset"}]
    (OUT / "component-inventory.json").write_text(json.dumps({
        "schema_version": 1, "generated_from": "current working tree",
        "file_count": len(nodes), "tracked_file_count": len(tracked),
        "generated_evidence_files_excluded": evidence_files_excluded,
        "tracked_paths_absent": sum(1 for row in nodes.values() if row["bytes"] is None),
        "relevant_component_count": len(relevant),
        "extension_counts": dict(sorted(ext_counts.items())),
        "static_status_counts": dict(sorted(counts.items())),
        "components": relevant,
    }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    # Count concrete direct-provider imports/constructors in active Python code.
    direct = []
    for path in all_files:
        p = rel(path)
        if path.suffix.lower() != ".py" or p.startswith(("tests/", "providers/")):
            continue
        text = path.read_text(encoding="utf-8", errors="replace")
        if p in {"core/gemini.py", "core/intelligence/transport.py", "core/tasks/brain.py"}:
            continue
        if re.search(r"from\s+groq\s+import\s+Groq|\bGroq\s*\(|genai\.Client\s*\(|google\.generativeai", text):
            direct.append(p)
    summary = {
        "generated_from": "current working tree", "head": git("rev-parse", "HEAD"),
        "file_count": len(nodes), "tracked_file_count": len(tracked),
        "generated_evidence_files_excluded": evidence_files_excluded,
        "tracked_paths_absent": sum(1 for row in nodes.values() if row["bytes"] is None),
        "edge_count": len(edges),
        "static_status_counts": dict(sorted(counts.items())),
        "canonical_orchestrator": "core.intelligence.orchestrator.UnifiedAIOrchestrator",
        "canonical_capability_registry": "core.intelligence.registry.UniversalCapabilityRegistry",
        "active_cloud_loop": "core.cloud.CloudConversationAdapter delegates turns to the canonical orchestrator",
        "direct_provider_files_outside_adapters": direct,
        "direct_provider_file_count": len(direct),
        "active_direct_provider_files": [p for p in direct
                                         if nodes.get(p, {}).get("static_status") != "DISCONNECTED"
                                         and not p.startswith(("linux/stage/", "OMEGA_NEXUS_PRIME_DESKTOP/"))],
        "active_direct_provider_file_count": sum(
            1 for p in direct if nodes.get(p, {}).get("static_status") != "DISCONNECTED"
            and not p.startswith(("linux/stage/", "OMEGA_NEXUS_PRIME_DESKTOP/"))),
        "platform_roots": {name: (ROOT / name).exists() for name in
                            ("gui", "dashboard", "www", "omega-connect-android", "termux", "core/live_voice_engine.py")},
        "limitations": ["This is a static repository audit; hardware, external services and UI behavior need live validation.",
                        "The disconnected legacy modules and package mirrors are inventoried separately and are not presumed active."],
    }
    (OUT / "initial-audit.json").write_text(json.dumps(summary, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"files": len(nodes), "edges": len(edges),
                      "direct_provider_files": len(direct),
                      "static_status_counts": dict(counts)}, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

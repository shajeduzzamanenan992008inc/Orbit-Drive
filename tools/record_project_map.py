"""Inventory project files and map statically visible source imports.

Only source syntax and file metadata are recorded. Dynamic imports, runtime
calls and platform rendering require separate validation.
"""
from __future__ import annotations

import argparse
import ast
import importlib.util
import json
import os
import re
from collections import defaultdict
from pathlib import Path

EXCLUDED_DIRS = {".git", "__pycache__", ".pytest_cache", ".mypy_cache", ".ruff_cache",
                 ".venv", ".venv312", ".venv315", "node_modules", ".gradle", "build", "dist"}
SOURCE_SUFFIXES = {".py", ".js", ".mjs", ".ts", ".tsx", ".java", ".kt", ".kts"}
JS_IMPORT = re.compile(r"(?:\b(?:import|export)\s+(?:[^;\n]*?\s+from\s*)?|\brequire\s*\(\s*)['\"]([^'\"]+)['\"]")
JVM_PACKAGE = re.compile(r"^\s*package\s+([\w.]+)", re.MULTILINE)
JVM_IMPORT = re.compile(r"^\s*import\s+(?:static\s+)?([\w.]+)", re.MULTILINE)


def _role(path: Path) -> str:
    parts = set(path.parts)
    if "tests" in parts or path.name.startswith("test_"):
        return "test"
    if path.suffix.lower() in SOURCE_SUFFIXES:
        return "source"
    if path.suffix.lower() in {".md", ".rst", ".txt"}:
        return "documentation_or_text"
    if path.suffix.lower() in {".json", ".toml", ".yaml", ".yml", ".ini", ".xml", ".gradle"}:
        return "data_or_configuration"
    if "assets" in parts or path.suffix.lower() in {".svg", ".png", ".jpg", ".ico", ".gif"}:
        return "resource"
    return "other"


def _python_module(path: Path) -> str:
    parts = list(path.with_suffix("").parts)
    if parts[-1] == "__init__":
        parts.pop()
    return ".".join(parts)


def build_map(root: Path, *, exclude: Path | None = None) -> dict:
    root = root.resolve()
    excluded = exclude.resolve() if exclude else None
    files = []
    for parent, dirs, names in os.walk(root):
        parent = Path(parent)
        dirs[:] = sorted(d for d in dirs if d not in EXCLUDED_DIRS and (parent / d).resolve() != excluded)
        for name in sorted(names):
            path = parent / name
            if path.is_symlink() or not path.is_file():
                continue
            relative = path.relative_to(root)
            files.append({"path": relative.as_posix(), "role": _role(relative),
                          "size_bytes": path.stat().st_size})
    paths = {row["path"] for row in files}
    py = {_python_module(Path(row["path"])): row["path"] for row in files if row["path"].endswith(".py")}
    jvm = {}
    texts, errors = {}, []
    for row in files:
        path = Path(row["path"])
        if path.suffix.lower() not in SOURCE_SUFFIXES:
            continue
        try:
            text = (root / path).read_text(encoding="utf-8-sig")
            texts[row["path"]] = text
            if path.suffix.lower() in {".java", ".kt"}:
                package = JVM_PACKAGE.search(text)
                if package:
                    jvm[f"{package.group(1)}.{path.stem}"] = row["path"]
        except (OSError, UnicodeError) as exc:
            errors.append({"path": row["path"], "error": str(exc)})
    edges = set()
    unresolved = defaultdict(set)
    by_path = {row["path"]: row for row in files}
    for filename, text in texts.items():
        path = Path(filename)
        suffix = path.suffix.lower()
        imports = set()
        if suffix == ".py":
            try:
                tree = ast.parse(text, filename=filename)
            except SyntaxError as exc:
                errors.append({"path": filename, "error": f"SyntaxError at line {exc.lineno}"})
                continue
            module = _python_module(path)
            row = by_path[filename]
            row["module"] = module
            row["public_symbols"] = [node.name for node in tree.body
                                     if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef, ast.ClassDef))
                                     and not node.name.startswith("_")]
            row["main_guard"] = any(
                isinstance(node, ast.If) and isinstance(node.test, ast.Compare)
                and isinstance(node.test.left, ast.Name) and node.test.left.id == "__name__"
                and len(node.test.ops) == 1 and isinstance(node.test.ops[0], ast.Eq)
                and isinstance(node.test.comparators[0], ast.Constant)
                and node.test.comparators[0].value == "__main__" for node in tree.body)
            package = module if path.name == "__init__.py" else module.rpartition(".")[0]
            for node in ast.walk(tree):
                if isinstance(node, ast.Import):
                    imports.update(alias.name for alias in node.names)
                elif isinstance(node, ast.ImportFrom):
                    base = node.module or ""
                    if node.level:
                        try:
                            base = importlib.util.resolve_name("." * node.level + base, package)
                        except (ImportError, ValueError):
                            continue
                    if base:
                        imports.add(base)
                        imports.update(f"{base}.{alias.name}" for alias in node.names
                                       if f"{base}.{alias.name}" in py)
            for name in imports:
                if name in py and py[name] != filename:
                    edges.add((filename, py[name]))
                elif name not in py:
                    unresolved[filename].add(name)
        elif suffix in {".js", ".mjs", ".ts", ".tsx"}:
            for name in JS_IMPORT.findall(text):
                if not name.startswith("."):
                    unresolved[filename].add(name)
                    continue
                base = os.path.normpath(str(path.parent / name)).replace("\\", "/")
                candidates = [base] + [base + ext for ext in (".js", ".mjs", ".ts", ".tsx")]
                candidates += [base + "/index" + ext for ext in (".js", ".ts", ".tsx")]
                target = next((p for p in candidates if p in paths), None)
                if target:
                    edges.add((filename, target))
                else:
                    unresolved[filename].add(name)
        elif suffix in {".java", ".kt", ".kts"}:
            for name in JVM_IMPORT.findall(text):
                if name in jvm:
                    edges.add((filename, jvm[name]))
                else:
                    unresolved[filename].add(name)
    incoming = defaultdict(set)
    for source, target in edges:
        incoming[target].add(source)
    for target, sources in incoming.items():
        by_path[target]["imported_by"] = sorted(sources)
        by_path[target]["test_importers"] = sorted(source for source in sources if by_path[source]["role"] == "test")
    return {"scope": "Filesystem inventory excluding generated directories and the output directory.",
            "excluded_directory_names": sorted(EXCLUDED_DIRS), "files": files,
            "file_count": len(files), "source_count": len(texts),
            "edges": [{"from": a, "to": b} for a, b in sorted(edges)],
            "unresolved_or_external_imports": {k: sorted(v) for k, v in sorted(unresolved.items())},
            "parse_errors": errors,
            "limitations": ["Imports are static and may be conditional.",
                            "Dynamic loading, runtime callers, HTML references and non-source dependencies are not resolved."]}


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=Path(__file__).resolve().parents[1])
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    result = build_map(args.root, exclude=args.output.parent)
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print(json.dumps({"files": result["file_count"], "sources": result["source_count"],
                      "edges": len(result["edges"]), "parse_errors": len(result["parse_errors"])}))


if __name__ == "__main__":
    main()

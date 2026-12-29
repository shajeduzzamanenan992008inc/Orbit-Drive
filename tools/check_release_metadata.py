"""Check desktop and companion release metadata without starting the apps."""
from __future__ import annotations

import argparse
import ast
import json
import re
import tomllib
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
VERSION_RESOURCES = ("version.txt", "version_setup.txt")
VERSION = re.compile(r"(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)")


def check_metadata(root: Path) -> list[str]:
    """Return discrepancies between package and Windows version resources."""
    errors: list[str] = []
    try:
        package = json.loads((root / "package.json").read_text(encoding="utf-8"))
        version = package["version"]
    except (OSError, ValueError, KeyError, TypeError) as exc:
        return [f"package.json: {exc}"]
    if not isinstance(version, str) or not VERSION.fullmatch(version):
        return ["package.json: version must be a numeric major.minor.patch release"]
    expected = (*map(int, version.split(".")), 0)

    for filename in VERSION_RESOURCES:
        try:
            resource = (root / filename).read_text(encoding="utf-8")
        except OSError as exc:
            errors.append(f"{filename}: {exc}")
            continue
        for field in ("FileVersion", "ProductVersion"):
            values = re.findall(
                rf"""StringStruct\(\s*['"]{field}['"]\s*,\s*['"]([^'"]+)['"]\s*\)""",
                resource,
            )
            if values != [version]:
                errors.append(f"{filename}: {field} must be {version!r}; found {values!r}")
        for field in ("filevers", "prodvers"):
            values = re.findall(rf"\b{field}\s*=\s*\(([^)]*)\)", resource)
            try:
                numbers = tuple(int(n.strip()) for n in values[0].split(","))
            except (IndexError, ValueError):
                numbers = ()
            if len(values) != 1 or numbers != expected:
                errors.append(f"{filename}: {field} must be {expected}; found {values!r}")
    return errors


def check_companion_metadata(root: Path) -> list[str]:
    """Check each companion's own version and the Termux entry points."""
    errors: list[str] = []
    android = root / "omega-connect-android" / "app" / "build.gradle.kts"
    try:
        gradle = android.read_text(encoding="utf-8")
    except OSError as exc:
        errors.append(f"{android.relative_to(root)}: {exc}")
    else:
        names = re.findall(r'^\s*versionName\s*=\s*"([^"]+)"', gradle, re.M)
        codes = re.findall(r"^\s*versionCode\s*=\s*(\d+)", gradle, re.M)
        if len(names) != 1 or not VERSION.fullmatch(names[0]):
            errors.append("Android: expected one numeric major.minor.patch versionName")
        if len(codes) != 1 or int(codes[0]) < 1:
            errors.append("Android: expected one positive versionCode")

    termux = root / "termux"
    try:
        config = tomllib.loads((termux / "pyproject.toml").read_text(encoding="utf-8"))
        project = config["project"]
        version = project["version"]
        scripts = project["scripts"]
    except (OSError, ValueError, KeyError, TypeError) as exc:
        errors.append(f"termux/pyproject.toml: {exc}")
        return errors
    if not isinstance(version, str) or not VERSION.fullmatch(version):
        errors.append("Termux: version must be a numeric major.minor.patch release")
    if not isinstance(scripts, dict) or not scripts:
        errors.append("Termux: expected at least one console script")
        return errors
    for name, target in scripts.items():
        parts = target.split(":") if isinstance(target, str) else []
        if len(parts) != 2 or not all(p.isidentifier() for p in parts[0].split(".")) or not parts[1].isidentifier():
            errors.append(f"Termux: invalid entry point for {name}")
            continue
        module = termux.joinpath(*parts[0].split("."))
        source = module.with_suffix(".py")
        if not source.is_file():
            source = module / "__init__.py"
        try:
            tree = ast.parse(source.read_text(encoding="utf-8"))
        except (OSError, SyntaxError, ValueError) as exc:
            errors.append(f"Termux: cannot read entry point {name}: {exc}")
            continue
        if not any(isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef)) and node.name == parts[1]
                   for node in tree.body):
            errors.append(f"Termux: entry point {name} has no function {parts[1]}")
    return errors


def main() -> int:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--root", type=Path, default=ROOT, help="repository root")
    args = parser.parse_args()
    errors = check_metadata(args.root) + check_companion_metadata(args.root)
    if errors:
        for error in errors:
            print(error)
        return 1
    print("Desktop and companion release metadata is consistent.")
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

# -*- coding: utf-8 -*-
"""Linux package (orbit-drive-linux) ka wheel build karo.

    python build_linux.py [version]

`stage/` repo ke andar hi complete Linux desktop source hai. Build ke waqt use
temporary folder mein copy kiya jata hai, `src/` ke Linux launcher/tool overrides
uske upar sync hote hain, aur version update karke wheel `linux/dist/` mein banta hai.
"""
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path

HERE = Path(__file__).resolve().parent
STAGE = HERE / "stage"
SRC = HERE / "src"
VERSION = sys.argv[1] if len(sys.argv) > 1 else None
SRC_FILES = ("orbit_drive_linux_boot.py", "orbit_drive_linux_tools.py", "linux_extra.py")
IGNORE = shutil.ignore_patterns(
    "__pycache__", "*.pyc", "*.pyo", ".pytest_cache", "dist", "build", "*.egg-info"
)


def _prepare(build_dir: Path) -> None:
    shutil.copytree(STAGE, build_dir, ignore=IGNORE)
    for name in SRC_FILES:
        src = SRC / name
        if src.exists():
            shutil.copy2(src, build_dir / name)

    pp_path = build_dir / "pyproject.toml"
    pp = pp_path.read_text(encoding="utf-8")
    version = VERSION or re.search(r'^version = "([^"]+)"', pp, flags=re.M).group(1)
    pp = re.sub(r'^name = ".*"$', 'name = "orbit-drive-linux"', pp, flags=re.M)
    pp = re.sub(r'^version = ".*"$', f'version = "{version}"', pp, flags=re.M)

    # py-modules mein jo file is build mein nahi hai use setuptools ko dikhaye na
    mods = re.search(r"py-modules = \[(.*?)\]", pp, flags=re.S).group(1)
    missing = [m for m in re.findall(r'"([\w]+)"', mods) if not (build_dir / f"{m}.py").exists()]
    for m in missing:
        pp = pp.replace(f'"{m}", ', "").replace(f'"{m}",', "").replace(f', "{m}"', "")
    if missing:
        print("py-modules mein se hataye (build mein nahi the):", missing)
    pp_path.write_text(pp, encoding="utf-8")


def main() -> int:
    out = HERE / "dist"
    if out.exists():
        shutil.rmtree(out)
    with tempfile.TemporaryDirectory(prefix="orbit-drive-linux-build-") as tmp:
        build_dir = Path(tmp) / "stage"
        _prepare(build_dir)
        r = subprocess.run(
            [sys.executable, "-m", "build", "--outdir", str(out)], cwd=build_dir
        )
    print("exit", r.returncode, sorted(p.name for p in out.glob("*")) if out.exists() else "")
    return r.returncode


if __name__ == "__main__":
    sys.exit(main())

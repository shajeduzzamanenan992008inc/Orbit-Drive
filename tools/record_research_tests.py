"""Run the research and asset catalog regression tests and record results."""
from __future__ import annotations

import argparse
import json
import os
import platform
import subprocess
import sys
import tempfile
import time
import xml.etree.ElementTree as ET
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
TESTS = ("tests/test_paired_studies.py", "tests/test_symbolic_reasoning.py",
         "tests/test_research_planning.py", "tests/test_asset_catalog.py",
         "tests/test_quantitative_reasoning.py", "tests/test_task_dependencies.py",
         "tests/test_memory_recall.py", "tests/test_phase_vii_knowledge.py", "tests/test_memory_backup.py",
         "tests/test_knowledge_index.py", "tests/test_knowledge_evaluation.py", "tests/test_project_map.py",
         "tests/test_scientific_models.py", "tests/test_research_capability_integration.py")


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output-dir", type=Path, required=True)
    args = parser.parse_args()
    out = args.output_dir.resolve()
    out.mkdir(parents=True, exist_ok=True)
    version = platform.python_version()
    xml_path = out / f"research-tests-{version}.xml"
    command = [sys.executable, "-m", "pytest", *TESTS, "-q", f"--junitxml={xml_path}"]
    start = time.perf_counter()
    with tempfile.TemporaryDirectory(prefix="omega-research-tests-") as data_dir:
        env = dict(os.environ, LOCALAPPDATA=data_dir)
        result = subprocess.run(command, cwd=ROOT, env=env, capture_output=True,
                                text=True, encoding="utf-8", errors="replace")
    elapsed = time.perf_counter() - start
    (out / f"research-tests-{version}.log").write_text(result.stdout + "\n" + result.stderr, encoding="utf-8")
    counts = {}
    if xml_path.exists():
        suite = ET.parse(xml_path).getroot().find("testsuite")
        if suite is not None:
            counts = {key: int(suite.get(key, "0")) for key in ("tests", "failures", "errors", "skipped")}
    record = {"python": version, "scope": list(TESTS), "returncode": result.returncode,
              "elapsed_seconds": elapsed, "counts": counts, "full_suite": False}
    (out / f"research-tests-{version}.json").write_text(json.dumps(record, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(record))
    raise SystemExit(result.returncode)


if __name__ == "__main__":
    main()

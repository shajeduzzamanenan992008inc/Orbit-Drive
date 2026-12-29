"""Record static import relationships for the research modules and timings."""
from __future__ import annotations

import argparse
import ast
import json
import platform
import statistics
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

MODULES = tuple(f"core.intelligence.{name}" for name in (
    "orchestrator", "quantitative", "reasoning", "planning", "experiments", "benchmark", "evaluation", "context",
    "memory_backup", "knowledge_index", "scientific_models"
)) + ("core.tasks.engine", "core.tasks.research", "core.tasks.store", "core.resources")


def graph() -> dict:
    names = set(MODULES)
    components, edges = [], set()
    for module in MODULES:
        path = Path(*module.split(".")).with_suffix(".py")
        tree = ast.parse((ROOT / path).read_text(encoding="utf-8"))
        imports = set()
        for node in ast.walk(tree):
            if isinstance(node, ast.Import):
                imports.update(alias.name for alias in node.names)
            elif isinstance(node, ast.ImportFrom) and node.module and not node.level:
                imports.add(node.module)
                imports.update(f"{node.module}.{alias.name}" for alias in node.names)
        for dependency in imports & names:
            if dependency != module:
                edges.add((module, dependency))
        components.append({"module": module, "path": path.as_posix(),
                           "summary": (ast.get_docstring(tree) or "").split("\n")[0],
                           "public_functions": [node.name for node in tree.body
                                                if isinstance(node, (ast.FunctionDef, ast.AsyncFunctionDef))
                                                and not node.name.startswith("_")],
                           "public_methods": {node.name: [method.name for method in node.body
                                             if isinstance(method, (ast.FunctionDef, ast.AsyncFunctionDef))
                                             and not method.name.startswith("_")]
                                             for node in tree.body if isinstance(node, ast.ClassDef)
                                             and not node.name.startswith("_")}})
    return {"scope": "Selected research modules; static absolute imports only.",
            "components": components, "edges": [{"from": a, "to": b} for a, b in sorted(edges)]}


def timings() -> dict:
    from core import intelligence as ai
    from tools.run_numerical_study import make_study

    study = make_study()
    tasks = [{"id": "a", "description": "Collect"}, {"id": "b", "description": "Analyze", "depends_on": ["a"]}]
    problem = {"inputs": {"a": 2, "b": 3}, "steps": [{"id": "sum", "op": "add", "args": ["a", "b"]}], "target": "sum"}
    results = {}
    for label, call in (("quantitative", lambda: ai.solve_quantitative(problem)),
                        ("planning", lambda: ai.plan(tasks)),
                        ("paired_study", lambda: ai.analyze_study(study))):
        samples = []
        for _ in range(5):
            start = time.perf_counter()
            result = call()
            samples.append((time.perf_counter() - start) * 1000)
            if result.get("ok") is not True:
                raise RuntimeError(f"{label} did not complete")
        results[label] = {"samples_ms": samples, "median_ms": statistics.median(samples)}
    return {"python": platform.python_version(), "platform": platform.platform(),
            "method": "Five sequential local calls using perf_counter; includes first call.",
            "results": results}


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output-dir", type=Path, required=True)
    args = parser.parse_args()
    args.output_dir.mkdir(parents=True, exist_ok=True)
    for filename, data in (("research-architecture-graph.json", graph()), ("local-performance.json", timings())):
        (args.output_dir / filename).write_text(json.dumps(data, indent=2, ensure_ascii=False) + "\n", encoding="utf-8")
    print("Recorded research graph and local timings.")


if __name__ == "__main__":
    main()

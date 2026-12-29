"""Phase IV — real performance measurements.

Every number here is measured on this machine with `time.perf_counter`; nothing
is estimated. Latencies are reported as min / median / p95 / max over repeated
runs, because one run of a network call says very little.

OUTPUT  tools/phase_iv_evidence/performance.json
"""
from __future__ import annotations

import json
import statistics
import sys
import threading
import time
import tracemalloc
from concurrent.futures import ThreadPoolExecutor
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))
EVIDENCE = ROOT / "tools" / "phase_iv_evidence"
EVIDENCE.mkdir(parents=True, exist_ok=True)


def _stats(samples: list[float]) -> dict:
    if not samples:
        return dict(count=0)
    ordered = sorted(samples)
    p95 = ordered[min(len(ordered) - 1, int(round(0.95 * (len(ordered) - 1))))]
    return dict(count=len(samples), min_ms=round(min(samples) * 1000, 2),
                median_ms=round(statistics.median(samples) * 1000, 2),
                p95_ms=round(p95 * 1000, 2), max_ms=round(max(samples) * 1000, 2))


def main() -> int:
    from core import security_gateway
    from core.intelligence.orchestrator import orchestrator
    from core.intelligence.registry import registry

    out: dict = dict(
        generated_at=time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        python=sys.version.split()[0],
    )

    # 1 — cold start: import time of the intelligence core (own process).
    t0 = time.perf_counter()
    import subprocess
    # `import core.intelligence.orchestrator as o` binds the *instance*: the
    # package re-exports the instance under the module's name. Import the name
    # explicitly instead.
    cold = subprocess.run(
        [sys.executable, "-c",
         "from core.intelligence.orchestrator import orchestrator as o; o.status()"],
        capture_output=True, text=True, cwd=str(ROOT))
    out["orchestrator_cold_start"] = dict(
        seconds=round(time.perf_counter() - t0, 3), exit_code=cold.returncode,
        stderr_tail=(cold.stderr or "").strip()[-200:])

    # 2 — registry discovery.
    registry.inventory(full=True)          # warm the loader
    samples = []
    for _ in range(5):
        s = time.perf_counter()
        rows = registry.inventory(full=True)
        samples.append(time.perf_counter() - s)
    out["registry_inventory"] = _stats(samples) | dict(rows=len(rows))

    samples = []
    for query in ("document", "weather", "backup", "memory", "search"):
        s = time.perf_counter()
        registry.discover(query, limit=8)
        samples.append(time.perf_counter() - s)
    out["registry_discover"] = _stats(samples)

    # 3 — local capability execution (no network).
    samples = []
    for _ in range(5):
        s = time.perf_counter()
        registry.invoke("op.system.metrics", {}, source="user")
        samples.append(time.perf_counter() - s)
    out["capability_local_metrics"] = _stats(samples)

    samples = []
    for _ in range(3):
        s = time.perf_counter()
        registry.invoke("op.docs.word", {"title": "perf", "content": "perf",
                                        "output_path": str(EVIDENCE / "perf_probe.docx")},
                        source="user", confirmed=True)
        samples.append(time.perf_counter() - s)
    out["capability_document_write"] = _stats(samples)
    (EVIDENCE / "perf_probe.docx").unlink(missing_ok=True)

    # 4 — provider timeout path: no key, so this measures the failure ladder.
    s = time.perf_counter()
    answer = orchestrator.ask("hello", task="one_shot", timeout_ms=3000)
    out["provider_ask_without_key"] = dict(
        seconds=round(time.perf_counter() - s, 3), ok=bool(answer.get("ok")),
        provider=answer.get("provider"), error=str(answer.get("error") or "")[:160])

    # 5 — memory retrieval.
    samples = []
    key = f"perf_probe_{int(time.time())}"
    registry.invoke("memory.remember", {"key": key, "value": "perf", "category": "notes"},
                    source="user")
    for _ in range(5):
        s = time.perf_counter()
        registry.invoke("memory.recall", {"query": key, "limit": 5}, source="user")
        samples.append(time.perf_counter() - s)
    out["memory_recall"] = _stats(samples)
    registry.invoke("memory.forget", {"key": key, "category": "notes"}, source="user")

    # 6 — concurrent isolation: 8 parallel invocations, results must not mix.
    def work(index: int) -> tuple[bool, str]:
        result = registry.invoke("memory.remember",
                                 {"key": f"{key}_c{index}", "value": f"value-{index}",
                                  "category": "notes"}, source="user")
        return bool(result.get("ok")), str(result.get("capability"))

    s = time.perf_counter()
    with ThreadPoolExecutor(max_workers=8) as pool:
        results = list(pool.map(work, range(8)))
    elapsed = time.perf_counter() - s
    isolated = all(ok and cap == "memory.remember" for ok, cap in results)
    for index in range(8):
        registry.invoke("memory.forget", {"key": f"{key}_c{index}", "category": "notes"},
                        source="user")
    out["concurrent_8_writes"] = dict(seconds=round(elapsed, 3), all_ok=isolated)

    # 7 — cancellation: a deadline shorter than the work.
    s = time.perf_counter()
    slow = registry.invoke("feature.tests_my_internet_speed", {}, source="user", timeout=0.4)
    out["timeout_cancel"] = dict(seconds=round(time.perf_counter() - s, 3),
                                 ok=bool(slow.get("ok")),
                                 error=str(slow.get("error") or "")[:160])

    # 8 — resource growth over 50 invocations.
    tracemalloc.start()
    before = tracemalloc.take_snapshot()
    for _ in range(50):
        registry.invoke("op.system.health", {}, source="user")
    after = tracemalloc.take_snapshot()
    growth = sum(stat.size_diff for stat in after.compare_to(before, "filename"))
    tracemalloc.stop()
    out["memory_growth_50_invocations"] = dict(kib=round(growth / 1024, 1))

    # 9 — audit ledger integrity and size after the runs.
    out["audit_chain"] = security_gateway.verify_audit()
    out["threads_alive_end"] = threading.active_count()

    (EVIDENCE / "performance.json").write_text(json.dumps(out, indent=2), encoding="utf-8")
    print(json.dumps(out, indent=2))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

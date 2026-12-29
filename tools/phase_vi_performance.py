"""Measure local Phase VI routing/registry paths without external services."""
from __future__ import annotations

import json
import os
import platform
import statistics
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
_performance_output = os.environ.get("OMEGA_PHASE_VI_PERFORMANCE_OUT", "")
OUT = (Path(_performance_output) if Path(_performance_output).is_absolute()
       else ROOT / _performance_output) if _performance_output else ROOT / "tools" / "phase_vi_evidence" / "performance.json"
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))


def stats(samples: list[float]) -> dict:
    values = sorted(samples)
    if not values:
        return {"count": 0}
    return {"count": len(values), "min_ms": round(values[0] * 1000, 3),
            "median_ms": round(statistics.median(values) * 1000, 3),
            "p95_ms": round(values[min(len(values) - 1, int(.95 * (len(values) - 1)))] * 1000, 3),
            "max_ms": round(values[-1] * 1000, 3)}


def timed(fn, count=7) -> dict:
    began = time.perf_counter()
    fn()
    initial = time.perf_counter() - began
    values = []
    for _ in range(count):
        began = time.perf_counter()
        fn()
        values.append(time.perf_counter() - began)
    return {"initial_ms": round(initial * 1000, 3), "repeated": stats(values)}


def main() -> int:
    from core.intelligence.orchestrator import UnifiedAIOrchestrator
    from core.intelligence.registry import Capability, UniversalCapabilityRegistry

    registry = UniversalCapabilityRegistry()
    cap = Capability(
        id="perf.local_check", name="Local check", description="Return a local health check.",
        category="benchmark", handler=lambda _args, _ctx: {"ok": True, "result": "ready"},
        input_schema={"type": "OBJECT", "properties": {}}, permissions=("read",),
        timeout=2.0, idempotent=True, source="benchmark")
    out = {
        "python": sys.version.split()[0], "platform": platform.platform(),
        "method": "perf_counter; local-only calls, one initial run plus seven repeated samples; no model provider or network request",
        "registry_inventory": timed(lambda: registry.inventory(full=True)),
        "registry_discovery": timed(lambda: registry.discover("memory", limit=8)),
        "scoped_governed_invocation": timed(lambda: registry.invoke_declared(cap, {}, source="agent")),
    }
    intelligence = UnifiedAIOrchestrator()
    replies = [{"text": "answer", "calls": []}]

    def converse():
        # New deterministic reply for the one-turn mock; no provider is contacted.
        result = intelligence.converse(
            [], "local measurement", system="", tool_declarations=[],
            tool_executor=lambda *_args: "", ask_turn=lambda *_args: dict(replies[0]))
        if not result.get("ok"):
            raise RuntimeError("mocked conversation failed")

    out["orchestrator_mock_conversation"] = timed(converse)
    out["provider_live_latency"] = {"status": "not_run", "reason": "no live external call was requested for this measurement"}
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(out, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps(out, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

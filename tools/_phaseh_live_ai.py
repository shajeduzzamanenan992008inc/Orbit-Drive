"""Phase H — live canonical-AI probe. Real provider calls, minimal prompts.

Prints a JSON list of checks. No key, prompt context or user data is printed;
answer previews are truncated. Calls cost provider quota, so the set is small.
"""
from __future__ import annotations

import json
import sys
import time
from pathlib import Path
from unittest.mock import patch

ROOT = Path(__file__).resolve().parent.parent
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from core import intelligence as ai  # noqa: E402
from core.intelligence import transport  # noqa: E402

checks: list[dict] = []


def record(name, fn):
    t0 = time.perf_counter()
    try:
        value = fn()
        checks.append({"check": name, "ok": True,
                       "seconds": round(time.perf_counter() - t0, 2),
                       "value": value})
    except Exception as e:
        checks.append({"check": name, "ok": False,
                       "seconds": round(time.perf_counter() - t0, 2),
                       "error": f"{type(e).__name__}: {e}"[:300]})


def trimmed(res, n=180):
    return {"ok": res.get("ok"), "provider": res.get("provider"),
            "tier": res.get("tier"), "latency": res.get("latency"),
            "text": (res.get("text") or "")[:n],
            "error": (res.get("error") or "")[:200]}


def english():
    return trimmed(ai.ask("Reply with exactly this token and nothing else: PHASE-H-OK",
                          task="one_shot", timeout_ms=45_000))


def bangla():
    return trimmed(ai.ask("একটি ছোট বাক্যে বাংলায় বলো: তুমি কী করতে পারো?",
                          task="one_shot", timeout_ms=45_000))


def structured():
    value, res = ai.ask_json(
        'Return only JSON: {"status": "ok", "count": 3, "items": ["a", "b"]}',
        task="extraction", timeout_ms=45_000)
    return {"parsed": value, "ok": res.get("ok"),
            "provider": res.get("provider"), "error": (res.get("error") or "")[:160]}


def multistep():
    res = ai.ask("Compute (17 * 23) + 9. Reply with only the final number.",
                 task="reasoning", timeout_ms=45_000)
    return trimmed(res, 60)


def context_followup():
    first = ai.ask("Remember this test code: ZX-41.", task="one_shot",
                   session="phaseh-context", timeout_ms=45_000)
    second = ai.ask("What test code did I just give you? Reply with only the code.",
                    task="one_shot", session="phaseh-context", timeout_ms=45_000)
    return {"first_ok": first.get("ok"), "second_ok": second.get("ok"),
            "second_text": (second.get("text") or "")[:120],
            "provider": second.get("provider")}


def discovery():
    found = ai.discover("check the battery level")
    return [{"id": f["id"], "ready": f.get("ready")} for f in found[:3]]


def tool_execution():
    res = ai.handle("Check the system battery level.", kind="auto",
                    session="phaseh-tool", timeout_ms=60_000)
    return {"ok": res.get("ok"), "chosen": res.get("chosen"),
            "capability": res.get("capability"),
            "verified": res.get("verified"),
            "preview": str(res.get("result") or res.get("text") or "")[:160],
            "error": (res.get("error") or "")[:200]}


def provider_timeout():
    return transport.generate("Say OK.", timeout_ms=1)


def empty_answer():
    with patch("core.gemini.call", return_value=None):
        return transport.generate("Say OK.")


def invalid_credential():
    from core import gemini
    started = time.perf_counter()
    resp = gemini.call("Reply with OK.", key="phaseh-invalid-key-not-a-secret",
                       timeout_ms=20_000)
    return {"answered": resp is not None,
            "seconds": round(time.perf_counter() - started, 2)}


def rate_limit_simulation():
    class RateLimited(Exception):
        pass

    def boom(*a, **k):
        raise RateLimited("429 RESOURCE_EXHAUSTED: simulated for acceptance test")

    with patch("core.gemini.call", side_effect=boom):
        return transport.generate("Say OK.")


def local_only():
    res = ai.ask("Reply with OK.", task="one_shot", local_only=True, timeout_ms=20_000)
    return trimmed(res, 100)


def explicit_provider():
    res = ai.ask("Reply with OK.", task="one_shot",
                 provider="not-configured", timeout_ms=20_000)
    return trimmed(res, 100)


def fallback_simulation():
    calls = {"n": 0}

    def flaky(*a, **k):
        calls["n"] += 1
        if calls["n"] == 1:
            raise RuntimeError("503 unavailable (simulated first rung)")
        raise RuntimeError("429 rate limited (simulated second rung)")

    with patch("core.gemini.call", side_effect=flaky):
        out = transport.generate("Say OK.")
    return {"calls": calls["n"], "out": out}


for name, fn in [
    ("english", english),
    ("bangla", bangla),
    ("structured_json", structured),
    ("multistep_reasoning", multistep),
    ("context_followup", context_followup),
    ("tool_discovery", discovery),
    ("tool_execution_via_handle", tool_execution),
    ("provider_timeout", provider_timeout),
    ("empty_answer_simulated", empty_answer),
    ("invalid_credential", invalid_credential),
    ("rate_limit_simulated", rate_limit_simulation),
    ("local_only", local_only),
    ("explicit_provider", explicit_provider),
    ("fallback_simulated", fallback_simulation),
]:
    record(name, fn)
    print(f"[{checks[-1]['check']}] {checks[-1]['seconds']}s "
          f"{'ok' if checks[-1]['ok'] else 'FAILED'}", flush=True)

Path("tools/_phaseh_evidence").mkdir(parents=True, exist_ok=True)
Path("tools/_phaseh_evidence/live_ai.json").write_text(
    json.dumps(checks, indent=2, ensure_ascii=False, default=str), encoding="utf-8")
print(json.dumps(checks, indent=2, ensure_ascii=False, default=str)[:6000])

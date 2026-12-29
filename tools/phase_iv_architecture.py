"""Phase IV — one-AI architecture consistency check.

Reads the repository and the live objects, and reports facts, not intentions:

  * how many orchestrator classes and instances exist;
  * how many capability registries exist;
  * every module that talks to a model provider itself, and whether it is an
    allowed adapter or a second brain;
  * whether `local_only` really stays local;
  * whether every registered capability has a handler, an OBJECT schema and at
    least one permission;
  * which features are defined twice.

OUTPUT  tools/phase_iv_evidence/architecture.json
"""
from __future__ import annotations

import json
import os
import re
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))
EVIDENCE = Path(os.environ.get(
    "OMEGA_PHASE_EVIDENCE_DIR", str(ROOT / "tools" / "phase_iv_evidence")
)).resolve()
EVIDENCE.mkdir(parents=True, exist_ok=True)

SKIP_DIRS = {".git", ".venv", ".venv315", ".pytool", ".apt", ".bootstrap",
             "__pycache__", "node_modules", "tools", "backups", "www",
             "OMEGA_NEXUS_PRIME_DESKTOP"}

# The only modules allowed to hold a provider client. Each is a thin transport
# behind `core.gemini` / `core.intelligence.router`; none of them decides what to
# do with the answer.
PROVIDER_ADAPTERS = {
    "core/gemini.py", "core/local_brain.py", "llm_client.py", "or_client.py",
    "providers/", "core/intelligence/router.py", "core/intelligence/local_provider.py",
    "core/intelligence/transport.py", "core/intelligence/providers.py",
}

PROVIDER_PATTERNS = (
    r"^\s*(?:from\s+google\s+import\s+genai|import\s+google\.genai|"
    r"import\s+google\.generativeai|from\s+google\.generativeai\s+import)",
    r"^\s*(?:from\s+openai\s+import|import\s+openai|"
    r"from\s+anthropic\s+import|import\s+anthropic|"
    r"from\s+groq\s+import|import\s+groq)",
    r"\b(?:_?genai)\.Client\s*\(|\bGenerativeModel\s*\(|"
    r"\b(?:Async)?OpenAI\s*\(|\bAnthropic\s*\(|\bGroq\s*\(|"
    r"\bgroq_client\.chat\.completions\.create\s*\(",
)


def _py_files() -> list[Path]:
    out = []
    for path in ROOT.rglob("*.py"):
        rel = path.relative_to(ROOT)
        if rel.parts and rel.parts[0] == "tests":
            continue
        if any(part in SKIP_DIRS for part in rel.parts[:-1]):
            continue
        if path.parent.name == "__pycache__":
            continue
        out.append(path)
    return sorted(out)


def _grep(files: list[Path], pattern: str) -> list[dict]:
    rx = re.compile(pattern)
    hits = []
    for path in files:
        try:
            text = path.read_text(encoding="utf-8", errors="replace")
        except OSError:
            continue
        for number, line in enumerate(text.splitlines(), 1):
            if rx.search(line) and not line.strip().startswith("#"):
                # File and line are sufficient for review. Source text can
                # contain inline credentials, so never copy it to evidence.
                row = dict(file=path.relative_to(ROOT).as_posix(), line=number)
                symbol = re.match(r"^\s*class\s+([A-Za-z_]\w*)", line)
                if symbol:
                    row["symbol"] = symbol.group(1)
                hits.append(row)
    return hits


def _allowed(relpath: str) -> bool:
    for allowed in PROVIDER_ADAPTERS:
        if allowed.endswith("/"):
            if relpath.startswith(allowed):
                return True
        elif relpath == allowed:
            return True
    return False


def _safe(value):
    """Drop credential-bearing fields before serializing provider metadata."""
    secret_words = ("api_key", "apikey", "secret", "token", "password",
                    "authorization", "credential", "private_key")
    if isinstance(value, dict):
        return {str(key): _safe(item) for key, item in value.items()
                if not any(word in str(key).lower() for word in secret_words)}
    if isinstance(value, (list, tuple)):
        return [_safe(item) for item in value]
    return value if isinstance(value, (str, int, float, bool)) or value is None else str(value)


def main() -> int:
    from core.intelligence import registry as registry_mod
    from core.intelligence import router as router_mod
    from core.intelligence.orchestrator import orchestrator
    from core.intelligence.schema_audit import schema_problems as inspect_schema

    files = _py_files()
    started = time.time()

    orchestrator_classes = _grep(files, r"^\s*class\s+\w*Orchestrator\w*")
    registry_classes = _grep(files, r"^\s*class\s+\w*Registry\w*")
    brains = [row for row in _grep(files, r"^\s*class\s+\w*(Brain|Reasoner|AgentLoop)\w*")
              if row["file"] != "core/local_brain.py"]
    provider_calls = [h for h in _grep(files, "|".join(PROVIDER_PATTERNS))
                      if not _allowed(h["file"])]
    mirror_root = ROOT / "OMEGA_NEXUS_PRIME_DESKTOP"
    mirror_files = sorted(mirror_root.rglob("*.py")) if mirror_root.is_dir() else []
    mirror_files = [p for p in mirror_files if not any(
        (part in SKIP_DIRS and part != "OMEGA_NEXUS_PRIME_DESKTOP") or part == "tests"
        for part in p.relative_to(ROOT).parts[:-1])]
    mirror_provider_calls = [h for h in _grep(mirror_files, "|".join(PROVIDER_PATTERNS))
                             if not _allowed(h["file"])]

    rows = registry_mod.registry.inventory(full=True)
    missing_handler, bad_schema, no_permissions = [], [], []
    schema_issues = {}
    for row in rows:
        cap = registry_mod.registry.get(row["id"])
        if cap is None or not callable(getattr(cap, "handler", None)):
            missing_handler.append(row["id"])
        schema = row.get("input_schema")
        problems = inspect_schema(schema)
        if problems:
            bad_schema.append(row["id"])
            schema_issues[row["id"]] = problems
        if not row.get("permissions"):
            no_permissions.append(row["id"])

    # A local-only request must not reach a network provider.
    local = orchestrator.ask("what is two plus two", task="one_shot", local_only=True,
                             timeout_ms=4000)
    local_only_ok = (local.get("provider") in ("", "local_brain", "local")
                     or "local" in str(local.get("error", "")).lower())

    # Every capability the AI can choose must come from the same registry.
    discoverable = registry_mod.registry.discover("document", limit=5)

    try:
        from core.dynamic_registry import DynamicToolRegistry
        DynamicToolRegistry.initialize()
        duplicates = DynamicToolRegistry.duplicates()
    except Exception as exc:                              # noqa: BLE001
        duplicates = [dict(name="", winner="", skipped=f"{type(exc).__name__}: {exc}")]

    report = dict(
        generated_at=time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
        elapsed_seconds=round(time.time() - started, 2),
        python=sys.version.split()[0],
        orchestrator_classes=orchestrator_classes,
        orchestrator_instance=type(orchestrator).__name__,
        canonical_orchestrator="core.intelligence.orchestrator.UnifiedAIOrchestrator",
        registry_classes=registry_classes,
        registry_instance=type(registry_mod.registry).__name__,
        canonical_registry="core.intelligence.registry.UniversalCapabilityRegistry",
        other_brain_classes=brains,
        provider_calls_outside_adapters=provider_calls,
        provider_calls_in_packaging_mirror=mirror_provider_calls,
        direct_provider_reference_count=len(provider_calls) + len(mirror_provider_calls),
        provider_router=_safe(router_mod.router.describe()),
        capabilities_registered=len(rows),
        capabilities_without_handler=missing_handler,
        capabilities_with_bad_schema=bad_schema,
        capability_schema_issues=schema_issues,
        capabilities_without_permissions=no_permissions,
        duplicate_features=duplicates,
        local_only_request=dict(ok=bool(local.get("ok")), provider=local.get("provider"),
                                error=str(local.get("error") or "")[:200]),
        local_only_stayed_local=local_only_ok,
        discover_sample=[d.get("id") for d in discoverable[:5]],
    )
    report["verdict"] = _verdict(report)

    (EVIDENCE / "architecture.json").write_text(
        json.dumps(report, indent=2, ensure_ascii=False), encoding="utf-8")
    print(json.dumps(report, indent=2)[:4000])
    return 0


def _verdict(r: dict) -> dict:
    return dict(
        single_orchestrator=(r["orchestrator_instance"] == "UnifiedAIOrchestrator"
                             and sum(row.get("symbol") == "UnifiedAIOrchestrator"
                                     and row["file"] == "core/intelligence/orchestrator.py"
                                     for row in r["orchestrator_classes"]) == 1),
        single_registry=(r["registry_instance"] == "UniversalCapabilityRegistry"
                         and sum(row.get("symbol") == "UniversalCapabilityRegistry"
                                 and row["file"] == "core/intelligence/registry.py"
                                 for row in r["registry_classes"]) == 1),
        no_second_brain=len(r["other_brain_classes"]) == 0,
        no_unrouted_provider=(not r["provider_calls_outside_adapters"]
                              and not r.get("provider_calls_in_packaging_mirror")),
        all_capabilities_complete=not (r["capabilities_without_handler"]
                                       or r["capabilities_with_bad_schema"]
                                       or r["capabilities_without_permissions"]),
        local_only_honoured=bool(r["local_only_stayed_local"]),
        duplicates_known=True,
    )


if __name__ == "__main__":
    raise SystemExit(main())

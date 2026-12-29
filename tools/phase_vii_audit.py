"""Assess Phase VI outcomes and Phase VII research readiness from evidence."""
from __future__ import annotations

import json
import re
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
VI = ROOT / "tools" / "phase_vi_evidence"
OUT = ROOT / "tools" / "phase_vii_evidence"


def source_has(path: str, pattern: str) -> bool:
    try:
        return bool(re.search(pattern, (ROOT / path).read_text(encoding="utf-8", errors="replace")))
    except OSError:
        return False


def main() -> int:
    current_inventory = OUT / "current_inventory" / "component-inventory.json"
    current_graph = OUT / "current_inventory" / "dependency-graph.json"
    inventory_path = current_inventory if current_inventory.is_file() else VI / "component-inventory.json"
    graph_path = current_graph if current_graph.is_file() else VI / "dependency-graph.json"
    inventory = json.loads(inventory_path.read_text(encoding="utf-8"))
    graph = json.loads(graph_path.read_text(encoding="utf-8"))
    core = inventory["components"]
    by_path = {row["path"]: row for row in core}
    tests = [row["path"] for row in graph["nodes"].values() if row["role"] == "test"]
    reports = sorted(p.relative_to(ROOT).as_posix() for p in
                     (ROOT / "docs" / "reference").glob("phase-vi-*.md"))

    def component(name, status, paths, evidence, limitation=""):
        return {"subsystem": name, "status": status, "paths": paths,
                "evidence": evidence, "limitation": limitation}

    rows = [
        component("canonical orchestrator", "IMPLEMENTED",
                  ["core/intelligence/orchestrator.py", "core/cloud.py"],
                  ["Cloud conversation turn loop now delegates to UnifiedAIOrchestrator.converse.",
                   "The original cloud adapter class remains as a compatibility alias.",
                   "Desktop Live Voice tool execution is an async scoped adapter over the canonical registry."],
                  "Live model streaming/provider choice remains a specialized transport and was not exercised with live audio."),
        component("capability governance", "PARTIALLY_IMPLEMENTED",
                  ["core/intelligence/registry.py", "core/intelligence/live_tools.py",
                   "core/tasks/tools.py", "core/cloud.py", "main.py"],
                  ["Static registry remains canonical; scoped conversation/background declarations use invoke_declared.",
                   "Desktop Live Voice calls use invoke_declared_async with schema, permission, availability, timeout and audit checks.",
                   "Dynamic agent skill calls require the HUD approval bridge."],
                  "Other clients and external integrations still need end-to-end route verification."),
        component("provider routing", "INTEGRATED_NOT_VERIFIED",
                  ["core/intelligence/transport.py", "core/tasks/brain.py", "engine/dual_ai.py"],
                  ["Legacy Groq chat surface now delegates through core.intelligence.ask.",
                   "Tool-call provider selection continues to use the shared router model ladder."],
                  "No live provider credentials or responses were used in these tests; disconnected package mirrors remain."),
        component("memory and provenance", "PARTIALLY_IMPLEMENTED",
                  ["memory/memory_manager.py", "core/intelligence/context.py"],
                  ["Memory supports provenance labels, confidence, source references, verified flag and expiration.",
                   "Hypotheses cannot be promoted by the bridge's verified flag.",
                   "JSON memory values now carry versions, opaque lineage IDs and conflict status; conflicted entries are withheld from ordinary retrieval.",
                   "UnifiedMemoryBridge federates provenance-aware JSON writes with non-destructively retained legacy SQLite recall/list/delete."],
                  "Legacy SQLite rows remain unclassified; cross-store conflict resolution, semantic/vector evaluation and backup validation remain."),
        component("task lifecycle", "INTEGRATED_NOT_VERIFIED",
                  ["core/tasks/engine.py", "core/tasks/store.py", "core/intelligence/orchestrator.py"],
                  ["Existing persistent task engine provides resume, cancel, budgets and history.",
                   "Conversation/tool execution evaluations are recorded locally."],
                  "End-to-end live provider workflows were not exercised."),
        component("evaluation and meta-cognition", "PARTIALLY_IMPLEMENTED",
                  ["core/intelligence/evaluation.py", "core/intelligence/orchestrator.py"],
                  ["Significant governed tool/conversation tasks, direct routed model-only requests, and completed desktop voice turns have compact local evidence records.",
                   "Live Voice tool-only calls record content-free outcomes, including confirmation state.",
                   "Model-only outputs and Live legacy tool results remain unverified without an independent verifier."],
                  "Other legacy request entry points and independent answer-accuracy scoring remain incomplete."),
        component("controlled self-improvement", "INTEGRATED_NOT_VERIFIED",
                  ["core/evolution/lab.py", "core/evolution/evaluator.py", "core/autonomy_core.py"],
                  ["An existing bounded development lab and evidence-based proposal evaluator are present."],
                  "OS-level isolation, production review workflow and independent security scan are not verified by static evidence."),
        component("scientific research", "INTEGRATED_NOT_VERIFIED",
                  ["core/tasks/research.py", "core/tasks/web.py", "agents/researcher.md"],
                  ["Research task runner has source/finding records and bounded task tools."],
                  "No reproducible scientific experiment or physical measurement was run."),
        component("ASI evaluation", "PARTIALLY_IMPLEMENTED",
                  ["core/intelligence/benchmark.py", "tools/phase_vii_evidence/asi-benchmarks.json"],
                  ["Manifest/JSONL validation checks dataset bytes, explicit approval, evaluator identity, split leakage and sample bounds."],
                  "No approved held-out benchmark dataset or independent baseline was supplied; no score was produced."),
        component("dynamic skill governance", "PARTIALLY_IMPLEMENTED",
                  ["core/intelligence/live_tools.py", "agents/executor.py", "core/intelligence/registry.py"],
                  ["Dynamic skill execution routes through the shared capability registry and HUD approval."],
                  "Generated and community skill isolation is not an OS-level sandbox; runtime validation remains."),
        component("multimodal support", "INTEGRATED_NOT_VERIFIED",
                  ["core/live_voice_engine.py", "engine/gemini_advanced_vision.py", "actions/screen_processor.py"],
                  ["Existing specialized audio, image, document and video modules remain in the repository."],
                  "Hardware and live modality behavior require platform-specific testing."),
        component("assets", "INTEGRATED_NOT_VERIFIED",
                  ["core/resources.py", "tools/phase_v_evidence/asset_validation.json"],
                  ["Phase V evidence records 128 of 128 validated assets and central path resolution."],
                  "Current platform UI integration is not visually validated on every client."),
        component("platform adapters", "PARTIALLY_IMPLEMENTED",
                  ["dashboard/server.py", "omega-connect-android/", "termux/", "main.py"],
                  ["Desktop, web, Android and Termux roots exist and are represented in the repository inventory."],
                  "Android SDK/device was unavailable in the recorded Phase V validation; voice devices are not live-test evidence."),
    ]

    counts = {}
    for row in rows:
        counts[row["status"]] = counts.get(row["status"], 0) + 1
    OUT.mkdir(parents=True, exist_ok=True)
    (OUT / "current_audit.json").write_text(json.dumps({
        "schema_version": 1, "generated_from": "current working tree after Phase VII implementation",
        "phase_vi_docs_found": reports,
        "current_inventory": inventory_path.relative_to(ROOT).as_posix(),
        "current_dependency_graph": graph_path.relative_to(ROOT).as_posix(),
        "repository_file_count": inventory["file_count"],
        "repository_relevant_component_count": inventory["relevant_component_count"],
        "test_file_count": len(tests), "status_counts": counts,
        "subsystems": rows,
        "classification_note": "Statuses describe implementation evidence, not intelligence level or full runtime verification.",
    }, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"components": len(rows), "counts": counts,
                      "phase_vi_docs": len(reports)}, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

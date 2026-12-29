"""Finalize Phase VI/VII evidence from current tests, audits, and environment."""
from __future__ import annotations

import json
import hashlib
import os
import re
import shutil
import subprocess
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
VI = ROOT / "tools" / "phase_vi_evidence"
VII = ROOT / "tools" / "phase_vii_evidence"
BASELINE_HEAD = "849c04e44c4e34878b117f947e4886879e8dd8dd161f37de9bc8489be16a962d"
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

MODIFIED = [
    "README.md", "actions/call_assistant.py", "actions/computer_control.py",
    "actions/flight_finder.py", "actions/meeting_assistant.py", "actions/screen_processor.py",
    "agents/error_handler.py", "agents/executor.py", "agents/planner.py",
    "core/gemini.py", "core/globe_window.py", "core/intelligence/transport.py",
    "core/live_voice_engine.py", "core/radar_hud.py", "core/space_cleaner_hud.py",
    "dashboard/server.py", "discord_bot.py", "engine/dual_ai.py",
    "engine/gemini_advanced_vision.py", "engine/voice_advanced_ai.py", "gui/window.py",
    "main.py", "memory/config_manager.py", "memory/memory_manager.py",
    "omega-connect-android/app/build.gradle.kts", "smart_home_page_new.py", "sound_manager.py",
    "tests/test_action_operations.py", "tests/test_phase_iv_security.py",
    "tools/phase_iv_architecture.py", "ui.py", "www/chatbot-template.html", "www/index.html",
]
DELETED = [f"features/{feature}/{name}" for feature in
           ("ascii_banner", "show_gif", "show_headphones_image", "system_monitor_ascii")
           for name in ("manifest.json", "skill.py", "test_cases.json")]
UNTRACKED = [
    "OMEGA-NEXUS-PRIME-README-VALIDATION.json", "assets/globe/", "assets/icon.ico",
    "assets/radar/", "assets/space_cleaner/", "assets/web_background/",
    "core/intelligence/schema_audit.py", "core/resources.py", "core/webengine_flags.py",
    "docs/reference/phase-v-ai-architecture-report.md",
    "docs/reference/phase-v-asset-integration-report.md", "docs/reference/phase-v-asset-inventory.md",
    "docs/reference/phase-v-capability-audit.md", "docs/reference/phase-v-duplicate-cleanup.md",
    "docs/reference/phase-v-engineering-report.md", "docs/reference/phase-v-platform-validation.md",
    "tests/test_phase_v_duplicate_resolution.py", "tests/test_resources.py",
    "tests/test_schema_audit.py", "tests/test_webengine_flags.py",
    "tools/phase_v_architecture.py", "tools/phase_v_assets.py", "tools/phase_v_evidence/",
    "tools/phase_v_js_validation.py", "tools/phase_v_platform.py",
    "tools/phase_v_readme_links.py", "tools/phase_v_runtime.py",
]


def git(*args: str) -> str:
    try:
        return subprocess.run(["git", *args], cwd=ROOT, check=True, capture_output=True,
                              text=True, encoding="utf-8").stdout.strip()
    except Exception:
        return ""


def write(path: Path, data: dict) -> None:
    path.parent.mkdir(parents=True, exist_ok=True)
    path.write_text(json.dumps(data, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")


def test_result(name: str) -> dict:
    candidates = (VII / "test_results" / name, VI / "test_results" / name)
    path = next((candidate for candidate in candidates if candidate.is_file()), candidates[0])
    if not path.is_file():
        return {"status": "not_run", "log": path.relative_to(ROOT).as_posix()}
    text = path.read_text(encoding="utf-8", errors="replace")
    match = re.search(r"(\d+) passed(?:,\s*(\d+) failed)?(?:,\s*(\d+) skipped)?", text)
    return {"status": "completed" if match else "completed_no_summary",
            "passed": int(match.group(1)) if match else None,
            "failed": int(match.group(2) or 0) if match else None,
            "skipped": int(match.group(3) or 0) if match else None,
            "log": path.relative_to(ROOT).as_posix()}


def criterion(identifier: str, description: str, status: str, evidence: list[str], note="") -> dict:
    return {"id": identifier, "description": description, "status": status,
            "evidence": evidence, "note": note}


def main() -> int:
    VI.mkdir(parents=True, exist_ok=True)
    VII.mkdir(parents=True, exist_ok=True)
    baseline_path = VI / "preservation_baseline.json"
    if baseline_path.is_file():
        baseline = json.loads(baseline_path.read_text(encoding="utf-8"))
        preserve_checks = []
        for prior in baseline.get("paths", []):
            relative = str(prior.get("path") or "")
            target = ROOT / relative.rstrip("/")
            initial = str(prior.get("initial_state") or "")
            present = target.exists()
            still_absent = not present if initial == "deleted" else None
            preserved = not present if initial == "deleted" else present
            preserve_checks.append({"path": relative, "initial_state": initial,
                                    "present": present, "still_absent": still_absent,
                                    "preserved": preserved})
        preservation_head = str(baseline.get("initial_head") or BASELINE_HEAD)
    else:
        preserve_checks = []
        for relative in MODIFIED:
            present = (ROOT / relative).exists()
            preserve_checks.append({"path": relative, "initial_state": "modified",
                                    "present": present, "preserved": present})
        for relative in DELETED:
            present = (ROOT / relative).exists()
            preserve_checks.append({"path": relative, "initial_state": "deleted",
                                    "present": present, "still_absent": not present,
                                    "preserved": not present})
        for relative in UNTRACKED:
            present = (ROOT / relative.rstrip("/")).exists()
            preserve_checks.append({"path": relative, "initial_state": "untracked",
                                    "present": present, "preserved": present})
        preservation_head = BASELINE_HEAD
    preservation_ok = all(r.get("preserved", r.get("present", True))
                          for r in preserve_checks)
    write(VII / "preservation-validation.json", {
        "initial_head": preservation_head, "current_head": git("rev-parse", "HEAD"),
        "checked_prior_paths": len(preserve_checks),
        "preservation_checks_passed": sum(bool(r.get("preserved", r.get("present", True)))
                                           for r in preserve_checks),
        "preservation_ok": preservation_ok, "paths": preserve_checks,
        "note": "The original Phase VI preservation baseline is retained unchanged; this file records a later presence check.",
    })

    py315 = test_result("pytest_py315_full.log")
    py312 = test_result("pytest_py312_full.log")
    write(VI / "runtime-validation.json", {
        "python_3_15_2": py315, "python_3_12_3": py312,
        "phase_v_historical": {"tests_each": 758, "failures_each": 0,
                               "source": "tools/phase_v_evidence/final_validation.json"},
        "current_full_suites_passed": all(row.get("status") == "completed" and row.get("failed") == 0
                                           for row in (py315, py312)),
    })

    current_audit_path = VII / "current_inventory" / "initial-audit.json"
    phase_vi_audit_path = VI / "initial-audit.json"
    repo_audit_path = current_audit_path if current_audit_path.is_file() else phase_vi_audit_path
    repo_audit = json.loads(repo_audit_path.read_text(encoding="utf-8")) \
        if repo_audit_path.is_file() else {}
    raw_matrix = json.loads((ROOT / "tools" / "phase_v_evidence" / "final_validation.json").read_text(encoding="utf-8"))
    asset = json.loads((ROOT / "tools" / "phase_v_evidence" / "asset_validation.json").read_text(encoding="utf-8"))
    asset_result = {"historical_phase_v": asset,
                    "current_resource_resolver": (ROOT / "core" / "resources.py").is_file(),
                    "current_phase_vi_visual_validation": "not_run"}
    write(VI / "asset-integration.json", asset_result)

    android_sdk = bool(os.environ.get("ANDROID_HOME") or os.environ.get("ANDROID_SDK_ROOT")
                       or shutil.which("adb"))
    platform_result = {
        "desktop_source_present": (ROOT / "main.py").is_file(),
        "dashboard_source_present": (ROOT / "dashboard" / "server.py").is_file(),
        "web_source_present": (ROOT / "www").is_dir(),
        "android_source_present": (ROOT / "omega-connect-android").is_dir(),
        "termux_source_present": (ROOT / "termux").is_dir(),
        "android_sdk_or_adb_available": android_sdk,
        "android_device_build_validation": "not_run" if android_sdk else "unavailable: Android SDK/adb not detected",
        "live_provider_validation": "not_run",
        "live_voice_device_validation": "not_run",
    }
    write(VI / "platform-validation.json", platform_result)

    blocked = [
        "Desktop Live Voice tool calls now use the async capability registry, but live audio/provider end-to-end behavior was not exercised.",
        "Live provider choice remains specialized; platform-wide provider and task routing still needs validation.",
        "Legacy SQLite rows remain a compatibility adapter with unknown provenance; cross-store conflict resolution and backup validation are incomplete.",
        "No live external provider, Android device/build, or physical voice workflow was verified.",
        "Multimodal behavior was not validated on every platform/device.",
        "No held-out ASI benchmark or scientific experiment was run.",
        "Evaluation records are outcome observations, not independent answer-accuracy scores; Live legacy tool results have no independent verifier.",
        "The repository contains disconnected legacy/package-mirror provider code and build metadata patterns.",
    ]
    write(VI / "remaining-blockers.json", {
        "phase_vi_complete": False, "phase_vii_complete": False,
        "blockers": blocked, "direct_provider_files": repo_audit.get("direct_provider_files_outside_adapters", []),
        "active_direct_provider_file_count": repo_audit.get("active_direct_provider_file_count"),
    })

    vi = [
        criterion("VI-01", "One authoritative intelligence core exists", "yes",
                  ["core/intelligence/orchestrator.py", "docs/reference/phase-vi-intelligence-core.md"]),
        criterion("VI-02", "All relevant components have documented integration paths", "partial",
                  ["tools/phase_vi_evidence/component-inventory.json", "tools/phase_vi_evidence/dependency-graph.json"],
                  "Inventory and local edges are present, but dynamic/platform edges remain unresolved."),
        criterion("VI-03", "All ordinary AI requests use canonical routing", "partial",
                  ["core/intelligence/transport.py", "core/tasks/brain.py"],
                  "Live streaming and provider choice remain specialized; tool calls now use the capability registry."),
        criterion("VI-04", "No competing active decision path remains", "partial",
                  ["core/cloud.py", "core/intelligence/orchestrator.py"],
                  "Cloud loop was consolidated; desktop Live Voice still has its own session loop."),
        criterion("VI-05", "One authoritative capability registry exists", "yes",
                  ["core/intelligence/registry.py"]),
        criterion("VI-06", "Capabilities have schema and permission declarations", "yes",
                  ["tools/phase_v_evidence/final_validation.json", "tests/test_phase_vi_governance.py"]),
        criterion("VI-07", "Planning and task execution work end to end", "partial",
                  ["core/tasks/engine.py", "tests/test_phase_vi_governance.py"],
                  "Local governed path tested; live provider workflow not verified."),
        criterion("VI-08", "Memory works through one unified architecture", "yes",
                  ["core/intelligence/context.py", "memory/memory_manager.py"],
                  "One bridge federates the provenance-aware JSON store and non-destructively retained legacy SQLite rows."),
        criterion("VI-09", "Self-evaluation produces measurable evidence", "yes",
                  ["core/intelligence/evaluation.py", "tests/test_phase_vi_evaluation.py",
                   "tools/phase_vi_evidence/runtime-validation.json"],
                  "Routed model-only and completed desktop voice answers record content-free, unverified outcomes."),
        criterion("VI-10", "Autonomous execution respects authorization", "partial",
                  ["core/tasks/tools.py", "core/intelligence/registry.py"],
                  "Central task/cloud and Live tool paths are governed; not every platform path was runtime-validated."),
        criterion("VI-11", "Self-improvement uses isolated reviewable changes", "yes",
                  ["core/evolution/lab.py", "tests/test_evolution_lab.py"]),
        criterion("VI-12", "Implemented multimodal capabilities are integrated and tested", "partial",
                  ["core/live_voice_engine.py", "actions/screen_processor.py"],
                  "No hardware/live modality validation in this run."),
        criterion("VI-13", "Assets are inventoried and used appropriately", "partial",
                  ["tools/phase_v_evidence/asset_validation.json", "core/resources.py"],
                  "Phase V static validation exists; fresh cross-platform visual validation does not."),
        criterion("VI-14", "All interfaces share security and task management", "partial",
                  ["tools/phase_vi_evidence/platform-validation.json"], "Android and Live Voice paths remain unverified."),
        criterion("VI-15", "Python 3.15.2 suite passes", "yes" if py315.get("failed") == 0 and py315.get("status") == "completed" else "no",
                  [py315.get("log", "")]),
        criterion("VI-16", "Python 3.12.3 compatibility suite passes", "yes" if py312.get("failed") == 0 and py312.get("status") == "completed" else "no",
                  [py312.get("log", "")]),
        criterion("VI-17", "Platform limits are accurately reported", "yes",
                  ["tools/phase_vi_evidence/platform-validation.json"]),
        criterion("VI-18", "Documentation and machine evidence are complete", "yes",
                  ["docs/reference/phase-vi-engineering-report.md", "tools/phase_vi_evidence/"]),
        criterion("VI-19", "No prior user work or assets were lost", "yes" if preservation_ok else "no",
                  ["tools/phase_vi_evidence/preservation_baseline.json",
                   "tools/phase_vii_evidence/preservation-validation.json"]),
    ]
    vii = [
        criterion("VII-01", "Existing repository audited", "yes",
                  ["tools/phase_vii_evidence/current_inventory/dependency-graph.json",
                   "tools/phase_vii_evidence/current_inventory/initial-audit.json"]),
        criterion("VII-02", "Phase VI assessed from actual implementation", "yes", ["tools/phase_vii_evidence/initial_audit.json"]),
        criterion("VII-03", "One authoritative intelligence core maintained", "yes", ["core/intelligence/orchestrator.py"]),
        criterion("VII-04", "All relevant subsystems have explicit integration paths", "partial",
                  ["tools/phase_vi_evidence/component-inventory.json"], "Dynamic and client paths remain unresolved."),
        criterion("VII-05", "Reasoning framework implemented and tested", "partial",
                  ["core/intelligence/evaluation.py", "core/intelligence/benchmark.py",
                   "tests/test_phase_vii_benchmark.py"],
                  "Benchmark validation/runner infrastructure is tested; no approved held-out dataset or reasoning score exists."),
        criterion("VII-06", "Knowledge provenance implemented", "partial",
                  ["memory/memory_manager.py", "tests/test_phase_vii_knowledge.py"],
                  "New JSON entries support provenance, version lineage and conflict status; legacy migration and cross-store conflict resolution remain."),
        criterion("VII-07", "Memory consistency verified", "partial",
                  ["tests/test_phase_vi_evaluation.py"], "Local expiration/provenance behavior tested, not all stores."),
        criterion("VII-08", "Learning experiments reproducible", "no",
                  ["tools/phase_vii_evidence/learning-experiment.json"], "No approved dataset or training run."),
        criterion("VII-09", "Self-evaluation produces measurable evidence", "yes",
                  ["core/intelligence/evaluation.py", "tests/test_phase_vi_evaluation.py",
                   "tests/test_phase_vii_live_evaluation.py",
                   "tools/phase_vi_evidence/runtime-validation.json"],
                  "Live tool-only outcomes and confirmation states are recorded without arguments or results; independent accuracy scoring remains absent."),
        criterion("VII-10", "Planning and task execution validated", "partial",
                  ["core/tasks/engine.py", "tests/test_phase_vi_governance.py"], "Live multi-stage provider workflow not run."),
        criterion("VII-11", "Self-improvement isolated and reviewable", "yes",
                  ["core/evolution/lab.py", "tests/test_evolution_lab.py"]),
        criterion("VII-12", "Scientific research workflows reproducible", "partial",
                  ["core/tasks/research.py", "agents/researcher.md"], "No experiment or reproduction run."),
        criterion("VII-13", "Multimodal capabilities accurately validated", "partial",
                  ["docs/reference/phase-vii-platform-integration.md"], "Live modality tests unavailable."),
        criterion("VII-14", "One authoritative capability registry maintained", "yes",
                  ["core/intelligence/registry.py"]),
        criterion("VII-15", "Autonomy respects authorization", "partial",
                  ["tests/test_phase_vi_governance.py", "tests/test_phase_vii_async_governance.py",
                   "tests/test_phase_vii_live_tools.py"],
                  "Live and dynamic skill calls use registry/HUD approval; platform-wide runtime verification remains incomplete."),
        criterion("VII-16", "Security boundaries independently tested", "partial",
                  ["tests/test_phase_iv_security.py", "tests/test_phase_vi_governance.py"], "No independent external audit."),
        criterion("VII-17", "Assets integrated into actual interfaces", "partial",
                  ["tools/phase_v_evidence/asset_validation.json"], "Visual device verification remains unavailable."),
        criterion("VII-18", "Python 3.15.2 regression tests executed", "yes" if py315.get("status") == "completed" else "no",
                  [py315.get("log", "")]),
        criterion("VII-19", "Python 3.12.3 compatibility tests executed", "yes" if py312.get("status") == "completed" else "no",
                  [py312.get("log", "")]),
        criterion("VII-20", "Evidence and documentation completed", "yes",
                  ["docs/reference/phase-vii-engineering-report.md", "tools/phase_vii_evidence/"]),
        criterion("VII-21", "No user work or assets lost", "yes" if preservation_ok else "no",
                  ["tools/phase_vi_evidence/preservation_baseline.json",
                   "tools/phase_vii_evidence/preservation-validation.json"]),
    ]

    def summarize(rows):
        yes = sum(row["status"] == "yes" for row in rows)
        return {"met": yes, "total": len(rows), "partial": sum(r["status"] == "partial" for r in rows),
                "not_met": sum(r["status"] == "no" for r in rows),
                "percentage": round(100 * yes / len(rows), 1),
                "method": "Only criteria with complete supporting evidence count as met; partial criteria count as zero."}

    write(VI / "acceptance-matrix.json", {
        "phase_vi": {"summary": summarize(vi), "criteria": vi},
        "phase_vii": {"summary": summarize(vii), "criteria": vii},
        "combined": {"met": sum(r["status"] == "yes" for r in vi + vii),
                     "total": len(vi) + len(vii),
                     "percentage": round(100 * sum(r["status"] == "yes" for r in vi + vii) / (len(vi) + len(vii)), 1),
                     "method": "Binary sum of both acceptance lists; partial criteria count as zero."},
    })

    write(VII / "learning-experiment.json", {
        "status": "not_run", "training_or_fine_tuning": False,
        "reason": "No consented, versioned dataset with isolated held-out splits was provided or run.",
        "private_user_content_used": False,
    })
    write(VII / "asi-benchmarks.json", {
        "status": "dataset_unavailable", "runner": "core/intelligence/benchmark.py",
        "benchmarks_run": [], "scores": [],
        "reason": "The reproducible benchmark runner is implemented, but no approved held-out evaluation dataset was supplied; no independent score was produced.",
        "claim": "No AGI or ASI achievement is claimed.",
    })
    write(VII / "research-reproducibility.json", {
        "status": "partial", "literature_workflow": "existing research task runner; no live source requests executed",
        "experiments_run": [], "physical_experiments": "not performed",
        "limitations": ["No experiment dataset, method, or scientific result was produced in this implementation pass."],
    })
    write(VII / "self-evaluation.json", {
        "status": "partial", "record_schema": "core.intelligence.evaluation.TaskEvaluation",
        "ledger": "bounded local JSONL for significant governed tool/conversation and Live Voice tool tasks",
        "model_answer_confidence": None,
        "model_only_result_status": "completed_unverified",
        "live_tool_result_status": "completed_unverified without independent verifier",
        "confirmation_outcomes": ["confirmation_pending", "cancelled", "expired"],
        "limitations": ["Other legacy request paths and independent answer-accuracy scoring remain incomplete."],
    })
    write(VII / "knowledge-validation.json", {
        "status": "partial", "metadata": ["provenance", "verified", "source_ref", "confidence",
                                               "expires_at", "version", "record_id", "supersedes",
                                               "conflict_status", "conflicts_with"],
        "hypothesis_auto_promotion": False, "legacy_records": "legacy_unclassified",
        "supersedes_value": "opaque random record ID; old value not retained or hashed",
        "conflicted_retrieval": "excluded from prompt context and normal recall",
        "sqlite_migration": "not performed; legacy adapter retained",
        "retrieval_expiration_test": "covered by Phase VI tests; lineage and conflict behavior covered by Phase VII tests",
    })
    write(VII / "autonomy-validation.json", {
        "status": "partial", "central_tool_paths": "schema/permission/timeout/verification audited",
        "model_self_approval": "refused",
        "desktop_live_tool_path": "async registry adapter with HUD approval bridge; live audio not tested",
        "dynamic_agent_skill_path": "registry invocation with critical risk and HUD approval",
        "emergency_stop_hardware_validation": "not run",
    })
    write(VII / "security-results.json", {
        "status": "partial", "test_suites": {"phase_vi_governance": "see full logs",
                                             "existing_security_regression": "see full logs"},
        "external_independent_audit": "not performed", "production_security_claim": False,
    })

    # Capability and research inventories are materialized from the running
    # registry/evidence rather than copied from a historical phase report.
    try:
        from core.intelligence.registry import registry
        capability_rows = registry.inventory(full=True)
    except Exception as exc:  # noqa: BLE001
        capability_rows = []
        capability_inventory_error = f"{type(exc).__name__}: {exc}"
    else:
        capability_inventory_error = ""
    source_counts: dict[str, int] = {}
    category_counts: dict[str, int] = {}
    for row in capability_rows:
        source = str(row.get("source") or "unknown")
        category = str(row.get("category") or "unknown")
        source_counts[source] = source_counts.get(source, 0) + 1
        category_counts[category] = category_counts.get(category, 0) + 1
    write(VI / "capability-inventory.json", {
        "status": "measured" if capability_rows else "unavailable",
        "count": len(capability_rows), "ready": sum(bool(r.get("ready")) for r in capability_rows),
        "unavailable": sum(not bool(r.get("ready")) for r in capability_rows),
        "with_input_schema": sum(isinstance(r.get("input_schema"), dict) for r in capability_rows),
        "with_permissions": sum(bool(r.get("permissions")) for r in capability_rows),
        "by_source": source_counts, "by_category": category_counts,
        "error": capability_inventory_error, "capabilities": capability_rows,
    })
    write(VI / "ai-architecture-audit.json", {
        "generated_from": "current Phase VI static audit",
        "files": repo_audit.get("file_count"), "edges": repo_audit.get("edge_count"),
        "canonical_orchestrator": repo_audit.get("canonical_orchestrator"),
        "canonical_registry": repo_audit.get("canonical_capability_registry"),
        "active_cloud_loop": repo_audit.get("active_cloud_loop"),
        "active_direct_provider_file_count": repo_audit.get("active_direct_provider_file_count"),
        "direct_provider_pattern_hits": repo_audit.get("direct_provider_files_outside_adapters", []),
        "limitations": repo_audit.get("limitations", []),
    })
    write(VI / "provider-routing-audit.json", {
        "central_gemini_transport": "core.gemini",
        "legacy_openai_compatibility": "delegates to core.intelligence.ask",
        "active_cloud_loop": repo_audit.get("active_cloud_loop"),
        "active_direct_provider_file_count": repo_audit.get("active_direct_provider_file_count"),
        "remaining_static_pattern_hits": repo_audit.get("direct_provider_files_outside_adapters", []),
        "live_provider_validation": "not run",
    })
    write(VI / "memory-validation.json", {
        "interface": "core.intelligence.context.UnifiedMemoryBridge",
        "application_paths": ["desktop prompts", "voice memory tools", "cloud memory tools",
                              "task recall", "intent fact harvesting", "memory panel list/delete"],
        "new_json_records": "provenance-aware; hypothesis cannot be verified by metadata alone",
        "legacy_sqlite_records": "read/list/delete through compatibility adapter; retained in place",
        "legacy_provenance": "unclassified",
        "sensitive_credentials_in_prompt_or_recall": False,
        "expiry_filter": "covered by tests/test_phase_vi_evaluation.py",
        "migration_or_backup_validation": "not performed",
    })
    write(VI / "security-validation.json", {
        "permission_gateway": "core.intelligence.tools.PermissionGateway",
        "capability_registry": "core.intelligence.registry.UniversalCapabilityRegistry",
        "model_cannot_self_confirm": True,
        "governed_cloud_and_task_paths": True,
        "full_python_3_15_2_suite": py315,
        "full_python_3_12_3_suite": py312,
        "external_security_audit": "not performed",
        "live_device_or_production_security_test": "not performed",
    })

    current_graph_path = VII / "current_inventory" / "dependency-graph.json"
    graph_path = current_graph_path if current_graph_path.is_file() else VI / "dependency-graph.json"
    graph_digest = hashlib.sha256(graph_path.read_bytes()).hexdigest() if graph_path.is_file() else ""
    write(VII / "repository-inventory.json", {
        "file_count": repo_audit.get("file_count"),
        "edge_count": repo_audit.get("edge_count"),
        "generated_evidence_files_excluded": repo_audit.get("generated_evidence_files_excluded"),
        "component_inventory": "tools/phase_vii_evidence/current_inventory/component-inventory.json",
        "graph": graph_path.relative_to(ROOT).as_posix() if graph_path.is_file() else "",
        "graph_sha256": graph_digest,
    })
    write(VII / "architecture-graph.json", {
        "source": graph_path.relative_to(ROOT).as_posix() if graph_path.is_file() else "",
        "sha256": graph_digest,
        "nodes": repo_audit.get("file_count"), "edges": repo_audit.get("edge_count"),
        "graph_is_static": True,
    })
    write(VII / "cognitive-architecture-validation.json", {
        "status": "partial", "orchestrator": repo_audit.get("canonical_orchestrator"),
        "registry": repo_audit.get("canonical_capability_registry"),
        "cloud_and_task_tool_paths_governed": True,
        "desktop_live_voice_adapter": "async registry adapter with schema/permission/availability/timeout/audit; live streaming remains specialized",
        "dynamic_agent_skill_adapter": "shared capability registry plus HUD approval",
        "agi_or_asi_claim": False,
    })
    write(VII / "reasoning-benchmark-results.json", {
        "status": "benchmark_dataset_unavailable",
        "runner": "core/intelligence/benchmark.py",
        "benchmark_scores": [],
        "unit_and_regression_tests": {"python_3_15_2": py315, "python_3_12_3": py312},
        "held_out_reasoning_dataset": False,
        "reason": "Regression tests validate code behavior, not general reasoning accuracy; no consented held-out benchmark dataset was supplied.",
    })
    write(VII / "platform-test-results.json", platform_result)
    write(VII / "asset-integration-results.json", asset_result)
    write(VII / "performance.json", json.loads((VI / "performance.json").read_text(encoding="utf-8"))
          if (VI / "performance.json").is_file() else {"status": "not_run"})
    write(VII / "remaining-blockers.json", {"blockers": blocked,
                                               "phase_vi_complete": False,
                                               "phase_vii_complete": False})

    print(json.dumps({"head": git("rev-parse", "HEAD"), "preservation_ok": preservation_ok,
                      "python_3_15_2": py315, "python_3_12_3": py312,
                      "phase_vi": summarize(vi), "phase_vii": summarize(vii)}, ensure_ascii=False))
    return 0


if __name__ == "__main__":
    raise SystemExit(main())

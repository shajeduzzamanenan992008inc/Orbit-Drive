"""Regenerate docs/reference/feature-inventory.md from the live registry.

Run from the project root with the 3.15 venv. It refuses to invent a row: every
capability comes from `registry.inventory(full=True)`, and every action module
comes from the files on disk. The classification table below is the Phase G
audit decision for each module, written by hand from the module's code.
"""
from __future__ import annotations

import ast
from datetime import date
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
sys_path = str(ROOT)
import sys
if sys_path not in sys.path:
    sys.path.insert(0, sys_path)

from core.intelligence.registry import registry  # noqa: E402

# module -> (classification, why)
AUDIT: dict[str, tuple[str, str]] = {
    "adb_apps": ("PLATFORM_UNAVAILABLE", "needs an ADB-connected Android device; enumerates another device's apps"),
    "adb_control": ("HUMAN_ONLY", "sends shell commands to a phone over ADB"),
    "adb_discovery": ("PLATFORM_UNAVAILABLE", "ADB device discovery; no device bridge here"),
    "attention_monitor": ("HUMAN_ONLY", "continuous webcam attention loop, not one operation"),
    "auto_heal_engine": ("HUMAN_ONLY", "patches this project's own source; a model must not self-modify"),
    "background_monitor": ("AI_INTEGRATED_AND_TESTED", "op.monitor.list tested; add/remove need the user"),
    "call_assistant": ("HUMAN_ONLY", "telephony plus a live audio session (documented transport exception)"),
    "calendar_scheduler": ("AI_INTEGRATED_AND_TESTED", "op.calendar.upcoming tested; writes stay human"),
    "calorie_counter": ("UNSUPPORTED", "no registry operation; reachable only by the dispatcher's direct call"),
    "circuit_assembler": ("HUMAN_ONLY", "launches the Circuit HUD window; model call is now canonical"),
    "claude_code_bridge": ("DUPLICATE_OR_DEPRECATED", "external CLI bridge; agents/core/tasks supersede it"),
    "clipboard_processor": ("HUMAN_ONLY", "reads the user's clipboard; privacy-sensitive"),
    "coding_agent": ("HUMAN_ONLY", "bash-only autonomous coding loop"),
    "companion_link": ("PLATFORM_UNAVAILABLE", "native companion transport with no device attached"),
    "daily_briefing": ("UNSUPPORTED", "aggregates signed-in mail/calendar/Instagram; no read-only registry op"),
    "desktop_organizer_mcp": ("HUMAN_ONLY", "moves the user's files; only its preview would be safe"),
    "docx_tools": ("AI_INTEGRATED_AND_TESTED", "op.docs.word executed against a temp file"),
    "game_sentinel": ("PLATFORM_UNAVAILABLE", "Windows game-process monitor with no game running"),
    "geospatial_globe": ("AI_INTEGRATED_BUT_LIVE_UNVERIFIED", "five read-only ops registered; live network not run here"),
    "google_workspace_mcp": ("AI_INTEGRATED_BUT_LIVE_UNVERIFIED", "op.google.workspace needs a signed-in account"),
    "image_generator": ("UNSUPPORTED", "media generation with no registered operation"),
    "instagram_chat": ("HUMAN_ONLY", "daemon that replies inside the user's DMs"),
    "instagram_mcp": ("EXTERNAL_DEPENDENCY_MISSING", "Instagram service credentials are not configured"),
    "link_errors": ("DUPLICATE_OR_DEPRECATED", "shared transport-error helper, not a feature"),
    "meeting_assistant": ("HUMAN_ONLY", "live meeting audio capture and transcription"),
    "mission_control": ("PLATFORM_UNAVAILABLE", "phone-bridge dashboard"),
    "mobile_autopilot": ("PLATFORM_UNAVAILABLE", "phone UI automation through the device bridge"),
    "net_sentinel": ("HUMAN_ONLY", "network scanning; unsafe to expose to a model"),
    "nostr_link": ("PLATFORM_UNAVAILABLE", "phone transport with no relay device"),
    "notion_control": ("AI_INTEGRATED_BUT_LIVE_UNVERIFIED", "op.notion.control needs a Notion token"),
    "office_builder": ("AI_INTEGRATED_AND_TESTED", "op.docs.spreadsheet executed; presentation registered, not run"),
    "office_generator": ("HUMAN_ONLY", "prompt-to-deck pipeline that also opens the result on screen"),
    "omega_connect": ("PLATFORM_UNAVAILABLE", "device link transport"),
    "omega_dev_agent": ("HUMAN_ONLY", "writes project files and runs tools autonomously"),
    "pdf_tools": ("AI_INTEGRATED_AND_TESTED", "op.docs.pdf executed against a temp file"),
    "phone_agent": ("PLATFORM_UNAVAILABLE", "phone bridge; no device attached"),
    "playwright_mcp_client": ("DUPLICATE_OR_DEPRECATED", "MCP browser bridge; browser_control covers it"),
    "ppt_template_workflow": ("UNSUPPORTED", "template-driven deck workflow with no entry point"),
    "proactive": ("HUMAN_ONLY", "background prompting daemon"),
    "pushup_counter": ("HUMAN_ONLY", "continuous webcam exercise loop"),
    "rea_mcp_client": ("DUPLICATE_OR_DEPRECATED", "external REA MCP bridge"),
    "reverse_engineer": ("HUMAN_ONLY", "fetches remote apps and writes project files"),
    "router_control": ("HUMAN_ONLY", "router administration with credentials"),
    "screen_processor": ("HUMAN_ONLY", "live screen/audio vision session (transport exception)"),
    "spotify_controller": ("AI_INTEGRATED_BUT_LIVE_UNVERIFIED", "op.spotify.control needs Spotify credentials"),
    "study_guard": ("HUMAN_ONLY", "camera study loop"),
    "system_diagnostics_mcp": ("AI_INTEGRATED_AND_TESTED", "four telemetry ops executed on this machine"),
    "system_manager": ("AI_INTEGRATED_AND_TESTED", "op.system.health executed; kill_process not registered"),
    "system_monitor": ("AI_INTEGRATED_AND_TESTED", "op.system.metrics executed"),
    "termux_control": ("PLATFORM_UNAVAILABLE", "Termux bridge with no device"),
    "test_action": ("DUPLICATE_OR_DEPRECATED", "test fixture"),
    "unlock_device": ("PLATFORM_UNAVAILABLE", "device bridge"),
    "upload_video": ("HUMAN_ONLY", "publishes to video platforms"),
    "weather_report": ("AI_INTEGRATED_BUT_LIVE_UNVERIFIED", "op.weather.current registered; live network not run"),
}

OP_STATE = {
    "op.system.metrics": "executed in tests",
    "op.system.health": "executed in tests",
    "op.system.diagnostics": "executed in tests",
    "op.system.top_processes": "executed in tests",
    "op.system.battery": "executed in tests",
    "op.system.storage": "executed in tests",
    "op.calendar.upcoming": "executed in tests",
    "op.monitor.list": "executed in tests",
    "op.docs.word": "executed in tests",
    "op.docs.pdf": "executed in tests",
    "op.docs.spreadsheet": "executed in tests",
    "op.docs.presentation": "registered; not executed here",
    "op.monitor.add": "registered; needs the user's confirmation",
    "op.monitor.remove": "registered; needs the user's confirmation",
    "op.geo.geocode": "registered; live network unverified",
    "op.geo.iss": "registered; live network unverified",
    "op.geo.earthquakes": "registered; live network unverified",
    "op.geo.weather": "registered; live network unverified",
    "op.geo.nearby": "registered; live network unverified",
    "op.weather.current": "registered; live network unverified",
    "op.google.workspace": "registered; account not connected here",
    "op.spotify.control": "registered; credentials not configured here",
    "op.notion.control": "registered; credentials not configured here",
}


def module_audit_rows() -> list[tuple[str, str, str, str]]:
    import re
    rows = []
    for path in sorted((ROOT / "actions").glob("*.py")):
        if path.name == "__init__.py":
            continue
        tree = ast.parse(path.read_text(encoding="utf-8", errors="replace"))
        has_tool = any(
            (isinstance(n, ast.Assign) and
             getattr(n.targets[0], "id", None) == "TOOL") or
            (isinstance(n, ast.AnnAssign) and getattr(n.target, "id", None) == "TOOL")
            for n in tree.body
        )
        if has_tool:
            continue
        doc = (ast.get_docstring(tree) or "").strip().splitlines()
        summary = doc[0].strip() if doc else ""
        summary = re.sub(r"\s+", " ", summary)[:90]
        classification, why = AUDIT.get(
            path.stem, ("UNSUPPORTED", "not audited — fix this table"))
        rows.append((path.stem, summary or "(no docstring)", classification, why))
    return rows


def main() -> None:
    registry.ensure_loaded(full=True)
    rows = registry.inventory(full=True)
    ops = [r for r in rows if r["source"] == "operation"]
    modules = module_audit_rows()
    counts: dict[str, int] = {}
    for _stem, _summary, classification, _why in modules:
        counts[classification] = counts.get(classification, 0) + 1
    verified_ops = [r for r in ops if OP_STATE.get(r["id"]) == "executed in tests"]

    out: list[str] = []
    add = out.append
    add("# Feature inventory\n")
    add(f"Status: generated from the live capability registry on {date.today().isoformat()} "
        f"with Python 3.15.2 (`registry.inventory(full=True)` plus an AST audit of "
        f"`actions/*.py`).\n")
    add("This file is evidence, not a scoreboard. A row exists because the code and the "
        "registry agree it does; a capability counts as integrated only when its real "
        "handler ran in a test.\n")

    add("## Totals\n")
    add("| Measure | Count |")
    add("|---|---|")
    add(f"| Registered capabilities | **{len(rows)}** |")
    add(f"| Ready now in this process | **{sum(1 for r in rows if r['ready'])}** |")
    add(f"| Unavailable now | **{sum(1 for r in rows if not r['ready'])}** |")
    add(f"| Phase G operations registered | **{len(ops)}** |")
    add(f"| Phase G operations executed for real | **{len(verified_ops)}** |")
    add(f"| Action modules audited in Phase G | **{len(modules)}** |")
    add(f"| Sources | " + ", ".join(
        f"{s} {n}" for s, n in sorted(
            {src: sum(1 for r in rows if r["source"] == src) for src in
             {r["source"] for r in rows}}.items())) + " |")
    add("")

    add("### Where the 54 audited modules stand\n")
    add("| Classification | Modules |")
    add("|---|---|")
    for name in ("AI_INTEGRATED_AND_TESTED", "AI_INTEGRATED_BUT_LIVE_UNVERIFIED",
                 "REGISTERED_BUT_EXECUTION_UNVERIFIED", "HUMAN_ONLY",
                 "PLATFORM_UNAVAILABLE", "EXTERNAL_DEPENDENCY_MISSING",
                 "UNSUPPORTED", "DUPLICATE_OR_DEPRECATED"):
        add(f"| `{name}` | {counts.get(name, 0)} |")
    add("")
    add("\"Available now\" is the capability's own availability check at generation "
        "time, not proof that an external service answers. Registry size is not "
        "completion; the tables below separate registration from execution.\n")

    add("## How to read a row\n")
    add("- **Capability** — the id passed to `ai.invoke(id, args)`.")
    add("- **Permissions** — classes the caller needs "
        "([Permissions and safety](../security/permissions.md)).")
    add("- **Source** — `action`/`plugin` comes from a `TOOL` declaration through the "
        "tool bridge; `operation` is a Phase G declaration in "
        "`core/intelligence/operations.py`.")
    add("- **Ready now** — the availability check described in "
        "[Capability registry](../architecture/capability-registry.md).\n")

    add("## Phase G operations\n")
    add("| Capability | Module | Permissions | Confirmation | Test evidence |")
    add("|---|---|---|---|---|")
    cap_by_id = {r["id"]: r for r in rows}
    for op in ops:
        cap = cap_by_id[op["id"]]
        confirm = "human always" if cap.get("confirm_always") else "policy"
        module = (cap.get("tags") or ["?"])[0]
        add(f"| `{op['id']}` | `actions/{module}.py` | {', '.join(cap['permissions'])} | "
            f"{confirm} | {OP_STATE.get(op['id'], 'unrecorded')} |")
    add("")

    add("## Action module audit (54 modules without a `TOOL` declaration)\n")
    add("| Module | What it is | Classification | Why it is not model-callable (or what is) |")
    add("|---|---|---|---|")
    for stem, summary, classification, why in modules:
        add(f"| `actions/{stem}.py` | {summary} | `{classification}` | {why} |")
    add("")
    add("`UNSUPPORTED` here means \"no capability in this build\", not \"broken\". Those "
        "modules still run where the desktop layer or the intent dispatcher calls them; "
        "what they lack is a typed, permission-checked registry operation. Adding one is "
        "the documented path (see [Tool development](../development/tool-development.md)).\n")

    add("## Registered capabilities\n")
    by_category: dict[str, list[dict]] = {}
    for row in rows:
        by_category.setdefault(row["category"], []).append(row)
    for category in sorted(by_category):
        entries = by_category[category]
        add(f"### {category} ({len(entries)})\n")
        add("| Capability | What it does | Permissions | Source | Ready |")
        add("|---|---|---|---|---|")
        for row in sorted(entries, key=lambda r: r["id"]):
            desc = (row.get("description") or "").replace("|", "/")[:110]
            add(f"| `{row['id']}` | {desc} | {', '.join(row['permissions'])} | "
                f"{row['source']} | {'yes' if row['ready'] else 'no'} |")
        add("")

    add("## Handlers exercised for real\n")
    add("| Capability | Evidence |")
    add("|---|---|")
    for op in verified_ops:
        add(f"| `{op['id']}` | `tests/test_action_operations.py` — real module function, "
            f"real payload verified |")
    add("| Phase F core rows | `tests/test_capability_registry.py` — status, memory round "
        "trip, audit chain, backup listing, skill protocol, directory listing |")
    add("")

    add("## Remaining direct provider calls\n")
    add("Two kinds remain, both deliberate:\n")
    add("1. **Live transports** — a long-lived session cannot be a request/response call. "
        "These construct an SDK client directly: "
        "`actions/call_assistant.py` (call audio), `actions/meeting_assistant.py` "
        "(meeting audio), `actions/screen_processor.py` (live vision/audio). "
        "`core/live_voice_engine.py` is the app's own voice engine and is not a feature "
        "client. Every other feature module now goes through "
        "`core/intelligence/transport.py`, which routes to `core.gemini`'s single ladder.")
    add("2. **The canonical layer itself** — `core/gemini.py` builds clients on purpose; "
        "that is the one place allowed to.\n")
    add("`transport.py` does not choose tools or permissions and is not a second brain: "
        "it calls `core.gemini.call` and normalises the answer.\n")

    add("## Other trees\n")
    add("| Tree | What it is | AI-reachable |")
    add("|---|---|---|")
    add("| `engine/` (35 modules) | Earlier command layer | No. Not imported by the desktop runtime |")
    add("| `OMEGA_NEXUS_PRIME_DESKTOP/` | Earlier desktop build | No. Distribution copy |")
    add("| `linux/stage/` | Earlier Linux staging tree | No. Distribution copy |")
    add("| `gui/` (10 modules) | PyQt6 widgets | No. A client of the intelligence layer |")
    add("| `dashboard/` | Mobile-connect HTTP/WebSocket server | Indirectly, through the desktop runtime |")
    add("| `memory/` | Memory store and configuration | Through `memory.*` capabilities |")
    add("| `agents/` | Agent profiles and the task engine | Through `agent.*` capabilities |")
    add("")

    add("## Known limitations\n")
    add("- Fast intent handling in `main.py` and the dashboard still has host-side paths "
        "for meeting mode, vision and device actions that do not all pass through the "
        "capability registry. App launch and media-control intents now use registered "
        "capabilities and preserve the authenticated human-versus-model source. The "
        "remaining dispatch paths need a separate authorization audit.")
    add("- No account-backed service was tested live (Google, Notion, Spotify). Their "
        "operations report `unavailable` with the reason.")
    add("- Network lookups (ISS, earthquakes, weather, nearby places) are registered and "
        "schema-tested; their live answers were not part of the suite.")
    add("- `op.docs.presentation` is registered but was not executed, so it is not counted "
        "as tested.")
    add("- GUI and voice behaviour were not exercised by the suite; `main.py --check` only "
        "proves imports and wiring.")
    add("")
    add("A module existing in `engine/`, `OMEGA_NEXUS_PRIME_DESKTOP/` or `linux/stage/` is "
        "not evidence of a working feature in this build.\n")

    target = ROOT / "docs/reference/feature-inventory.md"
    target.write_text("\n".join(out) + "\n", encoding="utf-8")
    print(f"wrote {target} ({len(rows)} capabilities, {len(ops)} operations, "
          f"{len(modules)} audited modules)")


if __name__ == "__main__":
    main()

"""Write a static capability-contract audit without probing live services."""
from __future__ import annotations

import argparse
import json
import platform
import sys
from collections import Counter
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from core.intelligence.registry import registry  # noqa: E402


def audit() -> dict:
    registry.ensure_loaded(full=True)
    capabilities = registry.all(full=True)
    rows = [cap.to_dict() for cap in capabilities]
    defects = []
    for cap, row in zip(capabilities, rows):
        missing = [key for key in (
            "id", "name", "description", "input_schema", "output_schema",
            "permissions", "timeout", "risk_classification", "platform",
            "supports_cancellation", "audit_required",
        ) if key not in row]
        if missing:
            defects.append({"id": cap.id, "missing_fields": missing})
        if not callable(cap.handler):
            defects.append({"id": cap.id, "error": "handler is not callable"})
        if not isinstance(cap.input_schema, dict) or not isinstance(cap.output_schema, dict):
            defects.append({"id": cap.id, "error": "schemas must be objects"})
        if not cap.permissions or cap.timeout <= 0:
            defects.append({"id": cap.id, "error": "permission or timeout contract is invalid"})
    return {
        "python": platform.python_version(),
        "scope": "All statically registered capabilities after full source discovery; no live availability probes.",
        "count": len(rows),
        "by_source": dict(sorted(Counter(row["source"] for row in rows).items())),
        "by_category": dict(sorted(Counter(row["category"] for row in rows).items())),
        "with_cancellation_support": sum(bool(row["supports_cancellation"]) for row in rows),
        "with_audit_required": sum(bool(row["audit_required"]) for row in rows),
        "required_metadata_defects": defects,
        "live_availability_checked": False,
        "capabilities": rows,
    }


def main() -> None:
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    result = audit()
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, indent=2, ensure_ascii=False) + "\n",
                           encoding="utf-8")
    print(json.dumps({key: result[key] for key in (
        "python", "count", "by_source", "required_metadata_defects",
        "live_availability_checked")}))
    if result["required_metadata_defects"]:
        raise SystemExit(1)


if __name__ == "__main__":
    main()

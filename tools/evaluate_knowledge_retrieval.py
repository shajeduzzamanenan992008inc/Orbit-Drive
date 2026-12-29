"""Evaluate local lexical retrieval on a small, synthetic fixture."""
from __future__ import annotations

import argparse
import hashlib
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from core.intelligence.knowledge_index import KnowledgeIndex


def fixture() -> tuple[list[dict], list[dict]]:
    rows = [
        ("a", "atlas", "Atlas uses copper tubing"),
        ("b", "birch", "Birch uses steel tubing"),
        ("c", "cedar", "Cedar has a solar panel"),
        ("d", "delta", "Delta stores temperature readings"),
        ("e", "শহর", "প্রকল্পের শহর ঢাকা"),
        ("f", "budget", "Atlas budget is 120 units"),
        ("g", "garden", "Garden uses a water pump"),
        ("h", "harbor", "Harbor has a weather station"),
    ]
    cases = [("copper tubing", ["a"]), ("steel tubing", ["b"]),
             ("solar panel", ["c"]), ("temperature readings", ["d"]),
             ("শহর ঢাকা", ["e"]), ("Atlas budget", ["f"]),
             ("water pump", ["g"]), ("weather station", ["h"]),
             ("tubing", ["a", "b"]), ("tubing copper", ["a"]),
             ("budget for Atlas", ["f"]), ("ঢাকা শহর", ["e"]),
             ("station weather", ["h"]), ("solar Cedar", ["c"]),
             ("metal tubing", ["a", "b"]), ("photovoltaic", ["c"])]
    records = [{"record_id": rid, "category": "projects", "key": key, "value": value}
               for rid, key, value in rows]
    return records, [{"query": q, "relevant": ids} for q, ids in cases]


def evaluate(records: list[dict], cases: list[dict], ranker, k: int = 3) -> dict:
    details = []
    for case in cases:
        ranked = ranker(case["query"])[:k]
        relevant = set(case["relevant"])
        hits = relevant.intersection(ranked)
        first = next((i for i, rid in enumerate(ranked, 1) if rid in relevant), None)
        details.append({"query": case["query"], "relevant": sorted(relevant), "ranked": ranked,
                        "recall": len(hits) / len(relevant) if relevant else 0,
                        "reciprocal_rank": 1 / first if first else 0})
    return {"recall_at_k": sum(r["recall"] for r in details) / len(details) if details else None,
            "mean_reciprocal_rank_at_k": sum(r["reciprocal_rank"] for r in details) / len(details) if details else None,
            "cases": details}


def run() -> dict:
    records, cases = fixture()
    index = KnowledgeIndex(records, now=0)

    def baseline(query):
        query = query.casefold()
        return [r["record_id"] for r in records
                if query in (r["key"] + " " + r["value"]).casefold()]

    def candidate(query):
        return [r["record"]["record_id"] for r in index.search(query, limit=3)]

    raw = json.dumps([records, cases], sort_keys=True, ensure_ascii=False).encode("utf-8")
    return {"fixture_version": 1, "fixture_sha256": hashlib.sha256(raw).hexdigest(), "k": 3,
            "baseline": "Whole-query substring in key or value, in fixture order.",
            "candidate": "KnowledgeIndex lexical ranking.", "sample_count": len(cases),
            "baseline_results": evaluate(records, cases, baseline),
            "candidate_results": evaluate(records, cases, candidate),
            "limitations": ["Small author-created synthetic fixture.",
                            "No independent held-out corpus or semantic retrieval evaluation."]}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    result = run()
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(result, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")
    print(json.dumps({"samples": result["sample_count"],
                      "baseline_recall": result["baseline_results"]["recall_at_k"],
                      "candidate_recall": result["candidate_results"]["recall_at_k"]}))


if __name__ == "__main__":
    main()

"""Record reproducible textbook-model calculations and their assumptions."""
from __future__ import annotations

import argparse
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[1]
if str(ROOT) not in sys.path:
    sys.path.insert(0, str(ROOT))

from core.intelligence import calculate_science, science_models

EXAMPLES = {
    "kinetic_energy": {"mass_kg": 30, "speed_m_s": 0.5},
    "ideal_gas_pressure": {"amount_mol": 1, "temperature_k": 273.15, "volume_m3": 0.02241396954},
    "circular_orbit": {"mu_m3_s2": 398601.2e9, "radius_m": 6778e3},
    "resistor_power": {"current_a": 2, "resistance_ohm": 3},
}


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--output", type=Path, required=True)
    args = parser.parse_args()
    models = science_models()
    results = [{"model": name, "schema": models[name], "result": calculate_science(name, inputs)}
               for name, inputs in EXAMPLES.items()]
    data = {"scope": "Textbook and illustrative inputs; no physical measurements were performed.",
            "examples": results}
    args.output.parent.mkdir(parents=True, exist_ok=True)
    args.output.write_text(json.dumps(data, indent=2, ensure_ascii=False, allow_nan=False) + "\n", encoding="utf-8")
    print(f"Recorded {len(results)} scientific model examples.")
    if not all(row["result"]["ok"] for row in results):
        raise SystemExit(1)


if __name__ == "__main__":
    main()

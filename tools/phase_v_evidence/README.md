# Phase V evidence index

Evidence was generated on 17 December 2026 and is kept separate from Phase IV evidence. Repository paths inside the asset inventory are relative to the checkout. No API keys or secret values are intentionally recorded.

| File | Scope |
|---|---|
| [`asset_inventory.json`](asset_inventory.json) | Resource roots, discovered paths, hashes, categories, static integration references, and duplicates |
| [`asset_validation.json`](asset_validation.json) | Format and local-reference validation results |
| [`javascript_syntax.json`](javascript_syntax.json) | Syntax check for inline and nearby local JavaScript in the four root HUD/background pages |
| [`readme_links.json`](readme_links.json) | Current README local link and anchor check |
| [`architecture.json`](architecture.json) | Current canonical class, provider-call-site, schema, permission, duplicate, and local-only audit |
| [`git_state.json`](git_state.json) | Start/end HEAD, branch, preserved initial files, and final working-tree state |
| [`final_validation.json`](final_validation.json) | Consolidated checks for assets, links, architecture, capabilities, suites, platform, performance, and preservation |
| [`capabilities.json`](capabilities.json) | Current static registry audit beside dated per-capability historical execution statuses |
| [`platform.json`](platform.json) | Current read-only desktop/platform preflight and platform availability |
| [`security.json`](security.json) | Current test-backed security summary and scoped limitations |
| [`performance.json`](performance.json) | Measurements taken in this Phase V environment; fields without a live provider are recorded as unavailable |
| [`test_results/`](test_results/) | Python 3.12.3 and Python 3.15.2 complete pytest logs and JUnit XML, plus targeted evidence |
| [`end_to_end.json`](end_to_end.json) | Current end-to-end workflow execution (10 workflows passed) |
| [`capability_execution.json`](capability_execution.json) | Current per-capability classifications and real safe probe results |

## Reproduction

From the repository root, use Python 3.15.2 for:

```powershell
python tools/phase_v_assets.py
python tools/phase_v_js_validation.py
python tools/phase_v_readme_links.py
python tools/phase_v_architecture.py
python tools/phase_v_platform.py
python tools/phase_v_runtime.py capabilities
python tools/phase_v_runtime.py end-to-end
python tools/phase_v_runtime.py performance
python -m pytest -q
```

The Python 3.12.3 suite was run from a separate compatibility environment. See the exact command/output and runtime versions in `test_results/`.

The final full-suite results are 758/758 passing under each interpreter. The first Python 3.12.3 run recorded one stale duplicate-feature expectation; that test was updated to assert the Phase V single-implementation rule, and the complete suite was rerun successfully. `pytest_py312_initial.*` preserves that initial result.

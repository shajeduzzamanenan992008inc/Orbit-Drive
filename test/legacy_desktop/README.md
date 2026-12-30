# Legacy Desktop Scripts (Archived, Unskipped)

These 9 files were moved out of `test/tools/` to separate historical Windows/desktop scripts (from the earlier `OMEGA NEXUS PRIME` iteration) from genuine Android Orbit-Drive tests. None of them are skipped, mocked, or disabled; every file is preserved verbatim.

| Directory | File | Category | Status / Exact Root Cause |
| --- | --- | --- | --- |
| `interactive/` | `test_error.py` | Interactive manual experiment | Calls `input()` at import time; deliberate `NameError: xyz` |
| `interactive/` | `test_error_code.py` | Interactive manual experiment | Calls `input()` at import time; deliberate `NameError: zcsbskbum` |
| `interactive/` | `test_gemini_url.py` | Interactive manual experiment | Calls `webbrowser.open()` at import time |
| `network/` | `test_image.py` | Network-dependent script | Requires `requests`; hits `image.pollinations.ai` and writes `test_cat.jpg` |
| `windows_manual/` | `test_gpt4all.py` | Windows desktop check | Looks for `C:\Users\Hp\AppData\Local\nomic.ai\GPT4All`; returns `False` instead of asserting |
| `broken_imports/` | `test_local_brain.py` | Broken desktop import | Imports deleted `core.local_brain` and runs at import time |
| `broken_imports/` | `test_presentation.py` | Broken desktop import | Imports `engine.dual_ai` (requires desktop `pyautogui`) |
| `broken_imports/` | `test_self_heal.py` | Broken desktop import | Imports deleted `actions.auto_heal_engine`, `actions.test_action`, `core.learned_rules` |
| `broken_imports/` | `test_sensorium_live.py` | Broken desktop import | Imports deleted `core.sensorium`, `actions.attention_monitor`, `pythoncom`, `win32com.client` |

## Execution Policy

- Run genuine Orbit-Drive bridge tests with:
  ```bash
  python3 -m pytest test/test_orbitdrive_listener.py test/test_shutdown.py test/test_visual_flow.py test/test_voice_isolation.py -v
  ```
- Running `python3 -m pytest test/ -v` without exclusions intentionally surfaces the 7 collection errors above rather than hiding them in a hidden config file.

# Contributing to Orbit-Drive

Thank you for contributing to Orbit-Drive.

## Branding Standard

- Official project name: **Orbit-Drive**
- Android namespace: `ai.orbitdrive.agent`
- Android application ID: `ai.orbitdrive`
- Prefer `ORBITDRIVE_*` for new environment variables, script names, and identifiers. Legacy `SKYDIVE_*` or `jarvis` strings should only be preserved where backward compatibility requires them (e.g., stored preference keys, voice wake-word aliases, or historical changelog records).

## Project Layout Rules

- Place Android application code under `app/src/main/java/ai/orbitdrive/agent/`.
- Place Android unit/Robolectric tests under `app/src/test/java/ai/orbitdrive/agent/` (required by Gradle).
- Place standalone Python and shell tests under `test/`.
- Do not commit secrets, API keys, `.env` files, or release keystores.

## Local Checks Before Submitting a PR

1. Python listener tests:
   ```bash
   python3 -m unittest discover -s test -p "test_*.py" -v
   ```
2. Android debug build:
   ```bash
   ./gradlew :app:assembleDebug
   ```
3. Android local unit tests:
   ```bash
   ./gradlew :app:testDebugUnitTest
   ```
4. Shell syntax check (when editing `.sh` scripts):
   ```bash
   bash -n pair_antigem_all_agents.sh server/setup_antigem_autostart.sh test/test_orbitdrive_mcp.sh
   ```

Please keep changes focused, preserve existing user-facing behavior unless intentionally changing it, and follow the [Code of Conduct](CODE_OF_CONDUCT.md).

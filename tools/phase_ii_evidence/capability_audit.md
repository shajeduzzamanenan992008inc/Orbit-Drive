# Phase II capability audit (generated)

Generated 2026-12-10T17:56:05Z on Python 3.12.3.
Total rows: **95**. Verified by real execution: **28**.

| Status | Count |
|---|---|
| DISCOVERABLE_ONLY | 63 |
| UNAVAILABLE | 4 |
| VERIFIED | 28 |

| Capability | Source | Module | Status | Ready | Execution |
|---|---|---|---|---|---|
| `tool.action.background_tasks` | action | `actions/background_tasks.py` | DISCOVERABLE_ONLY | True | - |
| `tool.action.browser_control` | action | `actions/browser_control.py` | DISCOVERABLE_ONLY | True | - |
| `tool.action.code_helper` | action | `actions/code_helper.py` | DISCOVERABLE_ONLY | True | - |
| `tool.action.computer_control` | action | `actions/computer_control.py` | DISCOVERABLE_ONLY | True | - |
| `tool.action.computer_settings` | action | `actions/computer_settings.py` | DISCOVERABLE_ONLY | True | - |
| `tool.action.desktop_control` | action | `actions/desktop_control.py` | DISCOVERABLE_ONLY | True | - |
| `tool.action.dev_agent` | action | `actions/dev_agent.py` | DISCOVERABLE_ONLY | True | - |
| `tool.action.file_controller` | action | `actions/file_controller.py` | VERIFIED | True | ok |
| `tool.action.file_processor` | action | `actions/file_processor.py` | DISCOVERABLE_ONLY | True | - |
| `tool.action.flight_finder` | action | `actions/flight_finder.py` | DISCOVERABLE_ONLY | True | - |
| `tool.action.game_updater` | action | `actions/game_updater.py` | DISCOVERABLE_ONLY | True | - |
| `tool.action.open_app` | action | `actions/open_app.py` | DISCOVERABLE_ONLY | True | - |
| `tool.action.reminder` | action | `actions/reminder.py` | DISCOVERABLE_ONLY | True | - |
| `tool.action.routines` | action | `actions/routines.py` | DISCOVERABLE_ONLY | True | - |
| `tool.action.send_message` | action | `actions/send_message.py` | DISCOVERABLE_ONLY | True | - |
| `tool.action.video_player` | action | `actions/video_player.py` | DISCOVERABLE_ONLY | True | - |
| `tool.action.web_search` | action | `actions/web_search.py` | DISCOVERABLE_ONLY | True | - |
| `tool.action.youtube_video` | action | `actions/youtube_video.py` | DISCOVERABLE_ONLY | True | - |
| `agent.general` | agent | `agents/general.md` | DISCOVERABLE_ONLY | True | - |
| `agent.researcher` | agent | `agents/researcher.md` | DISCOVERABLE_ONLY | True | - |
| `agent.task.cancel` | core | `core/intelligence/registry.py` | DISCOVERABLE_ONLY | True | - |
| `agent.task.status` | core | `core/intelligence/registry.py` | DISCOVERABLE_ONLY | True | - |
| `agent.tasks` | core | `core/intelligence/registry.py` | VERIFIED | True | ok |
| `automation.routines` | core | `core/intelligence/registry.py` | UNAVAILABLE | False | - |
| `backup.create` | core | `core/intelligence/registry.py` | DISCOVERABLE_ONLY | True | - |
| `backup.list` | core | `core/intelligence/registry.py` | VERIFIED | True | ok |
| `backup.status` | core | `core/intelligence/registry.py` | VERIFIED | True | ok |
| `op.calendar.upcoming` | operation | `core.intelligence.operations` | VERIFIED | True | ok |
| `op.docs.pdf` | operation | `core.intelligence.operations` | VERIFIED | True | ok |
| `op.docs.presentation` | operation | `core.intelligence.operations` | VERIFIED | True | ok |
| `op.docs.spreadsheet` | operation | `core.intelligence.operations` | VERIFIED | True | ok |
| `op.docs.word` | operation | `core.intelligence.operations` | VERIFIED | True | ok |
| `feature.ascii_banner` | feature | `features/ascii_banner.py` | DISCOVERABLE_ONLY | True | - |
| `feature.check_current_stock_prices` | feature | `features/check_current_stock_prices.py` | DISCOVERABLE_ONLY | True | - |
| `feature.circuit_schematic` | feature | `features/circuit_schematic.py` | DISCOVERABLE_ONLY | True | - |
| `feature.crypto_live_price` | feature | `features/crypto_live_price.py` | DISCOVERABLE_ONLY | True | - |
| `feature.flights_specific_area` | feature | `features/flights_specific_area.py` | DISCOVERABLE_ONLY | True | - |
| `feature.flowstate` | feature | `features/flowstate.py` | DISCOVERABLE_ONLY | True | - |
| `feature.game_sentinel` | feature | `features/game_sentinel.py` | DISCOVERABLE_ONLY | True | - |
| `feature.internet_speed_test` | feature | `features/internet_speed_test.py` | DISCOVERABLE_ONLY | True | - |
| `feature.live_cricket_scores` | feature | `features/live_cricket_scores.py` | DISCOVERABLE_ONLY | True | - |
| `feature.make_stickman_dance_when` | feature | `features/make_stickman_dance_when.py` | DISCOVERABLE_ONLY | True | - |
| `feature.market_analysis` | feature | `features/market_analysis.py` | DISCOVERABLE_ONLY | True | - |
| `feature.net_sentinel` | feature | `features/net_sentinel.py` | DISCOVERABLE_ONLY | True | - |
| `feature.shopping_agent` | feature | `features/shopping_agent.py` | DISCOVERABLE_ONLY | True | - |
| `feature.show_gif` | feature | `features/show_gif.py` | DISCOVERABLE_ONLY | True | - |
| `feature.show_headphones_image` | feature | `features/show_headphones_image.py` | DISCOVERABLE_ONLY | True | - |
| `feature.spotify_mcp` | feature | `features/spotify_mcp.py` | DISCOVERABLE_ONLY | True | - |
| `feature.study_guard` | feature | `features/study_guard.py` | DISCOVERABLE_ONLY | True | - |
| `feature.system_monitor_ascii` | feature | `features/system_monitor_ascii.py` | DISCOVERABLE_ONLY | True | - |
| `feature.tests_my_internet_speed` | feature | `features/tests_my_internet_speed.py` | DISCOVERABLE_ONLY | True | - |
| `feature.tracks_international_space_station` | feature | `features/tracks_international_space_station.py` | DISCOVERABLE_ONLY | True | - |
| `op.geo.earthquakes` | operation | `core.intelligence.operations` | VERIFIED | True | ok |
| `op.geo.geocode` | operation | `core.intelligence.operations` | DISCOVERABLE_ONLY | True | - |
| `op.geo.iss` | operation | `core.intelligence.operations` | VERIFIED | True | ok |
| `op.geo.nearby` | operation | `core.intelligence.operations` | DISCOVERABLE_ONLY | True | - |
| `op.geo.weather` | operation | `core.intelligence.operations` | DISCOVERABLE_ONLY | True | - |
| `ai.capabilities` | core | `core/intelligence/registry.py` | DISCOVERABLE_ONLY | True | - |
| `ai.routing` | core | `core/intelligence/registry.py` | VERIFIED | True | ok |
| `ai.status` | core | `core/intelligence/registry.py` | VERIFIED | True | ok |
| `models.local` | core | `core/intelligence/registry.py` | VERIFIED | True | ok |
| `op.spotify.control` | operation | `core.intelligence.operations` | UNAVAILABLE | False | - |
| `memory.forget` | core | `core/intelligence/registry.py` | DISCOVERABLE_ONLY | True | - |
| `memory.list` | core | `core/intelligence/registry.py` | VERIFIED | True | ok |
| `memory.recall` | core | `core/intelligence/registry.py` | VERIFIED | True | ok |
| `memory.remember` | core | `core/intelligence/registry.py` | DISCOVERABLE_ONLY | True | - |
| `op.monitor.add` | operation | `core.intelligence.operations` | DISCOVERABLE_ONLY | True | - |
| `op.monitor.list` | operation | `core.intelligence.operations` | VERIFIED | True | ok |
| `op.monitor.remove` | operation | `core.intelligence.operations` | DISCOVERABLE_ONLY | True | - |
| `op.notion.control` | operation | `core.intelligence.operations` | UNAVAILABLE | False | - |
| `tool.plugin.bangla` | plugin | `plugins/bangla.py` | DISCOVERABLE_ONLY | True | - |
| `security.audit` | core | `core/intelligence/registry.py` | VERIFIED | True | ok |
| `security.audit.verify` | core | `core/intelligence/registry.py` | VERIFIED | True | ok |
| `security.status` | core | `core/intelligence/registry.py` | VERIFIED | True | ok |
| `skill.api_mock_engine` | skill | `skills/api-mock-engine/SKILL.md` | DISCOVERABLE_ONLY | True | - |
| `skill.browser_automation` | skill | `skills/browser-automation/SKILL.md` | DISCOVERABLE_ONLY | True | - |
| `skill.code_review` | skill | `skills/code-review/SKILL.md` | DISCOVERABLE_ONLY | True | - |
| `skill.database_architect` | skill | `skills/database-architect/SKILL.md` | DISCOVERABLE_ONLY | True | - |
| `skill.docker_devops` | skill | `skills/docker-devops/SKILL.md` | DISCOVERABLE_ONLY | True | - |
| `skill.fullstack_scaffolder` | skill | `skills/fullstack-scaffolder/SKILL.md` | DISCOVERABLE_ONLY | True | - |
| `skill.git_workflow` | skill | `skills/git-workflow/SKILL.md` | DISCOVERABLE_ONLY | True | - |
| `skill.github_automation` | skill | `skills/github-automation/SKILL.md` | DISCOVERABLE_ONLY | True | - |
| `skill.performance_profiler` | skill | `skills/performance-profiler/SKILL.md` | DISCOVERABLE_ONLY | True | - |
| `skill.security_auditor` | skill | `skills/security-auditor/SKILL.md` | DISCOVERABLE_ONLY | True | - |
| `skill.test_driven_development` | skill | `skills/test-driven-development/SKILL.md` | DISCOVERABLE_ONLY | True | - |
| `skill.web_scraper_stealth` | skill | `skills/web-scraper-stealth/SKILL.md` | DISCOVERABLE_ONLY | True | - |
| `skills.list` | core | `core/intelligence/registry.py` | VERIFIED | True | ok |
| `op.system.battery` | operation | `core.intelligence.operations` | VERIFIED | True | ok |
| `op.system.diagnostics` | operation | `core.intelligence.operations` | VERIFIED | True | ok |
| `op.system.health` | operation | `core.intelligence.operations` | VERIFIED | True | ok |
| `op.system.metrics` | operation | `core.intelligence.operations` | VERIFIED | True | ok |
| `op.system.storage` | operation | `core.intelligence.operations` | VERIFIED | True | ok |
| `op.system.top_processes` | operation | `core.intelligence.operations` | VERIFIED | True | ok |
| `op.weather.current` | operation | `core.intelligence.operations` | VERIFIED | True | ok |
| `op.google.workspace` | operation | `core.intelligence.operations` | UNAVAILABLE | False | - |

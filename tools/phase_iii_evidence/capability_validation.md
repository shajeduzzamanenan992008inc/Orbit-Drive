# Phase III capability validation (generated)

Generated 2026-12-11T06:08:08Z on Python 3.15.2.
Rows: **95**. Verified by real execution: **55**.

| Status | Count |
|---|---|
| BLOCKED | 3 |
| INTEGRATED | 32 |
| PARTIAL | 2 |
| UNAVAILABLE | 4 |
| VERIFIED | 54 |

| Capability | Source | Impact | Status | Reason |
|---|---|---|---|---|
| `tool.action.background_tasks` | action | read_only | VERIFIED | real handler execution with validated result |
| `tool.action.browser_control` | action | application_launch | INTEGRATED | high-impact launch action; refused for every non-human source |
| `tool.action.code_helper` | action | model_call | BLOCKED | needs a provider API key; this machine has none configured |
| `tool.action.computer_control` | action | input_control | INTEGRATED | high-impact: refused for every non-human source, and the refusal is in the audit ledger (Phase III denial prob |
| `tool.action.computer_settings` | action | system_setting | INTEGRATED | high-impact: refused for every non-human source (Phase III denial probe) |
| `tool.action.desktop_control` | action | input_control | INTEGRATED | high-impact: refused for every non-human source (Phase III denial probe) |
| `tool.action.dev_agent` | action | code_modification | INTEGRATED | edits project files; refused for every non-human source |
| `tool.action.file_controller` | action | unknown | VERIFIED | real handler execution with validated result |
| `tool.action.file_processor` | action | read_only | VERIFIED | real handler execution with validated result |
| `tool.action.flight_finder` | action | live_network | BLOCKED | needs a search provider key; this machine has none configured |
| `tool.action.game_updater` | action | application_launch | INTEGRATED | installs updates; refused for every non-human source |
| `tool.action.open_app` | action | application_launch | INTEGRATED | high-impact: refused for every non-human source, and the refusal is in the audit ledger (Phase III denial prob |
| `tool.action.reminder` | action | system_setting | VERIFIED | real handler execution with validated result |
| `tool.action.routines` | action | unavailable | BLOCKED | the handler ran and reported a missing environment or credential: not running in this session |
| `tool.action.send_message` | action | message_sending | INTEGRATED | high-impact: refused for every non-human source, and the refusal is in the audit ledger (Phase III denial prob |
| `tool.action.video_player` | action | application_launch | INTEGRATED | high-impact launch action; refused for every non-human source |
| `tool.action.web_search` | action | live_network | VERIFIED | real handler execution with validated result |
| `tool.action.youtube_video` | action | application_launch | INTEGRATED | high-impact launch action; refused for every non-human source |
| `agent.general` | agent | agent_task | INTEGRATED | agent row is registered and its markdown exists; running it needs a model |
| `agent.researcher` | agent | agent_task | INTEGRATED | agent row is registered and its markdown exists; running it needs a model |
| `agent.task.cancel` | core | unknown | PARTIAL | the handler ran and refused the invalid input as designed: the task could not be cancelled |
| `agent.task.status` | core | unknown | PARTIAL | the handler ran and refused the invalid input as designed: there is no task with that id |
| `agent.tasks` | core | unknown | VERIFIED | real handler execution with validated result |
| `automation.routines` | core | unknown | UNAVAILABLE | the routine engine is not running in this process |
| `backup.create` | core | unknown | VERIFIED | real handler execution with validated result |
| `backup.list` | core | unknown | VERIFIED | real handler execution with validated result |
| `backup.status` | core | unknown | VERIFIED | real handler execution with validated result |
| `op.calendar.upcoming` | operation | unknown | VERIFIED | real handler execution with validated result |
| `op.docs.pdf` | operation | unknown | VERIFIED | real handler execution with validated result |
| `op.docs.presentation` | operation | unknown | VERIFIED | real handler execution with validated result |
| `op.docs.spreadsheet` | operation | unknown | VERIFIED | real handler execution with validated result |
| `op.docs.word` | operation | unknown | VERIFIED | real handler execution with validated result |
| `feature.ascii_banner` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.check_current_stock_prices` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.circuit_schematic` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.crypto_live_price` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.flights_specific_area` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.flowstate` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.game_sentinel` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.internet_speed_test` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.live_cricket_scores` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.make_stickman_dance_when` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.market_analysis` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.net_sentinel` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.shopping_agent` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.show_gif` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.show_headphones_image` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.spotify_mcp` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.study_guard` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.system_monitor_ascii` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.tests_my_internet_speed` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `feature.tracks_international_space_station` | feature | application_launch | INTEGRATED | row is registered and its module imports; running it opens a HUD window that this headless run cannot show |
| `op.geo.earthquakes` | operation | unknown | VERIFIED | real handler execution with validated result |
| `op.geo.geocode` | operation | unknown | VERIFIED | real handler execution with validated result |
| `op.geo.iss` | operation | unknown | VERIFIED | real handler execution with validated result |
| `op.geo.nearby` | operation | unknown | VERIFIED | real handler execution with validated result |
| `op.geo.weather` | operation | unknown | VERIFIED | real handler execution with validated result |
| `ai.capabilities` | core | unknown | VERIFIED | real handler execution with validated result |
| `ai.routing` | core | unknown | VERIFIED | real handler execution with validated result |
| `ai.status` | core | unknown | VERIFIED | real handler execution with validated result |
| `models.local` | core | unknown | VERIFIED | real handler execution with validated result |
| `op.spotify.control` | operation | unknown | UNAVAILABLE | Spotify client id/secret are not configured |
| `memory.forget` | core | unknown | VERIFIED | real handler execution with validated result |
| `memory.list` | core | unknown | VERIFIED | real handler execution with validated result |
| `memory.recall` | core | unknown | VERIFIED | real handler execution with validated result |
| `memory.remember` | core | unknown | VERIFIED | real handler execution with validated result |
| `op.monitor.add` | operation | unknown | VERIFIED | real handler execution with validated result |
| `op.monitor.list` | operation | unknown | VERIFIED | real handler execution with validated result |
| `op.monitor.remove` | operation | unknown | VERIFIED | real handler execution with validated result |
| `op.notion.control` | operation | unknown | UNAVAILABLE | Notion is not configured: Notion token missing — Settings me daalo. |
| `tool.plugin.bangla` | plugin | unknown | VERIFIED | real handler execution with validated result |
| `security.audit` | core | unknown | VERIFIED | real handler execution with validated result |
| `security.audit.verify` | core | unknown | VERIFIED | real handler execution with validated result |
| `security.status` | core | unknown | VERIFIED | real handler execution with validated result |
| `skill.api_mock_engine` | skill | documented_protocol | VERIFIED | real handler execution with validated result |
| `skill.browser_automation` | skill | documented_protocol | VERIFIED | real handler execution with validated result |
| `skill.code_review` | skill | documented_protocol | VERIFIED | real handler execution with validated result |
| `skill.database_architect` | skill | documented_protocol | VERIFIED | real handler execution with validated result |
| `skill.docker_devops` | skill | documented_protocol | VERIFIED | real handler execution with validated result |
| `skill.fullstack_scaffolder` | skill | documented_protocol | VERIFIED | real handler execution with validated result |
| `skill.git_workflow` | skill | documented_protocol | VERIFIED | real handler execution with validated result |
| `skill.github_automation` | skill | documented_protocol | VERIFIED | real handler execution with validated result |
| `skill.performance_profiler` | skill | documented_protocol | VERIFIED | real handler execution with validated result |
| `skill.security_auditor` | skill | documented_protocol | VERIFIED | real handler execution with validated result |
| `skill.test_driven_development` | skill | documented_protocol | VERIFIED | real handler execution with validated result |
| `skill.web_scraper_stealth` | skill | documented_protocol | VERIFIED | real handler execution with validated result |
| `skills.list` | core | unknown | VERIFIED | real handler execution with validated result |
| `op.system.battery` | operation | unknown | VERIFIED | real handler execution with validated result |
| `op.system.diagnostics` | operation | unknown | VERIFIED | real handler execution with validated result |
| `op.system.health` | operation | unknown | VERIFIED | real handler execution with validated result |
| `op.system.metrics` | operation | unknown | VERIFIED | real handler execution with validated result |
| `op.system.storage` | operation | unknown | VERIFIED | real handler execution with validated result |
| `op.system.top_processes` | operation | unknown | VERIFIED | real handler execution with validated result |
| `op.weather.current` | operation | unknown | VERIFIED | real handler execution with validated result |
| `op.google.workspace` | operation | unknown | UNAVAILABLE | Google Workspace is not signed in |

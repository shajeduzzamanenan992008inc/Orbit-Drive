# Phase IV capability execution (generated)

Generated 2026-12-11T10:14:16Z on Python 3.15.2.
Rows: **95**. Verified by real execution: **75**.

| Status | Count |
|---|---|
| BLOCKED | 7 |
| INTEGRATED | 10 |
| PARTIAL | 2 |
| UNAVAILABLE | 4 |
| VERIFIED | 72 |

| Capability | Source | Impact | Status | Reason |
|---|---|---|---|---|
| `tool.action.background_tasks` | action | read_only | VERIFIED | real handler execution with validated result (0.004s, in_process) |
| `tool.action.browser_control` | action | application_launch | INTEGRATED | high-impact launch action; refused for every non-human source; Phase IV re-probed the refusal for all three sources |
| `tool.action.code_helper` | action | model_call | BLOCKED | needs a provider API key; this machine has none configured |
| `tool.action.computer_control` | action | input_control | INTEGRATED | high-impact: refused for every non-human source, and the refusal is in the audit ledger (Phase III denial probe); Phase  |
| `tool.action.computer_settings` | action | system_setting | INTEGRATED | high-impact: refused for every non-human source (Phase III denial probe); Phase IV re-probed the refusal for all three s |
| `tool.action.desktop_control` | action | input_control | INTEGRATED | high-impact: refused for every non-human source (Phase III denial probe); Phase IV re-probed the refusal for all three s |
| `tool.action.dev_agent` | action | code_modification | INTEGRATED | edits project files; refused for every non-human source; Phase IV re-probed the refusal for all three sources |
| `tool.action.file_controller` | action | unknown | VERIFIED | real handler execution with validated result (0.024s, in_process) |
| `tool.action.file_processor` | action | read_only | VERIFIED | real handler execution with validated result (0.027s, in_process) |
| `tool.action.flight_finder` | action | live_network | BLOCKED | needs a search provider key; this machine has none configured |
| `tool.action.game_updater` | action | application_launch | INTEGRATED | installs updates; refused for every non-human source; Phase IV re-probed the refusal for all three sources |
| `tool.action.open_app` | action | application_launch | INTEGRATED | high-impact: refused for every non-human source, and the refusal is in the audit ledger (Phase III denial probe); Phase  |
| `tool.action.reminder` | action | system_setting | VERIFIED | real handler execution with validated result (0.021s, in_process) |
| `tool.action.routines` | action | unavailable | VERIFIED | real handler execution with validated result (0.004s, in_process) |
| `tool.action.send_message` | action | message_sending | INTEGRATED | high-impact: refused for every non-human source, and the refusal is in the audit ledger (Phase III denial probe); Phase  |
| `tool.action.video_player` | action | application_launch | INTEGRATED | high-impact launch action; refused for every non-human source; Phase IV re-probed the refusal for all three sources |
| `tool.action.web_search` | action | live_network | VERIFIED | real handler execution with validated result (1.757s, in_process) |
| `tool.action.youtube_video` | action | application_launch | INTEGRATED | high-impact launch action; refused for every non-human source; Phase IV re-probed the refusal for all three sources |
| `agent.general` | agent | agent_task | BLOCKED | the delegation was queued as t12119c8451 but never ran: task state 'queued'; a model provider key is required for the ru |
| `agent.researcher` | agent | agent_task | BLOCKED | the delegation was queued as t12119b4297 but never ran: task state 'queued'; a model provider key is required for the ru |
| `agent.task.cancel` | core | unknown | PARTIAL | the handler refused the invalid input as designed: the task could not be cancelled |
| `agent.task.status` | core | unknown | PARTIAL | the handler refused the invalid input as designed: there is no task with that id |
| `agent.tasks` | core | unknown | VERIFIED | real handler execution with validated result (0.007s, in_process) |
| `automation.routines` | core | unknown | UNAVAILABLE | the routine engine is not running in this process |
| `backup.create` | core | unknown | VERIFIED | real handler execution with validated result (0.093s, in_process) |
| `backup.list` | core | unknown | VERIFIED | real handler execution with validated result (0.008s, in_process) |
| `backup.status` | core | unknown | VERIFIED | real handler execution with validated result (0.022s, in_process) |
| `op.calendar.upcoming` | operation | unknown | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `op.docs.pdf` | operation | unknown | VERIFIED | real handler execution with validated result (0.17s, in_process) |
| `op.docs.presentation` | operation | unknown | VERIFIED | real handler execution with validated result (0.055s, in_process) |
| `op.docs.spreadsheet` | operation | unknown | VERIFIED | real handler execution with validated result (0.288s, in_process) |
| `op.docs.word` | operation | unknown | VERIFIED | real handler execution with validated result (0.325s, in_process) |
| `feature.ascii_banner` | feature | application_launch | VERIFIED | real handler execution with validated result (0.26s, subprocess) |
| `feature.check_current_stock_prices` | feature | application_launch | VERIFIED | real handler execution with validated result (2.17s, subprocess) |
| `feature.circuit_schematic` | feature | application_launch | VERIFIED | real handler execution with validated result (1.85s, subprocess) |
| `feature.crypto_live_price` | feature | application_launch | VERIFIED | real handler execution with validated result (0.33s, subprocess) |
| `feature.flights_specific_area` | feature | application_launch | VERIFIED | real handler execution with validated result (3.21s, subprocess) |
| `feature.flowstate` | feature | application_launch | VERIFIED | real handler execution with validated result (0.25s, subprocess) |
| `feature.game_sentinel` | feature | application_launch | VERIFIED | real handler execution with validated result (0.26s, subprocess) |
| `feature.internet_speed_test` | feature | application_launch | VERIFIED | real handler execution with validated result (12.25s, subprocess) |
| `feature.live_cricket_scores` | feature | application_launch | VERIFIED | real handler execution with validated result (3.85s, subprocess) |
| `feature.make_stickman_dance_when` | feature | application_launch | VERIFIED | real handler execution with validated result (5.07s, subprocess) |
| `feature.market_analysis` | feature | application_launch | BLOCKED | the exchange refused this region with HTTP 451 |
| `feature.net_sentinel` | feature | application_launch | VERIFIED | real handler execution with validated result (1.45s, subprocess) |
| `feature.shopping_agent` | feature | application_launch | BLOCKED | the retail sites returned no listing to this network |
| `feature.show_gif` | feature | application_launch | VERIFIED | real handler execution with validated result (0.63s, subprocess) |
| `feature.show_headphones_image` | feature | application_launch | VERIFIED | real handler execution with validated result (1.74s, subprocess) |
| `feature.spotify_mcp` | feature | application_launch | BLOCKED | the handler ran and reported that no account or key is connected on this machine |
| `feature.study_guard` | feature | application_launch | VERIFIED | real handler execution with validated result (0.55s, subprocess) |
| `feature.system_monitor_ascii` | feature | application_launch | VERIFIED | real handler execution with validated result (1.23s, subprocess) |
| `feature.tests_my_internet_speed` | feature | application_launch | VERIFIED | real handler execution with validated result (10.75s, subprocess) |
| `feature.tracks_international_space_station` | feature | application_launch | VERIFIED | real handler execution with validated result (15.24s, subprocess) |
| `op.geo.earthquakes` | operation | unknown | VERIFIED | real handler execution with validated result (0.045s, in_process) |
| `op.geo.geocode` | operation | unknown | VERIFIED | real handler execution with validated result (0.409s, in_process) |
| `op.geo.iss` | operation | unknown | VERIFIED | real handler execution with validated result (11.203s, in_process) |
| `op.geo.nearby` | operation | unknown | VERIFIED | real handler execution with validated result (8.724s, in_process) |
| `op.geo.weather` | operation | unknown | VERIFIED | real handler execution with validated result (0.073s, in_process) |
| `ai.capabilities` | core | unknown | VERIFIED | real handler execution with validated result (0.004s, in_process) |
| `ai.routing` | core | unknown | VERIFIED | real handler execution with validated result (0.004s, in_process) |
| `ai.status` | core | unknown | VERIFIED | real handler execution with validated result (0.081s, in_process) |
| `models.local` | core | unknown | VERIFIED | real handler execution with validated result (0.01s, in_process) |
| `op.spotify.control` | operation | unknown | UNAVAILABLE | Spotify client id/secret are not configured |
| `memory.forget` | core | unknown | VERIFIED | real handler execution with validated result (0.005s, in_process) |
| `memory.list` | core | unknown | VERIFIED | real handler execution with validated result (0.014s, in_process) |
| `memory.recall` | core | unknown | VERIFIED | real handler execution with validated result (0.003s, in_process) |
| `memory.remember` | core | unknown | VERIFIED | real handler execution with validated result (0.003s, in_process) |
| `op.monitor.add` | operation | unknown | VERIFIED | real handler execution with validated result (0.003s, in_process) |
| `op.monitor.list` | operation | unknown | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `op.monitor.remove` | operation | unknown | VERIFIED | real handler execution with validated result (0.003s, in_process) |
| `op.notion.control` | operation | unknown | UNAVAILABLE | Notion is not configured: Notion token missing — Settings me daalo. |
| `tool.plugin.bangla` | plugin | unknown | VERIFIED | real handler execution with validated result (0.003s, in_process) |
| `security.audit` | core | unknown | VERIFIED | real handler execution with validated result (0.004s, in_process) |
| `security.audit.verify` | core | unknown | VERIFIED | real handler execution with validated result (0.066s, in_process) |
| `security.status` | core | unknown | VERIFIED | real handler execution with validated result (0.079s, in_process) |
| `skill.api_mock_engine` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.browser_automation` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.002s, in_process) |
| `skill.code_review` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.002s, in_process) |
| `skill.database_architect` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.docker_devops` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.fullstack_scaffolder` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.002s, in_process) |
| `skill.git_workflow` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.github_automation` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.performance_profiler` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.security_auditor` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.test_driven_development` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.web_scraper_stealth` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.0s, in_process) |
| `skills.list` | core | unknown | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `op.system.battery` | operation | unknown | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `op.system.diagnostics` | operation | unknown | VERIFIED | real handler execution with validated result (0.228s, in_process) |
| `op.system.health` | operation | unknown | VERIFIED | real handler execution with validated result (0.532s, in_process) |
| `op.system.metrics` | operation | unknown | VERIFIED | real handler execution with validated result (0.21s, in_process) |
| `op.system.storage` | operation | unknown | VERIFIED | real handler execution with validated result (0.002s, in_process) |
| `op.system.top_processes` | operation | unknown | VERIFIED | real handler execution with validated result (0.024s, in_process) |
| `op.weather.current` | operation | unknown | VERIFIED | real handler execution with validated result (0.39s, in_process) |
| `op.google.workspace` | operation | unknown | UNAVAILABLE | Google Workspace is not signed in |

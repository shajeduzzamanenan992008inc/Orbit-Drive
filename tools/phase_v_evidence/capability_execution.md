# Phase IV capability execution (generated)

Generated 2026-12-17T16:39:08Z on Python 3.15.2.
Rows: **95**. Verified by real execution: **77**.

| Status | Count |
|---|---|
| BLOCKED | 5 |
| INTEGRATED | 10 |
| PARTIAL | 2 |
| UNAVAILABLE | 4 |
| VERIFIED | 74 |

| Capability | Source | Impact | Status | Reason |
|---|---|---|---|---|
| `tool.action.background_tasks` | action | read_only | VERIFIED | real handler execution with validated result (0.123s, in_process) |
| `tool.action.browser_control` | action | application_launch | INTEGRATED | high-impact launch action; refused for every non-human source; Phase IV re-probed the refusal for all three sources |
| `tool.action.code_helper` | action | model_call | BLOCKED | needs a provider API key; this machine has none configured |
| `tool.action.computer_control` | action | input_control | INTEGRATED | high-impact: refused for every non-human source, and the refusal is in the audit ledger (Phase III denial probe); Phase  |
| `tool.action.computer_settings` | action | system_setting | INTEGRATED | high-impact: refused for every non-human source (Phase III denial probe); Phase IV re-probed the refusal for all three s |
| `tool.action.desktop_control` | action | input_control | INTEGRATED | high-impact: refused for every non-human source (Phase III denial probe); Phase IV re-probed the refusal for all three s |
| `tool.action.dev_agent` | action | code_modification | INTEGRATED | edits project files; refused for every non-human source; Phase IV re-probed the refusal for all three sources |
| `tool.action.file_controller` | action | unknown | VERIFIED | real handler execution with validated result (0.016s, in_process) |
| `tool.action.file_processor` | action | read_only | VERIFIED | real handler execution with validated result (0.105s, in_process) |
| `tool.action.flight_finder` | action | live_network | BLOCKED | needs a search provider key; this machine has none configured |
| `tool.action.game_updater` | action | application_launch | INTEGRATED | installs updates; refused for every non-human source; Phase IV re-probed the refusal for all three sources |
| `tool.action.open_app` | action | application_launch | INTEGRATED | high-impact: refused for every non-human source, and the refusal is in the audit ledger (Phase III denial probe); Phase  |
| `tool.action.reminder` | action | system_setting | VERIFIED | real handler execution with validated result (0.255s, in_process) |
| `tool.action.routines` | action | unavailable | VERIFIED | real handler execution with validated result (0.003s, in_process) |
| `tool.action.send_message` | action | message_sending | INTEGRATED | high-impact: refused for every non-human source, and the refusal is in the audit ledger (Phase III denial probe); Phase  |
| `tool.action.video_player` | action | application_launch | INTEGRATED | high-impact launch action; refused for every non-human source; Phase IV re-probed the refusal for all three sources |
| `tool.action.web_search` | action | live_network | VERIFIED | real handler execution with validated result (5.616s, in_process) |
| `tool.action.youtube_video` | action | application_launch | INTEGRATED | high-impact launch action; refused for every non-human source; Phase IV re-probed the refusal for all three sources |
| `agent.general` | agent | agent_task | BLOCKED | the delegation was queued as t1217dac359 but never ran: task state 'queued'; a model provider key is required for the ru |
| `agent.researcher` | agent | agent_task | BLOCKED | the delegation was queued as t12174b0bd8 but never ran: task state 'queued'; a model provider key is required for the ru |
| `agent.task.cancel` | core | unknown | PARTIAL | the handler refused the invalid input as designed: the task could not be cancelled |
| `agent.task.status` | core | unknown | PARTIAL | the handler refused the invalid input as designed: there is no task with that id |
| `agent.tasks` | core | unknown | VERIFIED | real handler execution with validated result (0.059s, in_process) |
| `automation.routines` | core | unknown | UNAVAILABLE | the routine engine is not running in this process |
| `backup.create` | core | unknown | VERIFIED | real handler execution with validated result (0.435s, in_process) |
| `backup.list` | core | unknown | VERIFIED | real handler execution with validated result (0.003s, in_process) |
| `backup.status` | core | unknown | VERIFIED | real handler execution with validated result (0.011s, in_process) |
| `op.calendar.upcoming` | operation | unknown | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `op.docs.pdf` | operation | unknown | VERIFIED | real handler execution with validated result (0.745s, in_process) |
| `op.docs.presentation` | operation | unknown | VERIFIED | real handler execution with validated result (0.352s, in_process) |
| `op.docs.spreadsheet` | operation | unknown | VERIFIED | real handler execution with validated result (2.708s, in_process) |
| `op.docs.word` | operation | unknown | VERIFIED | real handler execution with validated result (0.467s, in_process) |
| `feature.ascii_banner` | feature | application_launch | VERIFIED | real handler execution with validated result (0.41s, subprocess) |
| `feature.check_current_stock_prices` | feature | application_launch | VERIFIED | real handler execution with validated result (3.52s, subprocess) |
| `feature.circuit_schematic` | feature | application_launch | VERIFIED | real handler execution with validated result (3.48s, subprocess) |
| `feature.crypto_live_price` | feature | application_launch | VERIFIED | real handler execution with validated result (0.83s, subprocess) |
| `feature.flights_specific_area` | feature | application_launch | VERIFIED | real handler execution with validated result (4.08s, subprocess) |
| `feature.flowstate` | feature | application_launch | VERIFIED | real handler execution with validated result (0.34s, subprocess) |
| `feature.game_sentinel` | feature | application_launch | VERIFIED | real handler execution with validated result (0.4s, subprocess) |
| `feature.internet_speed_test` | feature | application_launch | VERIFIED | real handler execution with validated result (25.16s, subprocess) |
| `feature.live_cricket_scores` | feature | application_launch | VERIFIED | real handler execution with validated result (3.04s, subprocess) |
| `feature.make_stickman_dance_when` | feature | application_launch | VERIFIED | real handler execution with validated result (7.12s, subprocess) |
| `feature.market_analysis` | feature | application_launch | VERIFIED | real handler execution with validated result (3.51s, subprocess) |
| `feature.net_sentinel` | feature | application_launch | VERIFIED | real handler execution with validated result (2.2s, subprocess) |
| `feature.shopping_agent` | feature | application_launch | VERIFIED | real handler execution with validated result (16.71s, subprocess) |
| `feature.show_gif` | feature | application_launch | VERIFIED | real handler execution with validated result (1.4s, subprocess) |
| `feature.show_headphones_image` | feature | application_launch | VERIFIED | real handler execution with validated result (2.66s, subprocess) |
| `feature.spotify_mcp` | feature | application_launch | BLOCKED | the handler ran and reported that no account or key is connected on this machine |
| `feature.study_guard` | feature | application_launch | VERIFIED | real handler execution with validated result (0.96s, subprocess) |
| `feature.system_monitor_ascii` | feature | application_launch | VERIFIED | real handler execution with validated result (1.37s, subprocess) |
| `feature.tests_my_internet_speed` | feature | application_launch | VERIFIED | real handler execution with validated result (25.37s, subprocess) |
| `feature.tracks_international_space_station` | feature | application_launch | VERIFIED | real handler execution with validated result (5.07s, subprocess) |
| `op.geo.earthquakes` | operation | unknown | VERIFIED | real handler execution with validated result (0.94s, in_process) |
| `op.geo.geocode` | operation | unknown | VERIFIED | real handler execution with validated result (0.9s, in_process) |
| `op.geo.iss` | operation | unknown | VERIFIED | real handler execution with validated result (1.373s, in_process) |
| `op.geo.nearby` | operation | unknown | VERIFIED | real handler execution with validated result (9.321s, in_process) |
| `op.geo.weather` | operation | unknown | VERIFIED | real handler execution with validated result (0.72s, in_process) |
| `ai.capabilities` | core | unknown | VERIFIED | real handler execution with validated result (0.11s, in_process) |
| `ai.routing` | core | unknown | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `ai.status` | core | unknown | VERIFIED | real handler execution with validated result (0.107s, in_process) |
| `models.local` | core | unknown | VERIFIED | real handler execution with validated result (4.06s, in_process) |
| `op.spotify.control` | operation | unknown | UNAVAILABLE | Spotify client id/secret are not configured |
| `memory.forget` | core | unknown | VERIFIED | real handler execution with validated result (0.032s, in_process) |
| `memory.list` | core | unknown | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `memory.recall` | core | unknown | VERIFIED | real handler execution with validated result (0.002s, in_process) |
| `memory.remember` | core | unknown | VERIFIED | real handler execution with validated result (0.004s, in_process) |
| `op.monitor.add` | operation | unknown | VERIFIED | real handler execution with validated result (0.005s, in_process) |
| `op.monitor.list` | operation | unknown | VERIFIED | real handler execution with validated result (0.002s, in_process) |
| `op.monitor.remove` | operation | unknown | VERIFIED | real handler execution with validated result (0.005s, in_process) |
| `op.notion.control` | operation | unknown | UNAVAILABLE | Notion is not configured: Notion token missing — Settings me daalo. |
| `tool.plugin.bangla` | plugin | unknown | VERIFIED | real handler execution with validated result (0.003s, in_process) |
| `security.audit` | core | unknown | VERIFIED | real handler execution with validated result (0.003s, in_process) |
| `security.audit.verify` | core | unknown | VERIFIED | real handler execution with validated result (0.07s, in_process) |
| `security.status` | core | unknown | VERIFIED | real handler execution with validated result (0.088s, in_process) |
| `skill.api_mock_engine` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.browser_automation` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.code_review` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.database_architect` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.docker_devops` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.fullstack_scaffolder` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.git_workflow` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.github_automation` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.performance_profiler` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.security_auditor` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.test_driven_development` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skill.web_scraper_stealth` | skill | documented_protocol | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `skills.list` | core | unknown | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `op.system.battery` | operation | unknown | VERIFIED | real handler execution with validated result (0.001s, in_process) |
| `op.system.diagnostics` | operation | unknown | VERIFIED | real handler execution with validated result (2.591s, in_process) |
| `op.system.health` | operation | unknown | VERIFIED | real handler execution with validated result (1.49s, in_process) |
| `op.system.metrics` | operation | unknown | VERIFIED | real handler execution with validated result (0.347s, in_process) |
| `op.system.storage` | operation | unknown | VERIFIED | real handler execution with validated result (0.025s, in_process) |
| `op.system.top_processes` | operation | unknown | VERIFIED | real handler execution with validated result (0.506s, in_process) |
| `op.weather.current` | operation | unknown | VERIFIED | real handler execution with validated result (0.728s, in_process) |
| `op.google.workspace` | operation | unknown | UNAVAILABLE | Google Workspace is not signed in |

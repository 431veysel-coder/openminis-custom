<!-- ÜRETİLDİ: scripts/ozel/atlas.py — elle düzenlemeyin. -->

# Bağlantı haritası — rota ve özellik tüketicisi

## Rota → ekran

| Rota adı | Yol | Hedef çağrı |
|---|---|---|
| `ABOUT` | `about` | `AboutScreen` |
| `ACTION_JOURNAL` | `action_journal` | `ActionJournalScreen` |
| `ADD_CUSTOM_MODEL` | `add_custom_model/{instanceId}` | `AddCustomModelScreen` |
| `ADD_GROUPS_TO_AGENT_LOOP` | `add_groups_to_agent_loop` | `AddAgentLoopGroupsScreen` |
| `ADD_MODELS_TO_AGENT_LOOP` | `add_models_to_agent_loop` | `AddAgentLoopModelsScreen` |
| `ADD_MODELS_TO_GROUP` | `add_models_to_group/{groupId}` | `AddModelsToGroupScreen` |
| `ADD_PROVIDER` | `add_provider` | `AddProviderScreen` |
| `AGENTS` | `agents` | `SubAgentsScreen` |
| `AGENT_LOOP_MODELS` | `agent_loop_models` | — |
| `AGENT_SCOPE` | `agent_scope` | `AgentScopeScreen` |
| `AGENT_TOOLS` | `agent_tools` | `AgentToolsSettingsScreen` |
| `AGENT_TRANSCRIPT` | `agent_transcript/{sessionId}` | `AgentTranscriptScreen` |
| `APPEARANCE` | `appearance` | `AppearanceScreen` |
| `BACKGROUND` | `background` | `BackgroundSettingsScreen` |
| `BACKUP` | `backup` | `BackupAndRestoreScreen` |
| `BACKUP_DESTINATIONS` | `backup_destinations` | `RcloneDestinationsScreen` |
| `BACKUP_DESTINATION_BROWSE` | `backup_destination_browse` | `BackupDestinationBrowseScreen` |
| `BACKUP_HISTORY_DETAIL` | `backup_history_detail` | `BackupHistoryDetailScreen` |
| `BACKUP_INITIAL_TAB_KEY` | `backup_initial_tab` | — |
| `BUDGET_LIMITS` | `ozel_budget_limits` | `BudgetLimitsScreen` |
| `CHAT` | `chat/{sessionId}` | `ChatSplitScaffoldRoute` |
| `CHAT_FILES` | `chat_files/{sessionId}?path={path}` | `FileBrowserScreen` |
| `CODE_EDITOR` | `ozel_editor?path={path}` | `CodeEditorScreen` |
| `CONFIG_AUDIT_DETAIL` | `config_audit_detail/{auditId}` | `ConfigAuditDetailScreen` |
| `CONTAINER_DNS` | `container_dns` | `ContainerDnsScreen` |
| `CONTEXT_THRESHOLDS` | `context_thresholds` | `ContextThresholdsScreen` |
| `CONTROL_PANEL` | `control_panel` | `ControlPanelScreen` |
| `DURUM` | `durum` | `DurumScreen` |
| `ENV_VARS` | `env_vars` | `EnvironmentVariablesScreen` |
| `FILE_BROWSER` | `file_browser` | `FileBrowserScreen` |
| `FILE_PREVIEW` | `file_preview` | — |
| `GITHUB_PANEL` | `ozel_github_panel` | `GitHubPanelScreen` |
| `GUEST_DISTROS` | `guest-distros` | `GuestDistroScreen` |
| `HARDWARE_PANEL` | `ozel_hardware_panel` | `HardwarePanelScreen` |
| `LIFECYCLE_HOOKS` | `lifecycle_hooks` | `LifecycleHooksScreen` |
| `LIVE_TASKS` | `live_tasks` | `LiveTasksScreen` |
| `LOGCAT` | `logcat` | `LogcatPanelScreen` |
| `LOGS` | `logs` | `LogManagementScreen` |
| `LOG_DETAIL` | `log_detail/{fileName}` | `LogDetailScreen` |
| `MAINTENANCE_PATH` | `maintenance_path` | `MaintenancePathScreen` |
| `MCP` | `mcp` | `MCPIntegrationsScreen` |
| `MEMORY` | `memory` | `MemoryManagementScreen` |
| `MEMORY_FILE_EDIT` | `memory_file/{fileName}/{isGlobal}` | `MemoryFileEditScreen` |
| `MEMORY_LAYERS` | `memory_layers` | `MemoryLayersScreen` |
| `MINIS_SKILLS_BROWSER` | `minis_skills_browser` | `MinisSkillsBrowserScreen` |
| `MIRROR_CATEGORY_DETAIL` | `mirror_category/{categoryKey}` | `MirrorCategoryDetailScreen` |
| `MODEL_ENTRY_DETAIL` | `model_entry/{instanceId}/{entryId}` | `ModelEntryDetailScreen` |
| `MODEL_GROUPS` | `model_groups` | `ModelGroupsScreen` |
| `MODEL_GROUP_DETAIL` | `model_group/{groupId}` | `ModelGroupDetailScreen` |
| `MODEL_HEALTH` | `model_health` | `ModelHealthScreen` |
| `MODEL_RADAR` | `model_radar` | `ModelRadarScreen` |
| `MOUNTED_FOLDERS` | `mounted_folders` | `MountedFoldersScreen` |
| `MOUNTED_FOLDERS_DETAIL` | `mounted_folders_detail/{mountId}` | `MountDetailScreen` |
| `NETWORK` | `network` | `NetworkSettingsScreen` |
| `NETWORK_PROXIES` | `network_proxies` | `NetworkSettingsScreen` |
| `NETWORK_TAILSCALE` | `network_tailscale` | `NetworkSettingsScreen` |
| `NOTES_PAGE` | `notes_page` | `NotesScreen` |
| `OFFICE` | `office/{runId}` | `OfficeScreen` |
| `ONBOARDING_MODELS` | `onboarding_models` | `OnboardingModelSelectionScreen` |
| `ORG_ROSTER` | `org_roster` | `OrgRosterScreen` |
| `ORG_SCHEMA` | `org_schema` | `OrgSchemaScreen` |
| `OZEL_FEATURES` | `ozel_features` | `OzelFeaturesScreen` |
| `PERMISSIONS` | `permissions` | `OffloadPermissionScreen` |
| `PERMISSION_GRANTS` | `permission_grants` | `PermissionGrantsScreen` |
| `PROJECTS` | `projects` | `ProjectsScreen` |
| `PROJECT_DETAIL` | `project/{folderId}` | `ProjectDetailScreen` |
| `PROVIDER_DETAIL` | `provider/{instanceId}` | `ProviderDetailScreen` |
| `PROVIDER_LIST` | `providers` | `ProviderListScreen` |
| `PROVIDER_SCAN` | `provider_scan` | `ProviderScanScreen` |
| `REPLAY` | `ozel_replay` | `ReplayScreen` |
| `RESOURCE_GOVERNOR` | `ozel_resource_governor` | `ResourceGovernorScreen` |
| `RESTORE_BROWSE` | `restore_browse` | `RestoreBrowseScreen` |
| `RESTORE_SERVERS` | `restore_servers` | `RestoreServersScreen` |
| `ROOTFS_MANAGEMENT` | `rootfs_management` | `RootfsManagementScreen` |
| `SCHEDULED_TASKS` | `scheduled_tasks` | `ScheduledTasksScreen` |
| `SCHEDULED_TASK_EDIT` | `scheduled_tasks/edit?taskId={taskId}` | `ScheduledTaskEditScreen` |
| `SCHEDULED_TASK_RUNS` | `scheduled_tasks/runs/{taskId}` | `ScheduledTaskRunsScreen` |
| `SESSION_LIST` | `sessions` | `ChatSplitScaffoldRoute` |
| `SESSION_STORAGE_DETAIL` | `session_storage/{sessionId}` | `SessionStorageDetailScreen` |
| `SETTINGS` | `settings` | `SettingsScreen` |
| `SHADOW_VOICE_DETAIL` | `voice_service/{instanceId}` | `ShadowVoiceDetailScreen` |
| `SHARED_FOLDERS` | `shared_folders` | `SharedFoldersScreen` |
| `SHARED_FOLDERS_DETAIL` | `shared_folders_detail/{folderId}` | `SharedFolderDetailScreen` |
| `SHIZUKU` | `shizuku` | `ShizukuPermissionScreen` |
| `SKILLS` | `skills` | `SkillsManagementScreen` |
| `SKILL_DETAIL` | `skill/{skillId}` | `SkillDetailScreen` |
| `SKILL_FILE` | `skill_file/{skillId}/{relativePath}` | `SkillFileViewerScreen` |
| `SOUL` | `soul` | `SoulSettingsScreen` |
| `SOUL_EDITOR` | `soul_editor` | `SoulPromptEditorScreen` |
| `STORAGE` | `storage` | `StorageManagementScreen` |
| `SUB_AGENTS` | `sub_agents` | `SubAgentsScreen` |
| `SUB_AGENT_DETAIL` | `sub_agent/{agentId}` | `SubAgentDetailScreen` |
| `SYSTEM_PERMISSIONS` | `system_permissions` | `SystemPermissionsScreen` |
| `TASK_HALL` | `task_hall` | `TaskHallScreen` |
| `TEAMS` | `teams` | `CityScreen` |
| `TEAMS_CLASSIC` | `teams_classic` | `TeamsClassicRoute` |
| `TEAMS_READY` | `teams_ready` | `ReadyTeamsScreen` |
| `TEAMS_RUNNING` | `teams_running` | `RunningTeamsScreen` |
| `TEAMS_WEB` | `teams_web` | `TeamWebScreen` |
| `TEAM_BOARD` | `team_board` | `TeamBoardScreen` |
| `TEAM_CITY` | `team_city` | `CityScreen` |
| `TEAM_EDITOR` | `team/{teamId}` | `TeamEditorScreen` |
| `TEAM_MEMBER_TERMINAL` | `team_member_terminal/{sessionId}` | `TerminalScreen` |
| `TEAM_RUN` | `team_run/{runId}` | `CouncilScreen` |
| `TEAM_RUNS` | `team_runs` | `CouncilRunsScreen` |
| `TERMINAL` | `terminal?initCommand={initCommand}&sessionId={sessionId}` | `TerminalScreen` |
| `THINKING_SETTINGS` | `thinking_settings` | `ThinkingSettingsScreen` |
| `TOOLCHAINS` | `toolchains` | `ToolchainScreen` |
| `TRANSLATION_PACKS` | `translation_packs` | `TranslationPacksScreen` |
| `TRANSLATION_SETTINGS` | `translation_settings` | `TranslationSettingsScreen` |
| `USAGE_ATTR` | `usage_attr` | `UsageAttributionScreen` |
| `USAGE_STATS` | `usage_stats` | `UsageStatsScreen` |
| `VERSIONS` | `versions` | `VersionsScreen` |
| `VIRTUAL_SCREEN` | `virtual_screen` | `VirtualScreenSettingsScreen` |

> 114 rota tanımlı, 111 tanesinin hedef çağrısı bu tablodan okunabildi.

## Özellik anahtarı → tüketici

| Anahtar | Varsayılan | Onu okuyan dosya | Durum |
|---|---|---|---|
| `live_tasks` | açık | 2 | bağlı |
| `toolchains` | açık | 3 | bağlı |
| `translation` | açık | 3 | bağlı |
| `qs_tile` | açık | 2 | bağlı |
| `background_gates` | açık | 2 | bağlı |
| `dev_server` | kapalı | 1 | bağlı |
| `provider_test` | açık | 2 | bağlı |
| `notes` | açık | 3 | bağlı |
| `vault` | açık | 3 | bağlı |
| `vault_agent_read` | kapalı | 2 | bağlı |
| `journal` | açık | 5 | bağlı |
| `acceptance_criteria` | açık | 2 | bağlı |
| `council` | açık | 4 | bağlı |
| `city_teams` | açık | 2 | bağlı |
| `approval_gate` | açık | 3 | bağlı |
| `budget_cap` | açık | 2 | bağlı |
| `auto_backup` | açık | 2 | bağlı |
| `plan_preview` | açık | 3 | bağlı |
| `turn_diff` | açık | 2 | bağlı |
| `tool_router` | kapalı | 2 | bağlı |
| `lesson_book` | açık | 2 | bağlı |
| `evidence_gate` | açık | 2 | bağlı |
| `write_intent` | açık | 2 | bağlı |
| `replay` | açık | 1 | bağlı |
| `chat_health` | kapalı | 1 | bağlı |
| `virtual_screen` | açık | 6 | bağlı |

> Tüketici sayısı tanım dosyası **hariç** tutulur. Sıfır, "anahtar var ama kimse okumuyor" demektir — `.22` sınıfı.

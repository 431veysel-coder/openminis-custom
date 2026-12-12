<!-- ÜRETİLDİ: scripts/ozel/atlas.py — elle düzenlemeyin. -->

# Ayar haritası — ekran → rota → depo → test

| Ekran | Rota | Yazdığı depolar | Test (birim+UI) |
|---|---|---|---|
| `AboutScreen.kt` | `about` | — | 0 |
| `ActionJournalScreen.kt` | `action_journal` | — | 0 |
| `AddCustomModelScreen.kt` | `add_custom_model/{instanceId}` | `ProviderRepository` | 0 |
| `AddModelsToGroupScreen.kt` | `add_models_to_group/{groupId}` | `ProviderRepository` | 1 |
| `AddProviderScreen.kt` | `add_provider` | `OpenAIOAuthManager`, `OpenRouterOAuthManager`, `ProviderRepository` | 4 |
| `AgentScopeScreen.kt` | `agent_scope` | — | 0 |
| `AgentToolsSettingsScreen.kt` | `agent_tools` | — | 0 |
| `AppearanceScreen.kt` | `appearance` | `AppIconRepository` | 3 |
| `BackgroundSettingsScreen.kt` | `background` | `PowerOptimizationManager` | 1 |
| `BackupAndRestoreScreen.kt` | `backup` | — | 8 |
| `BackupDestinationBrowseScreen.kt` | `backup_destination_browse` | `RcloneRemoteStore` | 0 |
| `BackupHistoryDetailScreen.kt` | `backup_history_detail` | — | 2 |
| `BudgetLimitsScreen.kt` | `ozel_budget_limits` | `BudgetStore` | 0 |
| `ConfigAuditDetailScreen.kt` | `config_audit_detail/{auditId}` | — | 2 |
| `ConfigAuditScreen.kt` | — | — | 2 |
| `ContextThresholdsScreen.kt` | `context_thresholds` | `ContextSettings` | 0 |
| `DurumScreen.kt` | `durum` | — | 0 |
| `EnvironmentVariablesScreen.kt` | `env_vars` | `EnvVarRepository` | 1 |
| `GitHubPanelScreen.kt` | `ozel_github_panel` | — | 0 |
| `GuestDistroScreen.kt` | `guest-distros` | — | 0 |
| `HardwarePanelScreen.kt` | `ozel_hardware_panel` | — | 0 |
| `LifecycleHooksScreen.kt` | `lifecycle_hooks` | — | 0 |
| `LiveTasksScreen.kt` | `live_tasks` | `SessionConcurrencyManager` | 0 |
| `LogManagementScreen.kt` | `logs` | — | 1 |
| `LogcatPanelScreen.kt` | `logcat` | — | 0 |
| `MCPIntegrationsScreen.kt` | `mcp` | `MCPRepository` | 2 |
| `MaintenancePathScreen.kt` | `maintenance_path` | `AutoCompactPrefs`, `PostRunCompactPrefs` | 0 |
| `MemoryManagementScreen.kt` | `memory` | `MemoryRepository` | 1 |
| `MinisSkillsBrowserScreen.kt` | `minis_skills_browser` | `SkillRepository` | 2 |
| `ModelEntryDetailScreen.kt` | `model_entry/{instanceId}/{entryId}` | `ProviderRepository` | 2 |
| `ModelGroupDetailScreen.kt` | `model_group/{groupId}` | `ProviderRepository` | 2 |
| `ModelGroupsScreen.kt` | `model_groups` | `ProviderRepository` | 1 |
| `ModelHealthScreen.kt` | `model_health` | `ProviderRepository` | 0 |
| `MountDetailScreen.kt` | `mounted_folders_detail/{mountId}` | `MountedFoldersStore` | 0 |
| `MountedFoldersScreen.kt` | `mounted_folders` | `MountedFoldersStore` | 1 |
| `NetworkSettingsScreen.kt` | `network` | `NetworkSettings` | 3 |
| `NotesScreen.kt` | `notes_page` | `NoteStore` | 0 |
| `OffloadPermissionScreen.kt` | `permissions` | `OffloadPermissionManager`, `RestrictedSettingsManager`, `ShizukuManager` | 0 |
| `OzelFeaturesScreen.kt` | `ozel_features` | — | 0 |
| `PermissionGrantsScreen.kt` | `permission_grants` | `OffloadPermissionManager` | 0 |
| `ProviderDetailScreen.kt` | `provider/{instanceId}` | `ProviderRepository` | 6 |
| `ProviderListScreen.kt` | `providers` | `ProviderRepository` | 3 |
| `RcloneDestinationsScreen.kt` | `backup_destinations` | `RcloneRemoteStore` | 3 |
| `ReplayScreen.kt` | `ozel_replay` | `ReplayStore` | 0 |
| `ResourceGovernorScreen.kt` | `ozel_resource_governor` | `ResourceProfileStore` | 0 |
| `RestoreBrowseScreen.kt` | `restore_browse` | `RcloneRemoteStore` | 1 |
| `RestoreServersScreen.kt` | `restore_servers` | — | 1 |
| `SettingsScreen.kt` | `settings` | — | 1 |
| `ShadowVoiceDetailScreen.kt` | `voice_service/{instanceId}` | `ProviderRepository` | 0 |
| `SharedFolderDetailScreen.kt` | `shared_folders_detail/{folderId}` | — | 0 |
| `SharedFoldersScreen.kt` | `shared_folders` | — | 0 |
| `ShizukuPermissionScreen.kt` | `shizuku` | `ShizukuManager` | 0 |
| `SkillsManagementScreen.kt` | `skills` | `SkillRepository` | 4 |
| `SoulPromptEditorScreen.kt` | `soul_editor` | `SoulStore` | 0 |
| `SoulSettingsScreen.kt` | `soul` | `SoulStore` | 3 |
| `StorageManagementScreen.kt` | `storage` | — | 0 |
| `SubAgentsScreen.kt` | `agents` | `ProviderRepository` | 1 |
| `SystemPermissionsScreen.kt` | `system_permissions` | `AccessibilityRecoveryManager`, `PowerOptimizationManager`, `RestrictedSettingsManager`, `ShizukuManager` | 0 |
| `ToolchainScreen.kt` | `toolchains` | `RootfsManager`, `ToolchainManager` | 0 |
| `TranslationPacksScreen.kt` | `translation_packs` | — | 0 |
| `TranslationSettingsScreen.kt` | `translation_settings` | `TranslationPrefs` | 0 |
| `UsageAttributionScreen.kt` | `usage_attr` | — | 0 |
| `UsageStatsScreen.kt` | `usage_stats` | — | 0 |
| `VersionsScreen.kt` | `versions` | — | 0 |
| `VirtualScreenSettingsScreen.kt` | `virtual_screen` | `VirtualScreenStore` | 0 |

> Rotaya bağlı görünmeyen 1 ekran (iç içe açılıyor olabilir), rota sütunu `—`: `ConfigAuditScreen.kt`
> Test sütunu = ekran sınıfını **anan** birim/UI test dosyası sayısı (`src/test` + `src/androidTest`). Sıfır, 'bu ekranın testi yok' demektir; 38/65 ayar ekranı böyle.

# MegaApp — Product & Engineering Plan

> Development branch: ai/mcp-integration  
> Base application: Minis X Android fork  
> Status: foundation and isolated test identity

## Product goal

Evolve this Android application into a modular, local-first AI workbench. The existing chat, model providers, Linux/PRoot sandbox, terminal, files, skills, memory, agent tools, and Android integration are retained as foundations. New capabilities are added incrementally rather than replacing working subsystems.

## Non-negotiable development rules

1. All work happens on ai/mcp-integration until reviewed.
2. Never rewrite or force-push main.
3. Keep the current production package com.minis.x unchanged.
4. Android debug builds use com.minis.x.lab and the display name MegaApp Lab. They can be installed beside the existing com.minis.x app and upstream com.openminis.app.
5. Do not put API keys, signing keys, or personal tokens in source control.
6. Privileged actions (install, delete, write outside the app sandbox, device settings, shell commands) must be permission-gated and visible to the user.
7. Prefer small, reviewable changes with tests. Do not claim a build passed unless CI or a real build confirms it.
8. Keep architecture modular: provider, tool, workspace, build, deployment, and device-bridge integrations must be replaceable.

## Planned application areas

- **AI Chat:** existing conversation and model-provider experience.
- **Projects:** workspace list, project files, recent work, and project-specific context.
- **Studio:** code editor/workspace, preview, web app scaffolding, Android project scaffolding, build status and artifacts.
- **Terminal & Linux:** existing PRoot environment and terminal, with explicit command execution and resource controls.
- **Browser & Preview:** safe in-app browsing and local project preview.
- **Tools & Extensions:** discoverable, enable/disable integrations with capability and permission descriptions.
- **Device:** Android integrations through supported APIs and optional Shizuku/Termux bridges; no root assumption.
- **Automation:** scheduled or background work only where Android permits it, with clear status and stop controls.
- **Settings & Security:** provider credentials, encrypted local storage, permissions, logs, resource limits, and backup/restore.

## Delivery sequence

### Phase 0 — Safe development lane
- Isolated debug application ID and app label.
- Document product boundaries and architecture.
- Verify GitHub Actions can build and publish a test APK.

### Phase 1 — MegaApp workspace shell
- Add a clear MegaApp entry point and navigation to existing capabilities.
- Add Projects and Studio foundations without breaking chat/session routing.
- Keep new screens small and independently testable.

### Phase 2 — Project Studio
- Project creation and file browsing.
- Code editing and preview.
- Web project templates and local run/preview.
- Android project template and remote CI APK build pipeline.

### Phase 3 — Integrations
- Provider and tool catalog.
- GitHub repository workflows.
- Optional Termux/Shizuku bridges with explicit permissions.
- Safe extension lifecycle and audit history.

### Phase 4 — Reliability
- Automated unit/UI checks.
- Device smoke testing.
- Performance, thermal, battery, and storage guardrails.
- Release signing and update channel review.

## Current implementation status

### Phase 0 — isolated development lane
- [x] Debug package suffix `.lab` and display name `MegaApp Lab`.
- [x] Preserve release application ID `com.minis.x`.
- [x] Keep all work on `ai/mcp-integration`.
- [x] Configure branch pushes to build the isolated debug variant only; release publishing is excluded on this branch.\n- [ ] Complete a successful GitHub Actions debug build, verify the .lab package identity, and perform an install smoke test. A successful APK artifact has not yet been produced or verified.

### Phase 1 — workspace shell (first slice)
- [x] Add a MegaApp workspace dashboard in the Android Compose app.
- [x] Open the dashboard by default only in debuggable builds; release builds retain the original sessions-first entry.
- [x] Add a workspace shortcut to the existing session-list toolbar.
- [x] Connect dashboard destinations to the existing chat, projects, terminal, providers, skills, Linux/rootfs, and settings screens.
- [x] Replace the Studio placeholder with a real Android Storage Access Framework text/source editor (open, edit, save; 1 MiB safety limit; UTF-8).\n- [ ] Add project-root-aware editing, code execution, web preview/deployment, and Android APK builds; these are not implemented yet.
- [ ] Connect project folders to dedicated working directories and file operations; current Projects screens manage persisted chat groups and sessions.

## Detailed delivery gates

| Workstream | Required real-world acceptance test | Status |
|---|---|---|
| AI providers | Send a real request through each configured provider; validate timeout, quota, cancellation, and fallback | Existing upstream capability; MegaApp integration audit pending |
| Projects | Create/rename/delete a project, persist its workspace, create/open/move files, reopen after app restart | Existing session-group UI works; dedicated project filesystem pending |
| Source editor | Open a user-selected text/source file or a writable PRoot text file, edit, save and reopen; both editors enforce size/type limits | Implemented in Studio; CI/device validation pending |
| Code execution | Run a selected project command in the intended sandbox, capture stdout/stderr/exit code, enforce approval and cancellation | Pending |
| Web development | Create a template, install dependencies, start local server, preview on device, export/deploy with user approval | Pending |
| Android builds | Build a sample Android project, verify APK package/signature, install beside production app | Pending |
| Linux/terminal | Run real commands, verify process lifecycle, storage limits, cancellation and app restart recovery | Existing subsystem; MegaApp end-to-end test pending |
| Browser/device | Verify browsing, file access and each Android bridge against granted permissions | Existing subsystems; dashboard-level validation pending |
| Extensions/agents | Install/disable an extension, validate declared capabilities, require approval for privileged actions | Pending integration audit |
| Reliability | Unit + integration tests, clean install/upgrade, low-storage/network-loss handling, device smoke test | Pending |

A feature is marked complete only after its implementation is connected to navigation, its failure states are handled, automated checks pass, and the relevant end-to-end test has evidence. A screen or placeholder alone never satisfies a delivery gate.

## Current install identities

| Build | Application ID | Purpose |
|---|---|---|
| Existing Minis X release | com.minis.x | Keep installed production app |
| MegaApp Lab debug/perf | com.minis.x.lab | Side-by-side development/testing |
| Upstream OpenMinis | com.openminis.app | Remains separate |

The debug suffix is deliberate. Do not remove it merely to make a test APK look like a release APK.
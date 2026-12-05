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
- [ ] Complete a GitHub Actions debug build and install smoke test. A successful APK artifact has not yet been produced or verified.

### Phase 1 — workspace shell (first slice)
- [x] Add a MegaApp workspace dashboard in the Android Compose app.
- [x] Open the dashboard by default only in debuggable builds; release builds retain the original sessions-first entry.
- [x] Add a workspace shortcut to the existing session-list toolbar.
- [x] Connect dashboard destinations to the existing chat, projects, terminal, providers, skills, Linux/rootfs, and settings screens.
- [ ] Implement the Studio editor/build/preview workflow; the current Studio tile is an explicit placeholder, not a working code builder.
- [ ] Add project creation and project-file actions beyond the existing project directory.

## Current install identities

| Build | Application ID | Purpose |
|---|---|---|
| Existing Minis X release | com.minis.x | Keep installed production app |
| MegaApp Lab debug/perf | com.minis.x.lab | Side-by-side development/testing |
| Upstream OpenMinis | com.openminis.app | Remains separate |

The debug suffix is deliberate. Do not remove it merely to make a test APK look like a release APK.
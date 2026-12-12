<!-- ÜRETİLDİ: scripts/ozel/atlas.py — elle düzenlemeyin. -->

# Araç haritası — araç → dosya → rol kemeri

| Araç | Dosya | Satır | Kimin kemerinde |
|---|---|---|---|
| `browser_use` | `AgentTools.kt` | 336 | adversary, critic, engineer, fact_checker, privacy, researcher, reviewer, security, ux_designer |
| `file_edit` | `FileEditTool.kt` | 16 | data_engineer, debugger, documenter, editor, engineer |
| `file_read` | `FileReadTool.kt` | 12 | accessibility, adversary, analyst, critic, data_engineer, debugger, documenter, editor, engineer, fact_checker, privacy, product, researcher, reviewer, security, synthesizer, tester, ux_designer |
| `file_write` | `FileWriteTool.kt` | 16 | data_engineer, debugger, documenter, editor, engineer, tester |
| `journal` | `JournalTool.kt` | 38 | debugger, documenter, engineer, researcher, reviewer |
| `memory_get` | `AgentTools.kt` | 413 | adversary, analyst, critic, debugger, documenter, engineer, fact_checker, product, researcher, reviewer, synthesizer, tester |
| `memory_write` | `AgentTools.kt` | 397 | analyst, documenter, engineer, researcher, reviewer, synthesizer |
| `note` | `NoteTool.kt` | 38 | accessibility, adversary, analyst, critic, data_engineer, debugger, documenter, editor, engineer, fact_checker, privacy, product, researcher, reviewer, security, synthesizer, tester, ux_designer |
| `plan` | `PlanTool.kt` | 38 | — |
| `read_image` | `ReadImageTool.kt` | 12 | accessibility, adversary, critic, debugger, documenter, engineer, researcher, reviewer, ux_designer |
| `screen` | `ScreenTool.kt` | 48 | — |
| `shell_execute` | `AgentTools.kt` | 317 | analyst, data_engineer, debugger, engineer, security, tester |
| `team_run` | `AgentTools.kt` | 252 | — |
| `verify` | `VerifyTool.kt` | 37 | accessibility, adversary, analyst, critic, data_engineer, debugger, documenter, engineer, fact_checker, privacy, product, researcher, reviewer, security, synthesizer, tester, ux_designer |

> Kemerde hiçbir role bağlı olmayan araç (3): `plan`, `screen`, `team_run`

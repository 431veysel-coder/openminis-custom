<!-- ÜRETİLDİ: scripts/ozel/yasam.py — elle düzenlemeyin. -->

# Şema — depo ve uygulama

## Depo şeması (kök)

| Dizin/Dosya | Dosya | Satır | Ne |
|---|---|---|---|
| `.githooks` | 2 | — | Commit/push kapıları |
| `.ozel` | 25 | — |  |
| `BUILDING.md` | 1 | 304 | kök dosyası |
| `CONTRIBUTING.md` | 1 | 214 | kök dosyası |
| `FORK.md` | 1 | 501 | kök dosyası |
| `LICENSE` | 1 | 674 | kök dosyası |
| `PRIVACY.md` | 1 | 176 | kök dosyası |
| `README.md` | 1 | 271 | kök dosyası |
| `SECURITY.md` | 1 | 176 | kök dosyası |
| `THIRD_PARTY_LICENSES.md` | 1 | 64 | kök dosyası |
| `assets` | 3 | — | Ortak varlıklar |
| `deps` | 457 | — | Yerel bağımlılık derleme betikleri |
| `docs` | — | — | Belgeler; `harita/`, `atlas/`, `yasam/` üretilir |
| `docs_note37.py` | 1 | 128 | kök dosyası |
| `packs` | 2 | — |  |
| `patch_gate.py` | 1 | 50 | kök dosyası |
| `patch_mode.py` | 1 | 89 | kök dosyası |
| `patch_text.py` | 1 | 27 | kök dosyası |
| `patch_voice.py` | 1 | 37 | kök dosyası |
| `patch_wire38.py` | 1 | 41 | kök dosyası |
| `scripts` | 174 | — | Geliştirme ve kapı betikleri |
| `src` | 4059 | — | Uygulama kaynakları (ios + android + shared) |
| `tools_patch_strings.py` | 1 | 78 | kök dosyası |

## Uygulama şeması — katmanlar

| Paket | Dosya | Satır | Ortalama |
|---|---|---|---|
| `ui` | 366 | 163321 | 446 |
| `agent` | 149 | 32289 | 216 |
| `sandbox` | 74 | 26454 | 357 |
| `data` | 108 | 26390 | 244 |
| `provider` | 52 | 17396 | 334 |
| `city` | 32 | 11256 | 351 |
| `speech` | 42 | 11106 | 264 |
| `config` | 28 | 8707 | 310 |
| `backup` | 27 | 8567 | 317 |
| `debug` | 17 | 7679 | 451 |
| `service` | 16 | 6878 | 429 |
| `browser` | 13 | 6164 | 474 |
| `auth` | 17 | 4731 | 278 |
| `quota` | 6 | 4397 | 732 |
| `scheduled` | 17 | 3836 | 225 |
| `tools` | 16 | 3607 | 225 |
| `network` | 15 | 3221 | 214 |
| `ozel` | 16 | 2768 | 173 |
| `diagnostics` | 13 | 2718 | 209 |
| `offload` | 13 | 2461 | 189 |
| `policy` | 10 | 1954 | 195 |
| `crash` | 6 | 1713 | 285 |
| `share` | 7 | 1593 | 227 |
| `mcp` | 7 | 1579 | 225 |
| `webapp` | 5 | 1316 | 263 |
| `screen` | 6 | 1063 | 177 |
| `accessibility` | 4 | 897 | 224 |
| `usage` | 6 | 805 | 134 |
| `notification` | 6 | 797 | 132 |
| `logging` | 2 | 714 | 357 |
| `power` | 5 | 587 | 117 |
| `device` | 3 | 430 | 143 |
| `shared` | 4 | 376 | 94 |
| `deeplink` | 2 | 327 | 163 |
| `util` | 2 | 266 | 133 |
| `providers` | 1 | 224 | 224 |
| `remote` | 2 | 214 | 107 |
| `budget` | 1 | 183 | 183 |
| `i18n` | 2 | 148 | 74 |
| `replay` | 1 | 129 | 129 |
| `terminal` | 2 | 126 | 63 |
| `plan` | 1 | 106 | 106 |

## Katman yönü

`ui` → `agent` → `data`/`provider` → `util`/`logging` okur; ters yön yoksa katman sağlıklıdır. Aşağıdaki tablo ters importları gösterir.

| Kaynak | Hedef | Yön |
|---|---|---|
| `data` | `logging` | **geri** (18) |

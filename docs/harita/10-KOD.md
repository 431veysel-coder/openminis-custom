<!-- ÜRETİLDİ: scripts/ozel/harita.py — elle düzenlemeyin. -->

# Kod ağacı — 1120 dosya, 368587 satır

| Paket | Dosya | Satır |
|---|---|---|
| `accessibility/` | 4 | 897 |
| `agent/` | 149 | 32289 |
| `auth/` | 17 | 4731 |
| `backup/` | 27 | 8567 |
| `browser/` | 13 | 6164 |
| `budget/` | 1 | 183 |
| `city/` | 30 | 10350 |
| `config/` | 28 | 8707 |
| `crash/` | 6 | 1713 |
| `data/` | 108 | 26390 |
| `debug/` | 17 | 7679 |
| `deeplink/` | 2 | 327 |
| `device/` | 3 | 430 |
| `diagnostics/` | 13 | 2718 |
| `i18n/` | 2 | 148 |
| `logging/` | 2 | 714 |
| `mcp/` | 7 | 1579 |
| `network/` | 15 | 3221 |
| `notification/` | 6 | 797 |
| `offload/` | 13 | 2461 |
| `ozel/` | 16 | 2768 |
| `plan/` | 1 | 106 |
| `policy/` | 10 | 1954 |
| `power/` | 5 | 587 |
| `provider/` | 52 | 17396 |
| `providers/` | 1 | 224 |
| `quota/` | 6 | 4397 |
| `remote/` | 2 | 214 |
| `replay/` | 1 | 129 |
| `sandbox/` | 74 | 26454 |
| `scheduled/` | 17 | 3836 |
| `screen/` | 6 | 1063 |
| `service/` | 16 | 6878 |
| `share/` | 7 | 1593 |
| `shared/` | 4 | 376 |
| `speech/` | 42 | 11106 |
| `terminal/` | 2 | 126 |
| `tools/` | 16 | 3607 |
| `ui/` | 366 | 163321 |
| `usage/` | 6 | 805 |
| `util/` | 2 | 266 |
| `webapp/` | 5 | 1316 |

Ekran (`*Screen.kt`): **100** · UI paketi: **22**

## Nerede ne var (sabit sınırlar)

| Dizin | Sorumluluk | Kural |
|---|---|---|
| `ozel/` | çatala ait karar mantığı | Android'siz çekirdek `ozel/health/` içinde (dilim 37095) |
| `ozel/PolicyGate.kt` | onay kapısının Android tarafı | çekirdek `ApprovalInbox` ayrı, test edilebilir |
| `policy/` | risk tablosu (veri) + sınıflandırıcı (mantık) | tablo ile kod ayrı dosyada |
| `sandbox/` | PRoot, kök, kabuk, araç zinciri | en riskli alan; her dosya kendi başlığında "neden" taşır |
| `ui/` | Compose ekranları | iş mantığı yok, yalnız sunum |
| `data/` | Room, prefs, model | şema değişimi göç ister |
| `provider/` | LLM adaptörleri | sağlayıcıya özel tuhaflık burada izole |

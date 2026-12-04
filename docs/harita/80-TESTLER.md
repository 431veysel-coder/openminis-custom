<!-- ÜRETİLDİ: scripts/ozel/harita.py — elle düzenlemeyin. -->

# Testler — 7071 birim testi

| | |
|---|---|
| Birim test dosyası | 824 |
| Birim `@Test` | 7071 |
| Cihaz testi dosyası | 12 |
| Cihaz `@Test` | 124 |

| Paket | Test dosyası |
|---|---|
| `ui` | 245 |
| `provider` | 86 |
| `data` | 80 |
| `agent` | 69 |
| `backup` | 53 |
| `sandbox` | 45 |
| `speech` | 31 |
| `ozel` | 24 |
| `service` | 23 |
| `scheduled` | 15 |
| `auth` | 14 |
| `config` | 14 |

**Bu cihazda koşmuyor** (JVM/PaX: "Failed to mark memory page as executable").
Doğrulama CI'da; burada yalnız JVM'siz aynalar (`risk-corpus.py` vb.) koşar —
onlar **gölgedir**, ayrışırsa doğru olan Kotlin'dir.

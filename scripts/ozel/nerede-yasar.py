#!/usr/bin/env python3
"""nerede-yasar.py — her yeteneğin **yaşam yeri** ve eksik katmanları.

## Neden var (2026-12-13)
Kullanıcının sözü: *"her şey kodda olmaz; bazı şeylerin ekrana ihtiyacı vardır,
kullanıcının görebildiği bölümler var, noktalar var, kısımlar var."*

Ölçülen arıza: `AnayasaOrg` (24 post) yazıldı ama hiçbir ekranda yoktu;
`TeamAgentBridge` yazıldı ama çağrılmıyordu. İkisi de "kodu var, yeri yok"
sınıfı — ve hiçbir belge bunu bir arada göstermiyordu.

## Dört katman
| Katman | Ne işe yarar | Yoksa |
|---|---|---|
| `kod`   | davranış değişir | özellik yok |
| `ekran` | kullanıcı görür ve kullanır | özellik var ama erişilemez |
| `belge` | insan/ajan okur | bilgi kaybolur |
| `kapı`  | sessizce bozulmayı yakalar | bozulma fark edilmez |

Bir yetenek **dört katmanın hepsine** ihtiyaç duymaz; ama hangisinin **eksik**
olduğu yazılı olmalı. Bu araç onu ölçer.

Çıkış: 0 · 1 eksik bulundu (uyarı) · 2 ölçülemedi
"""
from __future__ import annotations

import json
import os
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
APP = ROOT / "src/android/app/src/main/java/com/openminis/app"
CIKTI = ROOT / "docs/atlas/60-NEREDE.md"
KAYIT = ROOT / "docs/ozel/yetenekler.json"

# Bir yeteneğin "ekranı var" sayılması için ekran dosyasında bu izlerden biri
# geçmeli. Gevşek tutuldu: amaç kesinlik değil, "hiç yok"u yakalamak.
IZ = {
    "anayasa": ["AnayasaOrg"],
    "ekip-kopru": ["TeamAgentBridge"],
    "uye-karne": ["MemberScore"],
    "hazir-ekip": ["ReadyTeamsScreen"],
    "model-envanter": ["ModelInventory", "ModelHealthProbe"],
    "is-temizleyici": ["JobReaper"],
    "is-uzatma": ["JobExtend"],
    "bagimlilik-kaymasi": ["bagimlilik-kaymasi"],
    "yetim-kapi": ["yetim-kapi"],
    "sorumluluk": ["sorumluluk"],
}


def oku(p: Path) -> str:
    try:
        return p.read_text(encoding="utf-8", errors="ignore")
    except OSError:
        return ""


def tara():
    ekranlar = {p.stem: oku(p) for p in (APP / "ui").rglob("*.kt")} if (APP / "ui").is_dir() else {}
    tum = {p: oku(p) for p in APP.rglob("*.kt")} if APP.is_dir() else {}
    # Kapı/araç yetenekleri Kotlin'de değil `scripts/ozel/` altında yaşar; "kod"
    # katmanı orada aranmazsa CLI araçları yanlışlıkla "kodu yok" görünür.
    for q in (ROOT / "scripts").rglob("*.py"):
        tum[q] = oku(q)
    testler = [oku(p) for p in (ROOT / "src/android/app/src/test").rglob("*.kt")]
    kapilar = {}
    kg = ROOT / "scripts/ozel/kapi.py"
    if kg.exists():
        for m in re.finditer(r'^\s{4}"([a-z0-9-]+)":\s*\(', oku(kg), re.M):
            kapilar[m.group(1)] = True
    # Belge katmanı `docs/ozel` ile sınırlı değil: `docs/atlas` ve `docs/yasam`
    # ÜRETİLEN belgelerdir ve bir yeteneğin belge katmanını onlar karşılar.
    # Ölçüldü: `nerede-yasar` kendi ürettiği `docs/atlas/60-NEREDE.md` yüzünden
    # "belge eksik" görünüyordu — aracın kendi çıktısı belge sayılmıyordu.
    belgeler = {}
    for k in ("docs/ozel", "docs/atlas", "docs/yasam", "docs/harita"):
        kok = ROOT / k
        if kok.is_dir():
            for q in kok.rglob("*.md"):
                # KENDI ÇIKTISI belge sayılmaz: 60-NEREDE.md bütün başlıkları
                # taşıdığı için her yeteneğe "belgesi var" derdi — ölçüm kendi
                # kendini doyurur, sütun anlamsızlaşırdı.
                if q.name == "60-NEREDE.md":
                    continue
                belgeler[str(q.relative_to(ROOT))] = oku(q)
    return ekranlar, tum, testler, kapilar, belgeler


def main(argv):
    if not APP.is_dir():
        print("nerede-yasar: uygulama ağacı yok (KÖR)", file=sys.stderr)
        return 2
    ekranlar, tum, testler, kapilar, belgeler = tara()

    kayit = {}
    if KAYIT.exists():
        try:
            kayit = json.loads(KAYIT.read_text(encoding="utf-8")).get("yetenekler", {})
        except ValueError:
            kayit = {}

    satirlar = []
    eksik_sayaci = 0
    for ad, kayitli in sorted(kayit.items()):
        baslik, izler = kayitli[0], kayitli[1]
        # Ucuncu alan: bu yetenekte ANLAMSIZ katmanlar (or. CLI kapisinda ekran).
        # Muafiyeti yazmak zorunlu — "eksik" demek yanlis olurdu, "gerekmez"
        # demek ise bir iddia: o yuzden gorunur bir sutunda yazilir.
        gerekmez = set(kayitli[2]) if len(kayitli) > 2 else set()
        # Dorduncu alan: bu arac `--kendini-sina` ile KENDINI test ediyor mu.
        # Sezgiyle aramak yanlis negatif uretti (olculdu: `import-denetim.py`
        # icinde `ReadyTeamsScreen` geciyor ve o dosya --kendini-sina tasiyor;
        # sezgi "testi var" dedi, oysa ekranin testi yok). Acik alan daha durust.
        kendi_sinasi = bool(kayitli[3]) if len(kayitli) > 3 else False
        kod = any(any(iz in t for iz in izler) for t in tum.values())
        ekran = any(any(iz in t for iz in izler) for t in ekranlar.values())
        test = any(any(iz in t for iz in izler) for t in testler)
        # Bir arac `--kendini-sina` tasiyorsa KENDI sinavi vardir: bu gercek bir
        # testtir (ayni dosyada, disariya bagimli olmadan kosar). Ayrica
        # aranmazsa CLI kapilari yanlislikla "testi yok" gorunur.
        if not test and kendi_sinasi:
            # Kendi sinavi: araçla AYNI adı taşıyan betikte --kendini-sina var mı.
            test = any(
                any(iz in yol.name for iz in izler) and "--kendini-sina" in t
                for yol, t in tum.items()
            )
        kapi = any(any(iz in k for iz in izler) for k in kapilar)
        belge = any(any(iz in t for iz in izler) for t in belgeler.values())
        eksik = []
        if not kod and "kod" not in gerekmez:
            eksik.append("kod")
        if not ekran and "ekran" not in gerekmez:
            eksik.append("ekran")
        # `test` ve `belge` her zaman gereklidir: muafiyeti olamaz — testi
        # olmayan kod kirildiginda sessiz kalir, belgesi olmayan karar kaybolur.
        if not test:
            eksik.append("test")
        if not belge:
            eksik.append("belge")
        eksik_sayaci += len(eksik)
        satirlar.append((baslik, kod, ekran, test, kapi, belge, eksik, gerekmez))

    if "--json" in argv:
        print(json.dumps([{"yetenek": s[0], "kod": s[1], "ekran": s[2],
                           "test": s[3], "kapi": s[4], "belge": s[5],
                           "eksik": s[6], "gerekmez": sorted(s[7])} for s in satirlar],
                         ensure_ascii=False, indent=1))
        return 0

    def isaret(v):
        return "✅" if v else "—"

    govde = [
        "# Nerede yaşar — yetenek → katman haritası",
        "",
        "> Üretilir: `python3 scripts/ozel/nerede-yasar.py`. Elle düzenlenmez.",
        "> Kaynak: `docs/ozel/yetenekler.json`.",
        "",
        "**Her şey kodda olmaz.** Bir yeteneğin kullanıcıya ulaşması için ekran,",
        "bozulmaması için test, bilinmesi için belge gerekir. Aşağıdaki tablo hangi",
        "yetenekte hangi katmanın **eksik** olduğunu söyler.",
        "",
        "| Yetenek | Kod | Ekran | Test | Kapı | Belge | Eksik | Bu yetenekte gerekmez |",
        "|---|---|---|---|---|---|---|---|",
    ]
    for baslik, kod, ekran, test, kapi, belge, eksik, gerekmez in satirlar:
        govde.append("| %s | %s | %s | %s | %s | %s | %s | %s |" % (
            baslik, isaret(kod), isaret(ekran), isaret(test), isaret(kapi), isaret(belge),
            ", ".join(eksik) if eksik else "—",
            ", ".join(sorted(gerekmez)) if gerekmez else "—"))
    govde += [
        "",
        "## Nasıl okunur",
        "",
        "- **Ekran eksik** → özellik var ama kullanıcı ulaşamıyor. Ya ekran yazılır ya",
        "  yetenek kaldırılır; sessizce durması en kötüsü.",
        "- **Test eksik** → kod var, kırıldığında kimse fark etmez.",
        "- **Kapı eksik** → belge/kod ayrışması sessizce büyür.",
        "- **Belge eksik** → sonraki kişi (insan ya da ajan) neden böyle olduğunu bilmez.",
        "",
    ]
    CIKTI.parent.mkdir(parents=True, exist_ok=True)
    CIKTI.write_text("\n".join(govde) + "\n", encoding="utf-8")
    print("nerede-yasar: %d yetenek · %d eksik katman → %s"
          % (len(satirlar), eksik_sayaci, CIKTI.relative_to(ROOT)))

    if "--check" in argv:
        return 1 if eksik_sayaci else 0
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

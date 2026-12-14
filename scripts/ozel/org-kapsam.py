#!/usr/bin/env python3
"""[2026-12-14] **org-kapsam kapısı** — kurum şeması kaynakla uyuşuyor mu?

## Neden bu kapı

Kullanıcı: *"fazlalıkları çıkaralım, planlayıcı bölümünü de bunun en başına
ekleyelim, hazır ekiplerimiz de bulunsun, hazır ekiplerin hepsi aktif olacak
bana göre bir diyagramda yapmamız gerek."*

`OrgSchema.kt` bir **iddia** taşır: "20 ekip, 70 masa". Bu kapı iddiayı
**kaynak ağacına** karşı doğrular. Kapı yoksa şema zamanla çürür ve
diyagram yalan söyler — en sinsi hata sınıfı (görsel inandırıcı, veri yanlış).

## Denetimler

1. **Çift tanım yok**: aynı Anayasa departmanı iki kez, aynı FISE masası iki kez.
2. **Bağ bütünlüğü**: her kenarın iki ucu da şemada var (sanal düğümler dahil).
3. **Rol kaybı yok**: silinen şablonların tekil rolleri hâlâ bir yerde yaşıyor.
4. **Konum çakışması yok**: iki düğüm aynı hücreye oturamaz.
5. **Sayı dürüstlüğü**: `totalSeats()` katman 2'yi saymaz.

## Kapsam bekçisi

Kaç düğüm ve kaç kenar gördüğünü **yazar**. Kapı körse (0 düğüm) kırmızı
yanar — "hiçbir şey görmedim" ile "her şey yolunda" aynı renkte olmamalı.
"""
from __future__ import annotations

import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ORG = ROOT / "src/android/app/src/main/java/com/openminis/app/agent/org"
SCHEMA = ORG / "OrgSchema.kt"
ROUTES = ORG / "OrgRoutes.kt"
TEAM = ROOT / "src/android/app/src/main/java/com/openminis/app/agent/team"

# Silinen şablonların tekil rolleri — bu roller başka yerde yaşamak zorunda.
# Ölçüldü: `ux_designer` ve `accessibility` YALNIZ `product_design`'da ekip yuvası.
TEKIL_ROLLER = ["ux_designer", "accessibility", "privacy", "documenter"]


def oku(p: Path) -> str:
    return p.read_text(encoding="utf-8") if p.exists() else ""


def dugumler(schema: str) -> list[dict]:
    """`Node(...)` çağrılarını ayrıştır.

    [2026-12-14] Adlandırılmış argüman da kabul edilir: `layer = 0`,
    `seat = GridPos(0,0)`, `memberCount = 4`. İlk sürüm yalnız sıralıyı
    okuyordu ve planlayıcı ("layer = 0" yazılmış) hiç görülmedi — kapı
    yanlış kırmızı yaktı. Normalize et, sonra tek kalıp uygula.
    """
    schema = re.sub(r"\b(layer|seat|memberCount|wideOf)\s*=\s*", "", schema)
    out = []

    # [2026-12-14] İkinci biçim: `n("id", "ad", Group.X, katman, kolon, satır)`.
    # Üye sayısı artık OrgRoster'dan türetiliyor, literal yok — kapı yalnız
    # yapıyı görür.
    for m in re.finditer(
        r'\bn\(\s*"([^"]+)"\s*,\s*"([^"]+)"\s*,\s*Group\.(\w+)\s*,\s*(\d+)\s*,'
        r'\s*(\d+)\s*,\s*(\d+)\s*\)',
        schema,
    ):
        out.append(
            dict(id=m.group(1), ad=m.group(2), grup=m.group(3), katman=int(m.group(4)),
                 kolon=int(m.group(5)), satir=int(m.group(6)), uye=None)
        )
    # Node("id", "başlık", Group.X, <katman>, GridPos(c,r), <n> ...
    for m in re.finditer(
        r'Node\(\s*"([^"]+)"\s*,\s*"([^"]+)"\s*,\s*Group\.(\w+)\s*,\s*(?:layer\s*=\s*)?(\d+)\s*,'
        r'\s*GridPos\((\d+)\s*,\s*(\d+)\)\s*,\s*(\d+)',
        schema,
    ):
        out.append(
            dict(id=m.group(1), ad=m.group(2), grup=m.group(3), katman=int(m.group(4)),
                 kolon=int(m.group(5)), satir=int(m.group(6)), uye=int(m.group(7)))
        )
    return out


def ana() -> int:
    hatalar: list[str] = []
    uyarilar: list[str] = []

    schema = oku(SCHEMA)
    if not schema:
        print("[KIRMIZI] org-kapsam  OrgSchema.kt yok")
        return 2

    d = dugumler(schema)
    if len(d) < 10:
        # Kapsam bekçisi: kapı körse yeşil yanmasın.
        print(f"[KIRMIZI] org-kapsam  yalnız {len(d)} düğüm ayrıştırıldı — kapı kör")
        return 2

    # 1) çift tanım
    idler = [x["id"] for x in d]
    cift = {i for i in idler if idler.count(i) > 1}
    if cift:
        hatalar.append(f"çift düğüm: {sorted(cift)}")

    # 2) konum çakışması
    konum = [(x["kolon"], x["satir"]) for x in d]
    cakisan = {k for k in konum if konum.count(k) > 1}
    if cakisan:
        hatalar.append(f"konum çakışması: {sorted(cakisan)}")

    # 3) planlayıcı var mı ve katman 0 mı
    plan = [x for x in d if x["grup"] == "PLAN"]
    if len(plan) != 1:
        hatalar.append(f"planlayıcı tek olmalı, {len(plan)} bulundu")
    elif plan[0]["katman"] != 0:
        hatalar.append("planlayıcı katman 0 değil")

    # 4) bağ bütünlüğü — hem sabit hem DÖNGÜDE üretilen uçlar şemada olmalı
    kenarlar = re.findall(r'Edge\("([^"]+)",\s*"([^"]+)"', schema)
    sanal = set(re.findall(r'virtualIds[^=]*=\s*setOf\(([^)]*)\)', schema))
    sanal_ids = set()
    for s in sanal:
        sanal_ids |= set(re.findall(r'"([^"]+)"', s))
    bilinen = set(idler) | sanal_ids
    # edges() gövdesindeki sabit uçlar: "planlayici", "genel-yonetici", "lider"
    govde = schema[schema.find("fun edges()"):] if "fun edges()" in schema else ""
    for u in set(re.findall(r'"([a-z][a-z0-9:-]+)"', govde)):
        if u in bilinen:
            continue
        # yalnız kimlik görünümlü olanlar denetlenir (etiketler Türkçe cümle)
        if "-" in u or ":" in u or u in ("planlayici", "lider"):
            hatalar.append(f"edges() içinde şemada olmayan uç: {u}")

    # 5) rol kaybı — silinen şablonların tekil rolleri hâlâ yaşıyor mu
    katalog = oku(TEAM / "TeamTemplateCatalog.kt")
    anayasa = oku(TEAM / "AnayasaOrg.kt")
    for r in TEKIL_ROLLER:
        if f'"{r}"' not in katalog and f'"{r}"' not in anayasa:
            hatalar.append(f"rol kayboldu: {r}")

    # 6) silinen şablonlar geri gelmemiş
    for silinen in ("research_validation", "business_finance"):
        if f'id = "{silinen}"' in katalog:
            hatalar.append(f"kopya şablon geri geldi: {silinen}")

    # 7) sayı dürüstlüğü — totalSeats katman 2'yi dışlıyor mu
    if "layer <= 1" not in schema and "it.layer <= 1" not in schema:
        uyarilar.append("totalSeats katman filtresi görülmedi — çift sayım riski")

    # 8) güzergâh dosyası
    if not oku(ROUTES):
        hatalar.append("OrgRoutes.kt yok — hareket tablosuz")

    # ── sonuç ────────────────────────────────────────────────────────
    kapsam = (
        f"{len(d)} düğüm · {len(kenarlar)} bağ · "
        f"{len({x['grup'] for x in d})} küme"
    )
    if hatalar:
        print(f"[KIRMIZI] org-kapsam  {kapsam}")
        for h in hatalar:
            print(f"           ✗ {h}")
        return 1
    print(f"[   OK  ] org-kapsam  {kapsam}" + (f" · {len(uyarilar)} uyarı" if uyarilar else ""))
    for u in uyarilar:
        print(f"           ! {u}")
    return 0


def kendini_sina() -> int:
    """Örnek veriyle kapının gerçekten kırmızı yanabildiğini kanıtla."""
    ornek = {
        "cift": 'Node("a","A",Group.DEP,1,GridPos(0,0),2)\nNode("a","A",Group.DEP,1,GridPos(1,0),2)',
        "cakisan": 'Node("a","A",Group.DEP,1,GridPos(0,0),2)\nNode("b","B",Group.DEP,1,GridPos(0,0),2)',
    }
    gecerli = 0
    for ad, metin in ornek.items():
        d = dugumler(metin)
        idler = [x["id"] for x in d]
        konum = [(x["kolon"], x["satir"]) for x in d]
        if ad == "cift" and {i for i in idler if idler.count(i) > 1}:
            gecerli += 1
        if ad == "cakisan" and {k for k in konum if konum.count(k) > 1}:
            gecerli += 1
    toplam = len(ornek)
    print(f"[   {'OK  ' if gecerli == toplam else 'KIRMIZI'}] org-kapsam --kendini-sina  {gecerli}/{toplam}")
    return 0 if gecerli == toplam else 1


if __name__ == "__main__":
    sys.exit(kendini_sina() if "--kendini-sina" in sys.argv else ana())

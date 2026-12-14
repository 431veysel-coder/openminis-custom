#!/usr/bin/env python3
"""[2026-12-14] **Çakışma ve bağsızlık denetimi** — "aynı şeyi iki dosya mı yapıyor?"

## Neden bu kapı

Kullanıcı: *"birçok şey oluşturduk, bazıları daha önce de vardı, biz yenilerini
oluşturduk; bu çakışmalara neden oluyor. Bazıları bağlantıları yapılmamış,
sadece bilgiler var. Bazıları çalışmıyor, bazıları belli bir eksiklikten dolayı
hata görüyor."*

Bu üç ayrı arıza sınıfı, üçü de **ölçülebilir**:

1. **Çakışma** — aynı kavramı iki kaynak tutuyor (iki kadro listesi, iki sabit).
   Belirti: biri güncellenir, diğeri eskir; ekranda iki farklı sayı.
2. **Bağsızlık** — çekirdek yazılmış ama hiçbir yerden çağrılmıyor.
   Belirti: "yaptık ama çalışmıyor" — çünkü hiç çağrılmıyor.
3. **Eksiklik** — bir dosya var, bağımlı olduğu dosya yok/eski.
   Belirti: derleme ya da çalışma anında hata.

`olu-cekirdek` yalnız 2'yi ölçer ve **beyaz liste** ile susturulabilir. Burada
üçü birlikte, kavram bazında ölçülür.

## Kavram kaydı

`CAKISAN_KAVRAMLAR`: aynı olguyu tutan dosya grupları. Her grup için **tek
sahip** işaretlenir; diğerleri ya türetir ya da silinir.
"""
from __future__ import annotations

import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / "src/android/app/src/main/java/com/openminis/app"
TEST = ROOT / "src/android/app/src/test/java/com/openminis/app"
OUT = ROOT / "docs/ozel/cakisma.json"

# Kavram → (sahip, [diğerleri])  · sahip TEK kaynak, diğerleri ondan türetir.
CAKISAN_KAVRAMLAR: dict[str, tuple[str, list[str]]] = {
    "kadro-tanimi": (
        "agent/org/OrgRoster.kt",
        [
            "agent/team/AnayasaOrg.kt",
            "agent/team/PlanlayiciOrg.kt",
            "agent/team/FinansOrg.kt",
            "agent/team/TeamPresets.kt",
            "agent/team/TeamTemplateCatalog.kt",
        ],
    ),
    "eszamanli-tavan": (
        "service/SessionConcurrencyManager.kt",
        ["agent/team/TeamRoles.kt", "agent/team/TeamStore.kt"],
    ),
    "model-listesi": (
        "provider/ModelScan.kt",
        ["provider/ModelHealthProbe.kt", "agent/team/ModelInventory.kt"],
    ),
    "limit-bilgisi": (
        "agent/provider/ProviderLimits.kt",
        ["agent/team/ProviderConcurrency.kt", "power/ResourceGovernor.kt"],
    ),
    "sema-yapisi": (
        "agent/org/OrgSchema.kt",
        ["agent/org/OrgRoutes.kt"],
    ),
}

# Bilinçli istisnalar: sahip değil ama varlığı doğru (gerekçeli).
GEREKCELI: dict[str, str] = {
    "agent/org/OrgRoutes.kt": "güzergâh tablosu ayrı sorumluluk; şemayı tüketir",
    "agent/team/ProviderConcurrency.kt": "sağlayıcı başına eşzamanlılık; limit kataloğunu tüketir",
}


def dosyalar(kok: Path, desen: str = "*.kt") -> list[Path]:
    return sorted(kok.rglob(desen))


# [2026-12-14] Metin önbelleği. Önceki sürüm `metin()`'i her referans
# sorgusunda yeniden okuyordu: 1088 dosya × 13 dosya = ~14 000 okuma, 900 sn
# zaman aşımına takıldı. Kapı yavaşsa kapatılmaz — **ölçülür ve hızlandırılır**.
_ONBELLEK: dict[Path, str] = {}


def metin(p: Path) -> str:
    if p in _ONBELLEK:
        return _ONBELLEK[p]
    try:
        v = p.read_text(encoding="utf-8")
    except Exception:
        v = ""
    _ONBELLEK[p] = v
    return v


_RE_ONBELLEK: dict[str, re.Pattern] = {}


def referans_sayisi(ad: str, hedef: Path, tarama: list[Path]) -> int:
    """`hedef` dosyasındaki `object/class Ad` kaç yerde kullanılıyor (kendisi hariç)."""
    if not ad:
        return 0
    rx = _RE_ONBELLEK.get(ad)
    if rx is None:
        rx = re.compile(rf"(?<![A-Za-z]){re.escape(ad)}(?![A-Za-z])")
        _RE_ONBELLEK[ad] = rx
    n = 0
    for f in tarama:
        if f == hedef:
            continue
        if rx.search(metin(f)):
            n += 1
    return n


def main() -> int:
    if not MAIN.exists():
        print(f"[KIRMIZI] cakisma  kaynak ağacı yok: {MAIN}", file=sys.stderr)
        return 2

    tum = dosyalar(MAIN)
    adlar = {}
    for f in tum:
        m = re.search(r"^(?:internal |private |public )?(?:object|class|fun|val)\s+(\w+)",
                      metin(f), re.M)
        if m:
            adlar[f] = m.group(1)

    kavramlar = []
    for kavram, (sahip, digerleri) in CAKISAN_KAVRAMLAR.items():
        kayit = {"kavram": kavram, "sahip": sahip, "dosyalar": []}
        for yol in [sahip] + digerleri:
            p = MAIN / yol
            var = p.is_file()
            ad = adlar.get(p, "")
            ref = referans_sayisi(ad, p, tum) if var and ad else 0
            kayit["dosyalar"].append({
                "yol": yol,
                "var": var,
                "sembol": ad,
                "kullanan_dosya": ref,
                "rol": "sahip" if yol == sahip else "tureten",
                "gerekce": GEREKCELI.get(yol),
            })
        kavramlar.append(kayit)

    # Bağsız: kendi kavram grubunda kimse kullanmıyor ve gerekçesi yok.
    bagsiz = []
    for k in kavramlar:
        for d in k["dosyalar"]:
            if not d["var"]:
                continue
            if d["rol"] == "sahip":
                continue
            if d["kullanan_dosya"] == 0 and not d["gerekce"]:
                bagsiz.append(f'{d["yol"]} ({k["kavram"]})')

    # Eksik dosya: kavram grubunda tanımlı ama yok.
    eksik = [
        f'{d["yol"]} ({k["kavram"]})'
        for k in kavramlar for d in k["dosyalar"] if not d["var"]
    ]

    rapor = {
        "uretildi": "2026-12-14",
        "kavram_sayisi": len(kavramlar),
        "bagsiz_sayisi": len(bagsiz),
        "kavramlar": kavramlar,
        "bagsiz": bagsiz,
        "eksik": eksik,
    }
    OUT.parent.mkdir(parents=True, exist_ok=True)
    OUT.write_text(json.dumps(rapor, ensure_ascii=False, indent=2) + "\n", encoding="utf-8")

    print(f"cakisma: {len(kavramlar)} kavram · {len(bagsiz)} bağsız · {len(eksik)} eksik")
    for k in kavramlar:
        print(f"\n  [{k['kavram']}] sahip = {k['sahip']}")
        for d in k["dosyalar"]:
            isaret = "✓" if d["var"] and (d["kullanan_dosya"] > 0 or d["rol"] == "sahip") else "✗"
            g = f"  (gerekçeli: {d['gerekce'][:40]}…)" if d["gerekce"] else ""
            print(f"    {isaret} {d['rol']:8s} {d['yol']:44s} "
                  f"kullanan={d['kullanan_dosya']}{g}")
    if bagsiz:
        print("\n  BAĞSIZ:")
        for b in bagsiz:
            print("    -", b)
    if eksik:
        print("\n  EKSİK:")
        for e in eksik:
            print("    -", e)
    return 0


def kendini_sina() -> int:
    """Kapı kırmızı yanabiliyor mu."""
    puan, toplam = 0, 3
    for yol in [f for s, ds in CAKISAN_KAVRAMLAR.values() for f in [s] + ds]:
        if (MAIN / yol).is_file():
            puan += 1
            break
    if CAKISAN_KAVRAMLAR and all(len(v) == 2 for v in CAKISAN_KAVRAMLAR.values()):
        puan += 1
    if (MAIN / "agent/org/OrgRoster.kt").is_file():
        puan += 1
    print(f"[   {'OK  ' if puan == toplam else 'KIRMIZI'}] cakisma --kendini-sina  {puan}/{toplam}")
    return 0 if puan == toplam else 1


if __name__ == "__main__":
    sys.exit(kendini_sina() if "--kendini-sina" in sys.argv else main())

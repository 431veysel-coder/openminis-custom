#!/usr/bin/env python3
"""[2026-12-08 · g187] **bag** — defter ↔ DURUM ↔ plan: üçü aynı şeyi mi söylüyor?

## Kullanıcının sorusu

"Yapacağın işleri unutmamak için görev listesine ekliyorsun, planı da ekliyorsun;
ama bu ikisi birbiriyle ilişkili mi, birbirinden haberleri var mı? Hedef bölümüne
ekledik, haberi var mı? Sonuçta bunlar birbiriyle alakalı olmalı değil mi?"

## Ölçülen arıza

Aynı olgu **dört yerde** yazılıyor ve hiçbiri diğerini denetlemiyordu:

| Yer | Ne tutuyor | Kim yazıyor |
|---|---|---|
| `gorevler.json` | 16 açık görev (asıl kaynak) | `gorev.py` |
| `docs/ozel/DURUM.json` | `bitti` / `siradaki` / `yapiliyor` | elle + üretici |
| `docs/ozel/plan-snapshot.json` | plan çipinin ağacı | `plan-uret.py` |
| plan çipi (cihaz) | görünen liste | `plan` aracı |

Bugün pano `defter 18 · plan 21` diye yakaladı. Kullanıcı ekranda 21 görüp
defterde 18 okusa hangisinin doğru olduğunu bilemezdi.

## Denetim

1. **Sayı** — `len(defter açık)` == `len(DURUM.siradaki + DURUM.yapiliyor)`.
2. **Kimlik** — her açık görevin `gNNN` kimliği DURUM'da geçiyor mu; DURUM'da
   olup defterde **kapalı** olan varsa "bitmiş ama hâlâ sırada" → kırmızı.
3. **Kanıt** — `DURUM.bitti` içindeki her kaydın `kanit` alanı dolu mu (K1).
4. **Amaç** — `DURUM.amac` dolu mu ve kisitlar yeni kararla çelişiyor mu
   (ör. "yerel derleme YOK" kısıtı artık **yanlış** — g189 ile çürüdü).

4. madde bu kapının asıl değeri: **kısıt yalanı**. `kisitlar` içinde "JVM bu
cihazda çalışmıyor" yazıyor; oysa bugün kotlinc 194 sn'de 1 036 dosya derledi.
Eski doğru, bugün yanlış — ve kimse denetlemiyordu.

## Kullanım

    python3 scripts/ozel/bag-denetim.py
    python3 scripts/ozel/bag-denetim.py --kendini-sina
"""
import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DEFTER = Path("/var/minis/shared/gorevler.json")
DURUM = ROOT / "docs/ozel/DURUM.json"
SNAPSHOT = ROOT / "docs/ozel/plan-snapshot.json"

# Kısıt metninde geçerse ÇÜRÜTÜLMÜŞ sayılan ifadeler → neden çürüdü.
CURUTULMUS = {
    "JVM bu cihazda çalışmıyor":
        "g189 (2026-12-08): Termux JDK 21 + kotlinc 2.5.0 çalışıyor; "
        "1 036 dosya 194 sn'de denetleniyor",
    "yerel derleme YOK":
        "g189: yerel TİP DENETİMİ var (194 sn). Tam APK derlemesi hâlâ CI'da "
        "(aapt2 yok) — kısıt DARALTILMALI, silinmemeli",
}


def yukle(p, varsayilan):
    try:
        return json.loads(Path(p).read_text(encoding="utf-8"))
    except Exception:
        return varsayilan


def denetle(defter, durum, snapshot=None):
    hatalar, bilgi = [], []
    acik = [g for g in defter if g.get("durum") == "acik"]
    acik_id = {g["id"] for g in acik}

    sirada = durum.get("siradaki") or []
    yapiliyor = durum.get("yapiliyor") or []
    durum_id = set()
    for x in list(sirada) + list(yapiliyor):
        k = x.get("kaynak", "")
        if k.startswith("defter:"):
            durum_id.add(k.split(":", 1)[1])

    bilgi.append(f"defter {len(acik)} açık · DURUM {len(durum_id)} · "
                 f"snapshot {(snapshot or {}).get('count', 0) if isinstance(snapshot, dict) else len(snapshot or [])}")

    # 1 — sayı
    if acik_id != durum_id:
        eksik = sorted(acik_id - durum_id)
        fazla = sorted(durum_id - acik_id)
        if eksik:
            hatalar.append(f"DURUM'da YOK: {', '.join(eksik[:6])}"
                           f"{' …' if len(eksik) > 6 else ''} (defterde açık)")
        if fazla:
            hatalar.append(f"defterde KAPALI ama DURUM'da duruyor: "
                           f"{', '.join(fazla[:6])}")

    # 2 — bitti kanıtı (K1)
    for b in durum.get("bitti") or []:
        if not (b.get("kanit") or "").strip():
            hatalar.append(f"bitti '{b.get('id', '?')}': KANIT yok (K1)")

    # 3 — amaç dolu mu
    amac = durum.get("amac") or []
    if not amac:
        hatalar.append("DURUM.amac boş — plan neye hizmet ettiğini söylemiyor")

    # 4 — kısıt yalanı
    for k in durum.get("kisitlar") or []:
        for ifade, neden in CURUTULMUS.items():
            if ifade in k:
                hatalar.append(f"ÇÜRÜMÜŞ KISIT: '{ifade}' — {neden}")

    return hatalar, bilgi


def sina():
    ok = True
    d = [{"id": "g1", "durum": "acik"}, {"id": "g2", "durum": "acik"}]
    du = {"siradaki": [{"kaynak": "defter:g1"}, {"kaynak": "defter:g2"}],
          "bitti": [{"id": "g0", "kanit": "CI yeşil"}], "amac": ["x"], "kisitlar": []}
    h, _ = denetle(d, du)
    ok1 = not h
    print(f"  {'✓' if ok1 else '✗'} tam eşleşme → yeşil")
    ok = ok and ok1

    du2 = dict(du); du2["siradaki"] = [{"kaynak": "defter:g1"}]
    h, _ = denetle(d, du2)
    ok2 = any("DURUM'da YOK" in x for x in h)
    print(f"  {'✓' if ok2 else '✗'} defterde açık, DURUM'da yok → kırmızı")
    ok = ok and ok2

    du3 = dict(du); du3["kisitlar"] = ["Yerel derleme YOK: JVM bu cihazda çalışmıyor"]
    h, _ = denetle(d, du3)
    ok3 = any("ÇÜRÜMÜŞ KISIT" in x for x in h)
    print(f"  {'✓' if ok3 else '✗'} çürümüş kısıt → kırmızı (g189 çürüttü)")
    ok = ok and ok3

    du4 = dict(du); du4["bitti"] = [{"id": "g0", "kanit": ""}]
    h, _ = denetle(d, du4)
    ok4 = any("KANIT yok" in x for x in h)
    print(f"  {'✓' if ok4 else '✗'} kanıtsız 'bitti' → kırmızı (K1)")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] bag-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()
    defter = yukle(DEFTER, [])
    durum = yukle(DURUM, {})
    snap = yukle(SNAPSHOT, {})
    h, b = denetle(defter, durum, snap)
    for x in b:
        print(f"   ~ {x}")
    for x in h[:8]:
        print(f"   - {x}")
    print(f"[{'KIRMIZI' if h else '   OK  '}] bag  {len(h)} uyuşmazlık")
    return 1 if h else 0


if __name__ == "__main__":
    sys.exit(main())

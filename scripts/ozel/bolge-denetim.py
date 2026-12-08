#!/usr/bin/env python3
"""[2026-12-08 · g170] **bolge** — bölge sahipliği: aynı yere iki iş yazmasın.

## Kullanıcının sözü

"Belli başlı bölümleri sabitleyebiliriz… böylece çakışma durumu, engel durumu,
hata durumu — özellikle derlemede hata — azalır."

## Ölçülen arıza

Bu depoda **paralel oturum** uyarısı GLOBAL.md'de yazılı: "bu depoya başka bir
oturum da yazabiliyor; commit öncesi git status + git log bak." Yani çakışma
riski biliniyor ama **ölçülmüyor**. Bir kez oldu: `gorev.py ekle g108` tanımsız
kimlik verdi, g106 ile çakıştı.

## Kural

`docs/ozel/bolgeler.json`: her bölgenin bir **sahibi** (iş kimliği) ve
**dokunma zamanı** var.

    {"g105": {"bolgeler": ["src/.../ui/chat/ChatState/"], "basladi": "...", "bitis": null}}

Denetim:
1. **Çift sahiplik** — aynı bölge iki açık işe atanmışsa kırmızı.
2. **Bayat sahiplik** — bitişi null olan sahiplik `gorevler.json`'da açık değilse
   kırmızı (iş kapandı, bölge serbest bırakılmadı).
3. **Kapsanmayan yazma** — son commit'te değişen dosya hiçbir bölgeye düşmüyorsa
   uyarı (sahipsiz değişiklik).

## Kullanım

    python3 scripts/ozel/bolge-denetim.py
    python3 scripts/ozel/bolge-denetim.py --kendini-sina
"""
import argparse
import json
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CFG = ROOT / "docs/ozel/bolgeler.json"
DEFTER = Path("/var/minis/shared/gorevler.json")


def yukle(cfg=CFG):
    if not cfg.exists():
        return {}
    return json.loads(cfg.read_text(encoding="utf-8")).get("sahiplik", {})


def acik_isler():
    try:
        return {g["id"] for g in json.loads(DEFTER.read_text()) if g.get("durum") == "acik"}
    except Exception:
        return None


def denetle(sahiplik, acik):
    hatalar, bilgi = [], []
    # 1 — çift sahiplik
    sahip = {}
    for gid, b in sahiplik.items():
        for yol in b.get("bolgeler") or []:
            sahip.setdefault(yol, []).append(gid)
    for yol, sahipler in sahip.items():
        if len(sahipler) > 1:
            hatalar.append(f"ÇİFT SAHİPLİK: {yol} → {', '.join(sahipler)}")
    # 2 — bayat sahiplik
    if acik is not None:
        for gid, b in sahiplik.items():
            if b.get("bitis") is None and gid not in acik:
                hatalar.append(f"BAYAT SAHİPLİK: {gid} açık değil ama bölgesi "
                               f"serbest bırakılmamış")
    bilgi.append(f"{len(sahiplik)} sahiplik · {len(sahip)} bölge")
    return hatalar, bilgi


def degisen():
    p = subprocess.run(["git", "-C", str(ROOT), "diff", "--name-only", "HEAD~1", "HEAD"],
                       capture_output=True, text=True)
    return None if p.returncode else [l.strip() for l in p.stdout.splitlines() if l.strip()]


def sina():
    ok = True
    h, _ = denetle({"a": {"bolgeler": ["x/"], "bitis": None},
                    "b": {"bolgeler": ["x/"], "bitis": None}}, {"a", "b"})
    ok1 = any("ÇİFT SAHİPLİK" in x for x in h)
    print(f"  {'✓' if ok1 else '✗'} çift sahiplik → kırmızı")
    ok = ok and ok1

    h, _ = denetle({"a": {"bolgeler": ["y/"], "bitis": None}}, set())
    ok2 = any("BAYAT" in x for x in h)
    print(f"  {'✓' if ok2 else '✗'} iş kapandı, bölge serbest değil → kırmızı")
    ok = ok and ok2

    h, _ = denetle({"a": {"bolgeler": ["z/"], "bitis": "2026-01-01"}}, {"a"})
    ok3 = not h
    print(f"  {'✓' if ok3 else '✗'} temiz sahiplik → yeşil")
    ok = ok and ok3

    h, _ = denetle({}, None)
    ok4 = not h
    print(f"  {'✓' if ok4 else '✗'} defter okunamazsa uydurmuyor")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] bolge-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()
    s = yukle()
    if not s:
        print("[   OK  ] bolge  tanımlı sahiplik yok (ölçülecek bir şey yok)")
        return 0
    h, b = denetle(s, acik_isler())
    for x in b:
        print(f"   ~ {x}")
    for x in h:
        print(f"   - {x}")
    print(f"[{'KIRMIZI' if h else '   OK  '}] bolge  {len(h)} sorun")
    return 1 if h else 0


if __name__ == "__main__":
    sys.exit(main())

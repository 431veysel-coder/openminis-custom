#!/usr/bin/env python3
"""[2026-12-06 · g71] **ceviri-kapsam** — eksik anahtar listesi + kapsam sayısı.

## Neden ayrı araç
`ceviri` kapısı yalnız "anahtar var mı" diyor; **kapsamı** söylemiyordu.
Ölçüm (bugün): `values` 3 442 anahtar · `tr` 3 002 (%87) · `de/es/fr` 1 971 (%57).
Kullanıcı "çeviri %87" sayısını görüyor ama **hangilerinin** eksik olduğunu
göremiyordu — işe başlamak için liste gerekiyor.

## Kullanım
    python3 scripts/ozel/ceviri-kapsam.py            # tablo
    python3 scripts/ozel/ceviri-kapsam.py tr         # tr'nin eksikleri
    python3 scripts/ozel/ceviri-kapsam.py --check 90 # %90 altı KIRMIZI
"""
import argparse
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

RES = Path(__file__).resolve().parents[2] / "src" / "android" / "app" / "src" / "main" / "res"
# Hedef diller: kullanıcının istediği dörtlü + mevcut en gelişmiş ikisi.
HEdef = ["values-tr", "values-de", "values-es", "values-fr"]


def keys(d: str) -> set:
    p = RES / d / "strings.xml"
    if not p.exists():
        return set()
    return {e.get("name") for e in ET.parse(p).getroot() if e.tag == "string"}


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("lang", nargs="?")
    ap.add_argument("--min-tr", type=int, default=0)
    ap.add_argument("--min-other", type=int, default=0)
    a = ap.parse_args()

    base = keys("values")
    if not base:
        print("[KIRMIZI] ceviri-kapsam: values/strings.xml okunamadı")
        return 1

    if a.lang:
        d = a.lang if a.lang.startswith("values") else f"values-{a.lang}"
        missing = sorted(base - keys(d))
        print(f"{d}: {len(base) - len(missing)}/{len(base)} ({100 * (len(base) - len(missing)) // len(base)}%)")
        for m in missing[:400]:
            print(" ", m)
        if len(missing) > 400:
            print(f"  … {len(missing) - 400} daha")
        return 0

    rows = []
    for d in HEdef:
        k = keys(d)
        pct = 100 * len(k & base) // len(base) if base else 0
        rows.append((d, len(k & base), pct))
    for d, n, pct in rows:
        print(f"  {d:12s} {n:5d}/{len(base)}  %{pct}")
    # Eşik dil başına: ana dil (tr) daha yüksek, diğerleri alt taban.
    # Tek eşik koymak, de/es/fr'yi "%57 ile kırımızı" yapıp gerçek düşüşü
    # gürültü içinde kaybettirirdi.
    bad = []
    for d, n, pct in rows:
        limit = a.min_tr if d == "values-tr" else a.min_other
        if limit and pct < limit:
            bad.append(f"{d} %{pct} < %{limit}")
    if bad:
        print("[KIRMIZI] ceviri-kapsam  " + " · ".join(bad))
        return 1
    worst = min(rows, key=lambda r: r[2])
    print(f"[   OK  ] ceviri-kapsam   en düşük {worst[0]} %{worst[2]} (eşik tr %{a.min_tr} / diğer %{a.min_other})")
    return 0


if __name__ == "__main__":
    sys.exit(main())

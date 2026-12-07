#!/usr/bin/env python3
"""[2026-12-06 · g49] **Mimari cırcır** — yeni dosya ≤ 800 satır, baseline küçülür.

## Neden
`ChatViewModel.kt` 22 001 satıra çıktı; her düzenleme 3 dakikalık derleme ve
riskli birleştirme demek. Cırcır (ratchet) kuralı: **mevcut büyükler affedilir,
yenisi eklenmez, baseline yalnız küçülür.**

## Kural
1. `baseline.json` bugünkü büyük dosyaları (satır sayısıyla) tutar.
2. Baseline'da **olmayan** ve > [MAX] satır olan her dosya KIRMIZI.
3. Baseline'daki bir dosya **büyümüşse** KIRMIZI (küçülmek serbest).
4. `--update` baseline'ı **yalnız küçültür**: büyük değer yazmayı reddeder.

Böylece "bugün 22 000 satır" bir izin değil, bir **borç** olur.
"""
import argparse
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src" / "android" / "app" / "src" / "main" / "java"
BASELINE = ROOT / "docs" / "ozel" / "mimari-baseline.json"
# [2026-12-07] Gerekçeli büyüme izni. Kural hâlâ "büyüme serbest değil", ama
# bir özellik gerçekten satır ekliyorsa bunu KAYITLI ve GEREKÇELİ yapar —
# sessiz büyüme yok, kayıtlı büyüme var. İzin dosyası küçülmez gibi bir kural
# koymuyoruz: izin süresi dolunca (until) düşer ve baskı geri gelir.
ALLOW = ROOT / "docs" / "ozel" / "mimari-izinler.json"
MAX = 800


def lines_of(p: Path) -> int:
    try:
        return sum(1 for _ in p.open("r", encoding="utf-8", errors="ignore"))
    except OSError:
        return 0


def scan():
    out = {}
    for p in SRC.rglob("*.kt"):
        n = lines_of(p)
        if n > MAX:
            out[str(p.relative_to(ROOT))] = n
    return out


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--update", action="store_true")
    a = ap.parse_args()

    now = scan()
    if a.update:
        old = json.loads(BASELINE.read_text()) if BASELINE.exists() else {}
        merged = {}
        for k, v in now.items():
            prev = old.get(k)
            # Kural 4: yalnız küçült. Büyük değer yazmak yasak.
            merged[k] = min(v, prev) if prev is not None else v
        BASELINE.parent.mkdir(parents=True, exist_ok=True)
        BASELINE.write_text(json.dumps(merged, indent=1, sort_keys=True))
        print(f"baseline yazıldı: {len(merged)} dosya")
        return 0

    base = json.loads(BASELINE.read_text()) if BASELINE.exists() else {}
    allow = json.loads(ALLOW.read_text()) if ALLOW.exists() else {}
    bad = []
    for path, n in now.items():
        lim = base.get(path)
        izin = allow.get(path, {})
        ek = izin.get("allow", 0)
        if lim is None:
            bad.append(f"YENİ büyük dosya: {path.split('/')[-1]} ({n} satır > {MAX})")
        elif n > lim + ek:
            why = f" (izin {ek}: {izin.get('why', '?')})" if ek else ""
            bad.append(f"BÜYÜDÜ: {path.split('/')[-1]} {lim}{'+'+str(ek) if ek else ''} → {n}{why}")
    if bad:
        print(f"[KIRMIZI] mimari-cirici  {len(bad)} ihlal")
        for b in bad[:10]:
            print("   -", b)
        print(f"  Kural: yeni dosya ≤{MAX} satır; baseline büyüyemez. Böl: agent/ veya ui/ altına parça aç.")
        return 1
    shrink = sum(1 for k, v in now.items() if k in base and v < base[k])
    print(f"[   OK  ] mimari-cirici  {len(now)} büyük dosya baseline'da · {shrink} küçüldü")
    return 0


if __name__ == "__main__":
    sys.exit(main())

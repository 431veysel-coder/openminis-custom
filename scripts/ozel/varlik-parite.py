#!/usr/bin/env python3
"""varlik-parite.py — iOS ve Android'in PAYLAŞTIĞI varlıklar aynı mı?

## Neden var (P1-4)
`src/ios/Resources/models-dev-api.json` (5,0 MB) ve
`src/android/app/src/main/assets/models-dev-api.json` (5,0 MB) **aynı dosya**.
Aynısı `jieba.dict.utf8` (4,9 MB) için de geçerli.

Toplam ~20 MB iki kopya. Sorun yer değil, **sapma**: biri güncellenip diğeri
güncellenmezse iki platform farklı model listesi gösterir ve kimse fark etmez.
`parite` kapısı bunu yakalamıyor (yalnız sabit sayıları karşılaştırıyor).

## Kural
Aynı içerikli olduğu **ölçülmüş** çiftler eşleşmeye devam etmeli. Biri
değişirse bu bir karardır: ya ikisi de güncellenir ya da çift listeden çıkarılır.

Çıkış: 0 uyumlu · 1 sapma
"""
from __future__ import annotations

import hashlib
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
IOS = ROOT / "src/ios/Resources"
AND = ROOT / "src/android/app/src/main/assets"

# (iOS yolu, Android yolu) — 2026-12-02'de md5 ile AYNI ölçüldü.
CIFTLER = [
    ("models-dev-api.json", "models-dev-api.json"),
    ("jieba.dict.utf8", "jieba/jieba.dict.utf8"),
]


def md5(p: Path) -> str | None:
    try:
        return hashlib.md5(p.read_bytes()).hexdigest()
    except OSError:
        return None


def main() -> int:
    sorun = 0
    for i, a in CIFTLER:
        pa, pb = IOS / i, AND / a
        ha, hb = md5(pa), md5(pb)
        if ha is None or hb is None:
            print("varlik-parite: %s ya da %s YOK (çift listeden çıkarılmalı)"
                  % (pa.relative_to(ROOT), pb.relative_to(ROOT)))
            sorun += 1
            continue
        if ha != hb:
            print("varlik-parite: SAPMA — %s (%s…) ≠ %s (%s…)"
                  % (i, ha[:8], a, hb[:8]))
            print("  İki platform aynı dosyayı paylaşmalı. Karar ver:")
            print("  ya ikisini de güncelle, ya çifti CIFTLER'den çıkar.")
            sorun += 1
    if sorun:
        print("varlik-parite: %d sorun" % sorun)
        return 1
    print("varlik-parite: %d çift uyumlu" % len(CIFTLER))
    return 0


if __name__ == "__main__":
    sys.exit(main())

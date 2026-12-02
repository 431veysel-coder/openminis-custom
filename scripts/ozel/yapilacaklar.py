#!/usr/bin/env python3
"""yapilacaklar.py — plan dosyası bayat mı?

## Neden var (H-033)
`YAPILACAKLAR.md` 30 sürüm geride kaldı (`.45` damgası, gerçek `.75`) ve
kimse fark etmedi: "ne yapılacak" diye açan **yanlış** cevap alıyordu.
Bayat plan, planın olmamasından kötüdür — yanlış yöne götürür.

## Kural
Damga satırındaki tarih `STALE_DAYS`'den eskiyse **uyarı** (kırmızı değil):
plan her sürümde değişmek zorunda değil; ama 30 gün sessizse gözden
kaçmıştır.

Çıkış: 0 taze/yok · 1 bayat
"""
import datetime
import os
import re
import sys

YOL = "docs/ozel/YAPILACAKLAR.md"
STALE_DAYS = 21


def main() -> int:
    if not os.path.exists(YOL):
        print("yapilacaklar: dosya yok (sorun değil)")
        return 0
    t = open(YOL, encoding="utf-8").read()
    m = re.search(r"Durum:\*\*\s*(\d{4})-(\d{2})-(\d{2})", t)
    if not m:
        print("yapilacaklar: damga okunamadı — 'Durum: YYYY-MM-DD' yaz")
        return 1
    tarih = datetime.date(int(m.group(1)), int(m.group(2)), int(m.group(3)))
    yas = (datetime.date.today() - tarih).days
    if yas > STALE_DAYS:
        print("yapilacaklar: BAYAT — damga %s (%d gün önce, eşik %d)"
              % (tarih, yas, STALE_DAYS))
        return 1
    print("yapilacaklar: taze (%d gün)" % yas)
    return 0


if __name__ == "__main__":
    sys.exit(main())

#!/usr/bin/env python3
"""[2026-12-06 · g90] **xml-kapi** — dizeler dosyaları gerçekten XML mi?

## Ölçülen arıza
`.153` derlemesi 5 dakika yandı: `values-tr/strings.xml:3046` içinde
"Uyarı < kritik < budama" yazıyordu. `<` bir XML ayırıcısı; `&lt;` olmalıydı.
Yerel `ceviri` kapısı anahtarları sayıyor ama **ayrıştırmıyor**, bu yüzden yeşil
yanıyordu. Sonuç: 5 dk compile + 1 düzeltme turu = 10 dakika.

## Kural
Her `res/values*/**.xml` **ayrıştırılabilir** olmalı. Ayrıca `<string>` içinde
kaçırılmamış `<` ya da `&` varsa adıyla söylenir (satır numarasıyla).
"""
import sys
import xml.etree.ElementTree as ET
from pathlib import Path

RES = Path(__file__).resolve().parents[2] / "src" / "android" / "app" / "src" / "main" / "res"


def main() -> int:
    if not RES.exists():
        print("[KIRMIZI] xml-kapi: res dizini yok")
        return 1
    files = sorted(RES.glob("values*/**/*.xml"))
    bad = []
    for f in files:
        try:
            ET.parse(f)
        except ET.ParseError as e:
            bad.append((f, str(e)))
    if bad:
        print(f"[KIRMIZI] xml-kapi      {len(bad)}/{len(files)} dosya bozuk")
        for f, e in bad:
            print(f"   - {f.relative_to(RES)}: {e}")
        print("  Kural: dize içinde '<' → '&lt;', '&' → '&amp;' (XML ayrıştırıcı şart).")
        return 1
    print(f"[   OK  ] xml-kapi        {len(files)} XML dosyası ayrıştırıldı")
    return 0


if __name__ == "__main__":
    sys.exit(main())

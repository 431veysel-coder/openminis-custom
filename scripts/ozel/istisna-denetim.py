#!/usr/bin/env python3
"""[2026-12-08 · g185] **istisna** — her yazılı istisna gerçek mi, test edilmiş mi?

## Kullanıcının sözü

"Sessiz istisna yok, yazılı olacak demişsin ama burayı detaylı bir şekilde
yapmamız gerek; çünkü **ne için** yazıyor, **neden** yazıyor, **neye dayanarak**
bunları söyledi/yazdı, **gerçek mi, test etti mi**?"

Bu, "yazılı istisna" kuralının **eksik yarısıydı**. Ben `// allow-touch: gerekçe`
yazdım ve kapı kabul etti — ama gerekçenin **doğru olup olmadığını kimse
denetlemedi**. Yani kural, kendi kendini imzalayan bir izin kâğıdıydı.

## Kural: istisnanın 4 alanı zorunlu

Her istisna şu dördünü taşır; biri eksikse **kırmızı**:

| Alan | Soru | Örnek |
|---|---|---|
| `NEDEN` | ne için yazıldı | "6 yeni kapı kaydı" |
| `DAYANAK` | neye dayanarak | "CI koşu 48140643177 YEŞİL" |
| `DOĞRULAMA` | nasıl test edildi | "kapi.py 46 → 52, mevcut kapı bozulmadı" |
| `SINIR` | nereye kadar geçerli | "yalnız kayıt satırı; eşik değişimi kapsam dışı" |

`SINIR` en önemlisi: sınırsız izin, kilit değil kapı deliğidir.

## Üçüncü kural: **tarih zorunlu**

Tarihsiz istisna yaşlanır. `2026-12-08` biçiminde tarih yoksa kırmızı.

## Dördüncü kural: **doğrulama iddiası denetlenebilir olmalı**

`DOĞRULAMA` alanında bir **koşu numarası** (`koşu 12345`), bir **sayı ölçümü**
(`46 → 52`, `0 ihlal`) ya da bir **test adı** geçmeli. "test edildi" gibi
denetlenemez ifade kırmızı — bu, iddia denetiminin (g184) buradaki karşılığı.

## Kullanım

    python3 scripts/ozel/istisna-denetim.py
    python3 scripts/ozel/istisna-denetim.py --liste
    python3 scripts/ozel/istisna-denetim.py --kendini-sina
"""
import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
AGACLAR = ["src/android/app/src", "scripts", ".github/workflows", "docs/ozel"]
UZANTI = {".kt", ".kts", ".py", ".yml"}

ETIKET = "allow-touch"
ALANLAR = ["NEDEN", "DAYANAK", "DOĞRULAMA", "SINIR"]
TARIH = re.compile(r"\b20\d\d-\d\d-\d\d\b")
# Denetlenebilir kanıt: koşu no, sayı ölçümü, test adı, dosya adı.
# KANIT: yalnız DENETLENEBİLİR biçimler. Çıplak "test edildi" kabul edilmez —
# bu sınıfın varlık sebebi tam olarak o: kanıtsız iddia.
KANIT = re.compile(
    r"(koşu\s+\d{4,}|#\d{4,}|\d+\s*→\s*\d+|\d+\s*/\s*\d+|"
    r"\d+\s+(?:vaka|senaryo|kapı|ihlal|dosya|satır)|"
    r"\b\d+\s*%)")


def dosyalar(root=ROOT):
    out = []
    for a in AGACLAR:
        d = root / a
        if d.is_dir():
            out += [p for p in d.rglob("*") if p.is_file() and p.suffix in UZANTI]
    return out


def bul(dosyalar_, root=ROOT):
    """→ (gecerli, hatalar). Her istisna = etiketten sonraki 12 satır."""
    gecerli, hatalar = [], []
    for p in dosyalar_:
        try:
            satirlar = p.read_text(encoding="utf-8", errors="ignore").splitlines()
        except Exception:
            continue
        try:
            ad = str(p.relative_to(root))
        except ValueError:
            ad = p.name
        for i, l in enumerate(satirlar):
            # İstisna her zaman bir YORUM satırıdır. Sına kurgusundaki
            # `write_text("// allow-touch...")` bir string, istisna değil.
            # Etiket, yorum işaretinden HEMEN sonra gelmeli. Açıklama metni
            # içindeki (backtick'li) geçiş istisna değildir.
            if not re.match(r"^\s*(//|#|\*|/\*)\s*" + ETIKET, l):
                continue
            blok = "\n".join(satirlar[i:i + 14])
            eksik = [a for a in ALANLAR if a not in blok]
            if eksik:
                hatalar.append(f"{ad}:{i+1} — eksik alan: {', '.join(eksik)}")
                continue
            if not TARIH.search(blok):
                hatalar.append(f"{ad}:{i+1} — tarih yok (yaşlanır)")
                continue
            d = re.search(r"DOĞRULAMA:(.+)", blok)
            if d and not KANIT.search(d.group(1)):
                hatalar.append(
                    f"{ad}:{i+1} — DOĞRULAMA denetlenemez: "
                    f"'{d.group(1).strip()[:40]}' (koşu no / ölçüm / test adı gerek)")
                continue
            gecerli.append(f"{ad}:{i+1}")
    return gecerli, hatalar


def sina():
    import tempfile
    d = Path(tempfile.mkdtemp())
    ok = True

    p = d / "a.kt"
    p.write_text("// allow-touch: gerekçesiz\nfun x(){}\n", encoding="utf-8")
    _, h = bul([p], root=d)
    ok1 = any("eksik alan" in x for x in h)
    print(f"  {'✓' if ok1 else '✗'} gerekçesiz istisna → kırmızı")
    ok = ok and ok1

    tam = ("// allow-touch: 2026-12-08\n"
           "// NEDEN: x\n// DAYANAK: y\n// DOĞRULAMA: test edildi\n// SINIR: z\n")
    p.write_text(tam, encoding="utf-8")
    _, h = bul([p], root=d)
    ok2 = any("denetlenemez" in x for x in h)
    print(f"  {'✓' if ok2 else '✗'} 'test edildi' (kanıtsız iddia) → kırmızı")
    ok = ok and ok2

    tam2 = ("// allow-touch: 2026-12-08\n"
            "// NEDEN: x\n// DAYANAK: y\n"
            "// DOĞRULAMA: koşu 48140643177 YEŞİL, 46 → 52 kapı\n// SINIR: z\n")
    p.write_text(tam2, encoding="utf-8")
    g, h = bul([p], root=d)
    ok3 = g and not h
    print(f"  {'✓' if ok3 else '✗'} tam + kanıtlı istisna → kabul")
    ok = ok and ok3

    p.write_text(tam.replace("2026-12-08\n", ""), encoding="utf-8")
    _, h = bul([p], root=d)
    ok4 = any("tarih yok" in x for x in h)
    print(f"  {'✓' if ok4 else '✗'} tarihsiz istisna → kırmızı")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] istisna-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--liste", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()
    g, h = bul(dosyalar())
    if a.liste:
        for x in g:
            print(f"   📝 {x}")
    for x in h:
        print(f"   - {x}")
    print(f"[{'KIRMIZI' if h else '   OK  '}] istisna  {len(g)} kanıtlı · {len(h)} eksik")
    return 1 if h else 0


if __name__ == "__main__":
    sys.exit(main())

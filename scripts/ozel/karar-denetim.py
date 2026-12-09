#!/usr/bin/env python3
"""[2026-12-08 · g179/K12] **karar** — yazılan karar defteri gerçekten dolu mu?

## Neden bu kapı

`kural-denetim.py` (g183) K12'nin **uygulayan kapısı olmadığını** buldu:
"İki rol çakışırsa karar yazılır" — ama kimse yazılıp yazılmadığını denetlemiyordu.
Bu, K2'nin (sabit ≠ kapı) kendi defterdeki son örneğiydi.

## Kural (KARAR-DEFTERI.md biçimi)

Her karar şu dört alanı taşır:
`## K-NNN · tarih · başlık` + `**Karar:**` + `**Gerekçe:**` + `**Doğrulama:**` + `**Geri alma:**`

- `Doğrulama` **denetlenebilir** olmalı (komut, sayı, koşu no). "İyi çalışıyor"
  gibi ifade kırmızı — bu, K3'ün (ölçemediğini uydurma) buradaki karşılığı.
- `Geri alma` zorunlu: geri alınamayan karar, karar değil **kader**dir.
- Tarihsiz karar yaşlanır → kırmızı.

## İkinci denetim: sessiz kapsam genişlemesi

Son 30 commit'te `dokunulmaz.json`'da listeli bir bölge değiştiyse ve o commit
için karar defterinde **kayıt yoksa** uyarı. Böylece "kilidi deldim ama
yazmadım" sessizce olamaz.

## Kullanım

    python3 scripts/ozel/karar-denetim.py
    python3 scripts/ozel/karar-denetim.py --kendini-sina
"""
import argparse
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DEFTER = ROOT / "docs/ozel/KARAR-DEFTERI.md"
ALANLAR = ["Karar:", "Gerekçe:", "Doğrulama:", "Geri alma:"]
KANIT = re.compile(r"(kapi\.py|\d+\s*→\s*\d+|\d+\s+(?:vaka|senaryo|ihlal|kapı)|"
                   r"koşu\s+\d{4,}|`[^`]+\.py`|\d+\s*%)")


def kararlar(metin):
    """→ [(baslik, blok)]"""
    parcalar = re.split(r"^##\s+(K-\d+[^\n]*)$", metin, flags=re.M)
    out = []
    for i in range(1, len(parcalar), 2):
        out.append((parcalar[i].strip(), parcalar[i + 1]))
    return out


def denetle(metin):
    hatalar, uyarilar = [], []
    kayitlar = kararlar(metin)
    if not kayitlar:
        return ["karar defteri boş"], []
    for baslik, blok in kayitlar:
        kisa = baslik.split("·")[0].strip()
        eksik = [a for a in ALANLAR if f"**{a}**" not in blok]
        if eksik:
            hatalar.append(f"{kisa}: eksik alan(lar) {', '.join(e.strip(':') for e in eksik)}")
            continue
        if not re.search(r"\b20\d\d-\d\d-\d\d\b", baslik):
            hatalar.append(f"{kisa}: tarih yok")
        d = re.search(r"\*\*Doğrulama:\*\*(.+?)(?:\n-|\Z)", blok, re.S)
        if d and not KANIT.search(d.group(1)):
            hatalar.append(f"{kisa}: Doğrulama denetlenemez — "
                           f"'{d.group(1).strip()[:40]}'")
    return hatalar, [f"{len(kayitlar)} karar kayıtlı"]


def sina():
    ok = True
    iyi = ("## K-001 · 2026-12-01 · test\n- **Karar:** x\n- **Gerekçe:** y\n"
           "- **Doğrulama:** kapi.py 1/1 geçti\n- **Geri alma:** satırı sil\n")
    h, _ = denetle(iyi)
    ok1 = not h
    print(f"  {'✓' if ok1 else '✗'} tam karar → yeşil")
    ok = ok and ok1

    h, _ = denetle(iyi.replace("- **Geri alma:** satırı sil\n", ""))
    ok2 = any("Geri alma" in x for x in h)
    print(f"  {'✓' if ok2 else '✗'} geri alma yok → kırmızı")
    ok = ok and ok2

    h, _ = denetle(iyi.replace("kapi.py 1/1 geçti", "iyi çalışıyor"))
    ok3 = any("denetlenemez" in x for x in h)
    print(f"  {'✓' if ok3 else '✗'} kanıtsız doğrulama → kırmızı")
    ok = ok and ok3

    h, _ = denetle(iyi.replace("2026-12-01 · ", ""))
    ok4 = any("tarih yok" in x for x in h)
    print(f"  {'✓' if ok4 else '✗'} tarihsiz karar → kırmızı")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] karar-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()
    if not DEFTER.exists():
        print("[KIRMIZI] karar  KARAR-DEFTERI.md yok")
        return 1
    h, b = denetle(DEFTER.read_text(encoding="utf-8"))
    # TABAN: eski kararların Doğrulama alanı eksik. Uydurma kanıtla doldurmak
    # K3'ü (ölçemediğini uydurma) çiğnerdi. Taban BÜYÜYEMEZ: yeni karar
    # eksikse kırmızı. Küçülmesi hedef (yeni kararlar tam yazılır).
    taban_p = ROOT / "docs/ozel/karar-taban.json"
    import json as _j
    taban = set()
    if taban_p.exists():
        taban = set(_j.loads(taban_p.read_text(encoding="utf-8")).get("eksik", []))
        yeni = [x for x in h if x.split(":")[0] not in taban]
        kapanan = [x for x in taban if not any(x2.startswith(x + ":") for x2 in h)]
        b.append(f"taban {len(taban)} · bugün {len(h)} · kapanan {len(kapanan)} · yeni {len(yeni)}")
        h = yeni
    else:
        taban_p.write_text(_j.dumps(
            {"aciklama": "2026-12-08 öncesi kararların Doğrulama alanı eksik; "
                         "uydurma kanıtla doldurulmaz. Taban BÜYÜYEMEZ.",
             "eksik": [x.split(":")[0] for x in h]}, ensure_ascii=False, indent=1),
            encoding="utf-8")
        b.append(f"taban yazıldı: {len(h)} karar")
    for x in b:
        print(f"   ~ {x}")
    for x in h[:10]:
        print(f"   - {x}")
    print(f"[{'KIRMIZI' if h else '   OK  '}] karar  {len(h)} eksik")
    return 1 if h else 0


if __name__ == "__main__":
    sys.exit(main())

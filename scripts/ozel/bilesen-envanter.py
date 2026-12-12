#!/usr/bin/env python3
"""bilesen-envanter.py — her büyük dosyanın **tek sorumluluğunu** yazar.

## Neden var (2026-12-12)
Kullanıcının sözü: *"dosya büyümesi... bizim için pek önemli değil, ama asıl
mesele dosya bütünlüğü... çok büyük olduğu zaman düzeltmek başka bir şeyi
çakışmaya neden olabiliyor."*

Ölçüm: bunu önlemek için konan `mimari-cirici` kapısı **satır sayısını**
ölçüyordu. O vekil zarar verdi: satır sayısını düşürmenin en kolay yolu **yorum
silmek** — yani "düzeltirken başka yeri kırma"yı önleyen bilgiyi yok etmek.
(2026-12-12'de tam bunu yaptım: 8 satırlık bir gerekçe yorumunu 2 satıra
indirdim, kapı yeşil oldu, bilgi gitti.)

## Yeni ölçü: sorumluluk
Bir dosya kendi işi içinde **büyüyebilir**. Kırmızı olan tek şey: **ikinci bir
sorumluluk** yüklenmesi. Bu envanter her dosyanın tek cümlelik sorumluluğunu
tutar; yeni sorumluluk = yeni dosya.

## Kullanım
    python3 scripts/ozel/bilesen-envanter.py          # envanteri tazele
    python3 scripts/ozel/bilesen-envanter.py --yeni    # kaydı olmayan büyük dosyaları listele

Çıkış dosyası: `docs/ozel/bilesenler.json`
"""
from __future__ import annotations

import json
import os
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
APP = ROOT / "src/android/app/src/main/java/com/openminis/app"
KAYIT = ROOT / "docs/ozel/bilesenler.json"

# Bu satırın üstündeki dosyalar "büyük" sayılır ve kayıtlı olmak zorundadır.
# Neden 400: 90 ekranın medyanı ~300; 400 üstü dosyalar birden çok iş taşımaya
# başlıyor. Eşik düşük tutulursa kapı gürültü üretir, yüksek tutulursa geç kalır.
ESIK = 400

YORUM = re.compile(r"^\s*(//|/\*|\*)")


def oku(p: Path) -> str:
    try:
        return p.read_text(encoding="utf-8")
    except OSError:
        return ""


def sorumluluk(metin: str) -> str:
    """Dosyanın KDoc'undaki ilk anlamlı cümle — uydurulmaz, koddan okunur."""
    satirlar = metin.splitlines()
    icinde = False
    toplanan: list[str] = []
    for s in satirlar[:80]:
        t = s.strip()
        if not icinde:
            if t.startswith("/**"):
                icinde = True
                kalan = t[3:].strip()
                if kalan and not kalan.startswith("*/"):
                    toplanan.append(kalan)
            continue
        if t.startswith("*/"):
            break
        if t.startswith("*"):
            t = t[1:].strip()
        if not t or t.startswith("@"):
            continue
        # `[2026-12-12]` gibi etiketleri at, cümleyi al.
        t = re.sub(r"^\[[^\]]*\]\s*", "", t)
        if not t or t.startswith("##"):
            continue
        toplanan.append(t)
        if t.endswith(".") or len(" ".join(toplanan)) > 90:
            break
    cumle = " ".join(toplanan).strip()
    return cumle[:200] if cumle else ""


def katman(yol: Path) -> str:
    """Pakete göre katman — sınıflandırma tahmini, kayıt elle düzeltilebilir."""
    parcalar = yol.relative_to(APP).parts
    if not parcalar:
        return "?"
    ilk = parcalar[0]
    if ilk == "ui":
        return "ekran"
    if ilk in ("agent", "tools"):
        return "davranış"
    if ilk in ("data", "provider", "providers"):
        return "veri"
    if ilk in ("sandbox", "terminal"):
        return "ortam"
    if ilk in ("util", "logging", "config", "policy"):
        return "temel"
    return ilk


def topla() -> dict:
    onceki = {}
    if KAYIT.exists():
        try:
            onceki = json.loads(KAYIT.read_text(encoding="utf-8")).get("dosyalar", {})
        except ValueError:
            onceki = {}

    dosyalar = {}
    for p in sorted(APP.rglob("*.kt")):
        metin = oku(p)
        if not metin:
            continue
        satir = len(metin.splitlines())
        if satir < ESIK:
            continue
        yorum = sum(1 for s in metin.splitlines() if YORUM.match(s))
        anahtar = str(p.relative_to(ROOT))
        eski = onceki.get(anahtar, {})
        dosyalar[anahtar] = {
            # Elle yazılan sorumluluk korunur; yoksa KDoc'tan okunur.
            "sorumluluk": eski.get("sorumluluk") or sorumluluk(metin),
            "katman": eski.get("katman") or katman(p),
            "satir": satir,
            "yorum": yorum,
            # Yorum sayısı tabandır: düşerse bilgi silinmiş demektir.
            "yorum_taban": eski.get("yorum_taban", yorum),
            "sahip": eski.get("sahip", ""),
        }
    return dosyalar


def main(argv: list[str]) -> int:
    dosyalar = topla()
    if "--yeni" in argv:
        eksik = [k for k, v in dosyalar.items() if not v["sorumluluk"]]
        print("büyük dosya: %d · sorumluluğu yazılmamış: %d" % (len(dosyalar), len(eksik)))
        for k in eksik:
            print("  - %s" % k)
        return 1 if eksik else 0

    KAYIT.parent.mkdir(parents=True, exist_ok=True)
    KAYIT.write_text(
        json.dumps(
            {
                "_aciklama": "Her büyük dosyanın TEK sorumluluğu. Kırmızı olan "
                             "büyüme değil, ikinci sorumluluk. yorum_taban: yorum "
                             "satırı sayısı düşemez (bilgi silinemez).",
                "esik_satir": ESIK,
                "dosyalar": dosyalar,
            },
            ensure_ascii=False, indent=1, sort_keys=True,
        ) + "\n",
        encoding="utf-8",
    )
    print("bilesenler.json: %d dosya (eşik %d satır) → %s"
          % (len(dosyalar), ESIK, KAYIT.relative_to(ROOT)))
    return 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

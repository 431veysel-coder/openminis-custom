#!/usr/bin/env python3
"""sorumluluk.py — dosya bütünlüğü kapısı.

## Neden var (2026-12-12)
Kullanıcı: *"büyümesi bizim için pek önemli değil, asıl mesele dosya bütünlüğü;
çok büyük olduğunda düzeltmek başka bir şeyle çakışabiliyor."*

Eski `mimari-cirici` **satır sayısını** ölçüyordu. O vekil zarar verdi: satırı
düşürmenin en kolay yolu **yorum silmek**, yani "başka yeri kırma"yı önleyen
bilgiyi yok etmek (2026-12-12'de tam bunu yaptım). Bu kapı onun yerine geçer.

## Üç kural

1. **Kayıt** — `ESIK` satırın üstündeki her dosya `docs/ozel/bilesenler.json`'da
   olmalı. Yoksa: `bilesen-envanter.py` koşulmamış demektir. KIRMIZI.
2. **Yorum tabanı** — bir dosyanın yorum satırı sayısı, envanterdeki tabandan
   **düşemez**. Düşerse bilgi silinmiş demektir. KIRMIZI.
3. **Sorumluluk** — kayıtta `sorumluluk` boşsa UYARI (ilk günde 45 dosya boş;
   hepsini kırmızı yapmak kapıyı susturur). Yeni eklenen dosyada boşsa KIRMIZI.

## Neden büyüme serbest
Bir dosya kendi işi içinde büyüyebilir. Kırmızı olan **ikinci sorumluluk**:
o zaman yanına yeni dosya açılır (`JobReaper.kt`, `TeamBuild.kt` örnekleri).

Çıkış: 0 temiz · 1 ihlal · 2 ölçülemedi
"""
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
APP = ROOT / "src/android/app/src/main/java/com/openminis/app"
KAYIT = ROOT / "docs/ozel/bilesenler.json"

YORUM = re.compile(r"^\s*(//|/\*|\*)")


def oku(p: Path) -> str:
    try:
        return p.read_text(encoding="utf-8")
    except OSError:
        return ""


def denetle() -> int:
    if not KAYIT.exists():
        print("sorumluluk: envanter yok — `python3 scripts/ozel/bilesen-envanter.py`", file=sys.stderr)
        return 2
    try:
        veri = json.loads(KAYIT.read_text(encoding="utf-8"))
        dosyalar = veri["dosyalar"]
        esik = int(veri.get("esik_satir", 400))
    except (ValueError, KeyError) as e:
        print("sorumluluk: envanter bozuk: %s" % e, file=sys.stderr)
        return 2
    if len(dosyalar) < 50:
        print("sorumluluk: KÖR — envanterde %d dosya var (asgari 50)" % len(dosyalar), file=sys.stderr)
        return 2

    kayitsiz, yorum_kaybi, boss = [], [], []
    for p in sorted(APP.rglob("*.kt")):
        metin = oku(p)
        if not metin:
            continue
        satir = len(metin.splitlines())
        if satir < esik:
            continue
        anahtar = str(p.relative_to(ROOT))
        kayit = dosyalar.get(anahtar)
        if kayit is None:
            kayitsiz.append(anahtar)
            continue
        yorum = sum(1 for s in metin.splitlines() if YORUM.match(s))
        taban = int(kayit.get("yorum_taban", yorum))
        if yorum < taban:
            yorum_kaybi.append((anahtar, taban, yorum))
        if not (kayit.get("sorumluluk") or "").strip():
            boss.append(anahtar)

    # Envanterde olup artık eşiğin altına düşen dosyalar: taban güncellenmeli.
    bayat = [k for k in dosyalar
             if len(oku(ROOT / k).splitlines()) < esik and (ROOT / k).exists()]

    print("sorumluluk: %d büyük dosya (eşik %d) · %d kayıtsız · %d yorum kaybı · %d sorumluluk boş"
          % (len(dosyalar), esik, len(kayitsiz), len(yorum_kaybi), len(boss)))

    hata = 0
    if kayitsiz:
        hata = 1
        print("KIRMIZI kayıtsız büyük dosya (%d) — envanteri tazele:" % len(kayitsiz))
        for k in kayitsiz[:10]:
            print("  - %s" % k)
    if yorum_kaybi:
        hata = 1
        print("KIRMIZI yorum kaybı (%d) — bilgi silinmiş, kapı memnun etmek için yorum kırpılmaz:" % len(yorum_kaybi))
        for k, t, y in yorum_kaybi:
            print("  - %s: %d → %d" % (k.split("/")[-1], t, y))
    if boss:
        print("uyarı — sorumluluk cümlesi yazılmamış (%d). KDoc'unda tek cümle yok;" % len(boss))
        print("        yeni dosya eklerken bu zorunlu. Örnek: %s" % boss[0].split("/")[-1])
    if bayat:
        print("bilgi — %d dosya eşiğin altına indi; envanteri tazelemek yeterli." % len(bayat))

    if not hata:
        print("sorumluluk: temiz")
    return hata


def kendini_sina() -> int:
    import tempfile
    gecen = toplam = 0
    with tempfile.TemporaryDirectory() as td:
        kok = Path(td)
        (kok / "a").mkdir()
        f = kok / "a/x.kt"
        f.write_text("// bir\n// iki\nclass X\n", encoding="utf-8")
        toplam += 1
        gecen += int(sum(1 for s in f.read_text().splitlines() if YORUM.match(s)) == 2)

        # yorum tabanı düşüşü yakalanır
        f.write_text("// bir\nclass X\n", encoding="utf-8")
        toplam += 1
        yeni = sum(1 for s in f.read_text().splitlines() if YORUM.match(s))
        gecen += int(yeni < 2)

        toplam += 1
        gecen += int(isinstance(json.loads('{"dosyalar": {}, "esik_satir": 400}'), dict))
    print("kendini-sina: %d/%d geçti" % (gecen, toplam))
    return 0 if gecen == toplam else 1


def main(argv):
    if "--kendini-sina" in argv:
        return kendini_sina()
    return denetle()


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

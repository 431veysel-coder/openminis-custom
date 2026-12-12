#!/usr/bin/env python3
"""surum-iddia.py — README/FORK "mevcut sürüm" satırı gerçekten mevcut mu?

## Neden var (2026-12-12)
Kullanıcının depo kataloğu "sürüm uyumsuzluğu"nu 1 numaralı tutarsızlık olarak
listeliyordu (#1). Ölçüm onu **doğruladı ve abarttı**: iddia "VERSION dosyası
ile build.gradle çelişiyor" diyordu, VERSION dosyası yok; gerçek çelişki
deponun **ön kapısında**:

    README.md:  `1.15-ozel.7` (37007)          ← 199 sürüm geride
    FORK.md:    `1.15-ozel.17` / 37098         ← 189 sürüm geride
    gerçek:     `1.15-ozel.206` / 37286

İki ay önce doğru olan satırlar bugün yalan. Kimse fark etmedi çünkü onları
okuyan bir kapı yoktu. Bir sürüm numarasını yazan ama **okuyan** bir adım yoksa
o sayı yoktur.

## Kural

Tek kaynak `src/android/app/build.gradle.kts` (`versionCode`, `versionName`).
README.md / FORK.md içinde **güncel sürümü bildiren** satır (kalıplar:
"Mevcut sürüm", "| Sürüm |") bu değerlerle eşleşmek zorunda.

FORK.md'deki **sürüm geçmişi tablosu** bilerek kapsam dışı: orada `1.15-ozel.1`
yazması doğrudur, o bir tarih kaydıdır. Kapı yalnız "bugün ne" satırına bakar.

## Düzeltme
    python3 scripts/ozel/surum-iddia.py --duzelt

Çıkış: 0 uyumlu · 1 çelişki · 2 kaynak okunamadı
"""
import os
import re
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
GRADLE = "src/android/app/build.gradle.kts"
BELGELER = ["README.md", "FORK.md"]

# "bugün hangi sürüm" iddiasını taşıyan satır kalıpları
IDDIA = re.compile(r"(Mevcut sürüm|^\>\s*\|\s*Sürüm\s*\|)", re.M)

# [2026-12-12] Ölçülen ikinci iddia sınıfı: commit sayısı.
#   README: "19 commit özel geliştirme"  ·  FORK: "73 commit ileride (2026-11-21)"
#   gerçek: fork tabanından bu yana 475 commit. İki sayı da iki aydır yanlış.
# Sayı her commit'te değişir; belgeye yazılan sayı **tanım gereği** çürür.
# Kural: ön kapı belgesi commit sayısı **bildirmez**, sürüm geçmişine bağlar.
SAYI_IDDIASI = re.compile(r"\b\d+\s+commit\s+(özel|ileride|geride)", re.I)


def surum_oku(kok: str = ROOT) -> tuple[int, str]:
    yol = os.path.join(kok, GRADLE)
    with open(yol, encoding="utf-8") as f:
        metin = f.read()
    vc = re.search(r"versionCode\s*=\s*(\d+)", metin)
    vn = re.search(r'versionName\s*=\s*"([^"]+)"', metin)
    if not vc or not vn:
        raise ValueError("versionCode/versionName okunamadı: %s" % GRADLE)
    return int(vc.group(1)), vn.group(1)


def iddia_satirlari(kok: str) -> list[tuple[str, int, str]]:
    bulunan = []
    for ad in BELGELER:
        yol = os.path.join(kok, ad)
        if not os.path.exists(yol):
            continue
        with open(yol, encoding="utf-8") as f:
            for no, satir in enumerate(f, 1):
                if IDDIA.search(satir):
                    bulunan.append((ad, no, satir.rstrip("\n")))
    return bulunan


def denetle(kok: str = ROOT) -> int:
    try:
        vc, vn = surum_oku(kok)
    except (OSError, ValueError) as e:
        print("surum-iddia: KAYNAK OKUNAMADI — %s" % e, file=sys.stderr)
        return 2

    # İkinci kural: ön kapı belgesi commit sayısı bildirmez.
    sayi_hatasi = 0
    for ad in BELGELER:
        yol = os.path.join(kok, ad)
        if not os.path.exists(yol):
            continue
        with open(yol, encoding="utf-8") as f:
            for no, satir in enumerate(f, 1):
                if SAYI_IDDIASI.search(satir):
                    sayi_hatasi = 1
                    print("KIRMIZI %s:%d — commit sayısı iddiası (her commit'te çürür)"
                          % (ad, no))
                    print("         satır: %s" % satir.strip())

    satirlar = iddia_satirlari(kok)
    if not satirlar:
        print("surum-iddia: belgede sürüm iddiası yok (sorun değil)")
        return 0

    hata = sayi_hatasi
    for ad, no, satir in satirlar:
        sayilar = re.findall(r"\b(37\d{3})\b", satir)
        adlar = re.findall(r"1\.15-ozel\.[0-9.]+", satir)
        kotu = []
        if sayilar and str(vc) not in sayilar:
            kotu.append("versionCode %s ≠ %d" % ("/".join(sayilar), vc))
        if adlar and vn not in adlar:
            kotu.append("versionName %s ≠ %s" % ("/".join(adlar), vn))
        if kotu:
            hata = 1
            print("KIRMIZI %s:%d — %s" % (ad, no, "; ".join(kotu)))
            print("         satır: %s" % satir.strip())

    if hata and not sayi_hatasi:
        print("düzelt: python3 scripts/ozel/surum-iddia.py --duzelt")
    elif sayi_hatasi:
        print("commit sayısı elle kaldırılır — sürüm geçmişine bağla, sayı yazma")
    else:
        print("surum-iddia: uyumlu (%s / %d)" % (vn, vc))
    return hata


def duzelt(kok: str = ROOT) -> int:
    """İddia satırlarındaki sürüm numaralarını tek kaynaktan yeniden yazar."""
    vc, vn = surum_oku(kok)
    degisen = 0
    for ad in BELGELER:
        yol = os.path.join(kok, ad)
        if not os.path.exists(yol):
            continue
        with open(yol, encoding="utf-8") as f:
            satirlar = f.readlines()
        yeni = []
        for satir in satirlar:
            if IDDIA.search(satir):
                s = re.sub(r"37\d{3}", str(vc), satir)
                s = re.sub(r"1\.15-ozel\.[0-9.]+", vn, s)
                if s != satir:
                    degisen += 1
                yeni.append(s)
            else:
                yeni.append(satir)
        with open(yol, "w", encoding="utf-8") as f:
            f.writelines(yeni)
    print("surum-iddia: %d satır güncellendi → %s / %d" % (degisen, vn, vc))
    return 0


def kendini_sina() -> int:
    import tempfile
    gecen = toplam = 0
    with tempfile.TemporaryDirectory() as td:
        os.makedirs(os.path.join(td, "src/android/app"))
        open(os.path.join(td, GRADLE), "w").write(
            'android {\n versionCode = 37286\n versionName = "1.15-ozel.206"\n}\n')
        open(os.path.join(td, "README.md"), "w").write("> | Sürüm | `1.15-ozel.7` (37007) |\n")
        open(os.path.join(td, "FORK.md"), "w").write(
            "| Mevcut sürüm | `1.15-ozel.17` / `versionCode 37098` |\n"
            "| Durum | **73 commit ileride** |\n"
            "| 1.15 | 1.15-ozel.10.1 | 37016 |\n")

        toplam += 1
        gecen += denetle(td) == 1                      # eski sürüm yakalanır
        toplam += 1
        gecen += denetle(td) == 1          # commit sayısı tek başına kırmızı
        toplam += 1
        gecen += duzelt(td) == 0
        # `--duzelt` commit sayısını DÜZELTEMEZ (bilerek); gerçek akışta elle kaldırılır.
        yol_f = os.path.join(td, "FORK.md")
        metin_f = open(yol_f, encoding="utf-8").read().replace(
            "| Durum | **73 commit ileride** |\n", "")
        open(yol_f, "w", encoding="utf-8").write(metin_f)
        toplam += 1
        gecen += denetle(td) == 0                       # düzeltme sonrası temiz
        metin = open(os.path.join(td, "README.md")).read()
        toplam += 1
        gecen += "1.15-ozel.206" in metin and "37286" in metin
        gecikme = open(os.path.join(td, "FORK.md")).read()
        toplam += 1
        gecen += "1.15-ozel.10.1" in gecikme
    print("kendini-sina: %d/%d geçti" % (gecen, toplam))
    return 0 if gecen == toplam else 1


def main(argv: list[str]) -> int:
    if "--kendini-sina" in argv:
        return kendini_sina()
    if "--duzelt" in argv:
        return duzelt()
    return denetle()


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

#!/usr/bin/env python3
"""harf-cakismasi.py — yalnız büyük/küçük harfte farklı iki yol var mı?

## Neden var (2026-12-12)
Depo kataloğu "repo tutarsızlıkları" listesinde bunu saymıyordu; ölçümde
**gerçek bir tane** çıktı:

    .github/PULL_REQUEST_TEMPLATE.md   ← bu çatalın şablonu (PR kabul eder)
    .github/pull_request_template.md   ← upstream'in şablonu ("PR kabul etmiyoruz")

İkisi **aynı dosya adının iki harf biçimi**. macOS/Windows (varsayılan
dosya sistemi harf duyarsız) birini sessizce eziyor: klonlayan kişi
kaybettiğini fark etmez, `git status` "değişmedi" der. GitHub ise hangisini
göstereceğini belgelemiyor.

Gerçek zarar: `CONTRIBUTING.md` bu çatalın PR **kabul ettiğini** yazıyor,
silinmiş şablon ise gelen kişiye "bu depo PR kabul etmiyor, OpenMinis'e git"
diyordu. Yani yanlış yönlendirme.

## Kural
Aynı harf-duyarsız yol iki kez geçemez. Geçerse hangi dosyanın kaldırılacağına
insan karar verir — kapı yalnız **gösterir**, silmez.

Çıkış: 0 temiz · 1 çakışma · 2 ölçülemedi
"""
import os
import subprocess
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))


def yollar(kok: str) -> list[str]:
    out = subprocess.run(["git", "-C", kok, "ls-files"], capture_output=True, text=True, check=True)
    return [s for s in out.stdout.splitlines() if s]


def denetle(kok: str = ROOT) -> int:
    try:
        izler = yollar(kok)
    except (OSError, subprocess.CalledProcessError) as e:
        print("harf-cakismasi: git ls-files çalışmadı: %s" % e, file=sys.stderr)
        return 2
    if not izler:
        print("harf-cakismasi: dosya listesi boş (KÖR)", file=sys.stderr)
        return 2

    gruplar: dict[str, list[str]] = {}
    for yol in izler:
        gruplar.setdefault(yol.lower(), []).append(yol)

    cakisan = {k: v for k, v in gruplar.items() if len(v) > 1}
    print("harf-cakismasi: %d dosya, %d çakışma" % (len(izler), len(cakisan)))
    if not cakisan:
        print("harf-cakismasi: temiz")
        return 0

    for k, v in sorted(cakisan.items()):
        print("KIRMIZI aynı yol, iki harf biçimi:")
        for yol in v:
            print("  - %s" % yol)
        print("  (harf duyarsız dosya sisteminde biri sessizce kaybolur)")
    return 1


def kendini_sina() -> int:
    import tempfile
    gecen = toplam = 0
    with tempfile.TemporaryDirectory() as td:
        subprocess.run(["git", "init", "-q", td], check=True)
        for ad in ("A.md", "a.md", "b/c.txt"):
            yol = os.path.join(td, ad)
            os.makedirs(os.path.dirname(yol) or td, exist_ok=True)
            open(yol, "w").close()
        subprocess.run(["git", "-C", td, "add", "-A"], check=True)
        # harf-duyarsız dosya sisteminde iki dosya tek dosyaya çökebilir; o
        # durumda senaryo kurulamaz ve sınav atlanır (yanlış "geçti" demez).
        if len(yollar(td)) < 3:
            print("kendini-sina: atlandı (harf duyarsız dosya sistemi)")
            return 0
        toplam += 1
        gecen += denetle(td) == 1
        os.remove(os.path.join(td, "a.md"))
        subprocess.run(["git", "-C", td, "rm", "-q", "--cached", "a.md"], check=True)
        toplam += 1
        gecen += int(denetle(td) == 0)
    print("kendini-sina: %d/%d geçti" % (gecen, toplam))
    return 0 if gecen == toplam else 1


def main(argv: list[str]) -> int:
    if "--kendini-sina" in argv:
        return kendini_sina()
    return denetle()


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

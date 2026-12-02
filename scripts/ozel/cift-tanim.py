#!/usr/bin/env python3
"""cift-tanim.py — `scripts/` içinde aynı adlı fonksiyon iki kez tanımlı mı?

## Neden var (H-026)

`scripts/ozel/kotlin-hizli.py` içinde `check_named_args` **iki kez** tanımlıydı:
- 1. tanım: 5 059 karakter — gerçek denetim
- 2. tanım: 374 karakter — gövdesi sadece `return`

Python'da sonraki tanım kazanır. Yani gerçek denetim **ölü koddu**, çalışan şey
hiçbir şey yapmıyordu. Bu yüzden `CouncilRoomsTest.kt`'deki `claim = ...`
(imzası `answers` olmuş) yerel kapıdan geçti ve **CI'da** yakalandı.

## Neden bu, Kotlin kapısının işi değil

`check_duplicate_members` Kotlin dosyalarına bakıyor; `scripts/` Python.
Kendi aracımızı denetleyen araç yoktu — kapıyı denetleyen kapı.

Çıkış: 0 temiz · 1 çift tanım var.
"""
import ast
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]


def tara(dosya: Path) -> list[str]:
    try:
        agac = ast.parse(dosya.read_text(encoding="utf-8", errors="ignore"))
    except SyntaxError:
        return []  # sözdizimi hatası başka bir kapının işi
    gorulen: dict[str, int] = {}
    sorunlar: list[str] = []
    for dugum in agac.body:
        if not isinstance(dugum, (ast.FunctionDef, ast.AsyncFunctionDef)):
            continue
        ad = dugum.name
        # `_` bilerek tekrar kullanılır (atılan değer). Onu çift tanım saymak,
        # kapıyı ilk günden yalancı yapar — yanlış pozitif kapıyı susturur.
        if ad == "_" or (ad.startswith("__") and ad.endswith("__")):
            continue
        if ad in gorulen:
            sorunlar.append(
                "%s: `%s` iki kez tanimli (satir %d ve %d) — ikincisi birincisini "
                "SESSIZCE ezer" % (dosya.relative_to(ROOT), ad, gorulen[ad], dugum.lineno)
            )
        else:
            gorulen[ad] = dugum.lineno
    return sorunlar


def main() -> int:
    sorunlar: list[str] = []
    for d in ("scripts",):
        for p in (ROOT / d).rglob("*.py"):
            sorunlar.extend(tara(p))
    if sorunlar:
        print("CIFT TANIM: %d" % len(sorunlar))
        for s in sorunlar:
            print("  -", s)
        return 1
    print("cift-tanim: temiz")
    return 0


if __name__ == "__main__":
    sys.exit(main())

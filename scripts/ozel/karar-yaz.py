#!/usr/bin/env python3
"""[2026-12-08 · g195] **karar-yaz** — kullanıcı kararlarını log'a düşür.

## Neden bu araç

Bugün kullanıcı 6 karar verdi ("onay istenmesin", "katı ol", "renk = önem
derecesi", "log ailesi", "gevşetme yerine sıkılaştır", "tam yetki"). Bunların
hepsi **hafızada** yaşadı (`memory_write`) — çünkü başka yer yoktu. Ama hafıza
arama ile bulunur, log ise **sırayla** okunur. İkisi farklı işe yarar.

Karar, otomatik üretilemez (bir insan söyler) — ama **kaydedilmesi** otomatik
olmalı. Bu araç o boşluğu kapatır: tek komut, hash zincirine girer.

## Kullanım

    python3 scripts/ozel/karar-yaz.py "onay istenmesin; geri dönüşü olmayan hariç"
    python3 scripts/ozel/karar-yaz.py --liste
"""
import argparse
import subprocess
import sys
from pathlib import Path

LOG = Path(__file__).with_name("log.py")


def yaz(metin: str) -> int:
    p = subprocess.run(
        [sys.executable, str(LOG), "yaz", "--kanal", "kullanici",
         "--ozet", metin[:160], "--seviye", "OK"],
        capture_output=True, text=True)
    print(p.stdout.strip() or p.stderr.strip())
    return p.returncode


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("metin", nargs="*")
    ap.add_argument("--liste", action="store_true")
    a = ap.parse_args()
    if a.liste:
        p = subprocess.run([sys.executable, str(LOG), "oku",
                            "--kanal", "kullanici", "--son", "20"],
                           capture_output=True, text=True)
        print(p.stdout.strip())
        return 0
    metin = " ".join(a.metin).strip()
    if not metin:
        print("kullanım: karar-yaz.py \"karar metni\"")
        return 2
    return yaz(metin)


if __name__ == "__main__":
    sys.exit(main())

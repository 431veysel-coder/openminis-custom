#!/usr/bin/env python3
"""[2026-12-06 · g32] DURUM.json'ı uygulama assets'ine kopyalar.

Uygulama `/var/minis/shared/...` yolunu göremez (o yol PRoot konuğunun içinde),
bu yüzden defter derleme sırasında **assets**'e taşınır. Ekran dosyanın
üretim tarihini yazar: bayat anlık görüntü, tarihi yazılırsa yalan olmaz.
"""
import json
import shutil
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "docs" / "ozel" / "DURUM.json"
DST = ROOT / "src" / "android" / "app" / "src" / "main" / "assets" / "durum.json"


def main() -> int:
    if not SRC.exists():
        print(f"[KIRMIZI] durum-asset: {SRC} yok — önce durum.py koş", file=sys.stderr)
        return 1
    if not DST.exists() or DST.read_bytes() != SRC.read_bytes():
        DST.parent.mkdir(parents=True, exist_ok=True)
        shutil.copyfile(SRC, DST)
    d = json.loads(SRC.read_text(encoding="utf-8"))
    surum = (d.get("kimlik") or {}).get("surum", "?")
    bitti = len(d.get("bitti") or [])
    siradaki = len(d.get("siradaki") or [])
    print(f"[   OK  ] durum-asset   {surum} · {bitti} bitti · {siradaki} sıradaki · {DST.stat().st_size} bayt")
    return 0


if __name__ == "__main__":
    sys.exit(main())

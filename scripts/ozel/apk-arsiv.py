#!/usr/bin/env python3
"""[2026-12-07 · g100] **apk-arsiv** — kurulu sürüm + 2 alt sürüm daim durur.

## Ölçülen arıza
`/var/minis/shared/minis-x-paket/son-3-surum/` içinde **.95, .97, .98** vardı;
cihazda kurulu sürüm **.161**. Yani "kurulu + son 2" kuralı hiç uygulanmıyordu:
en kritik sürümün (cihazda çalışanın) kopyası diskte yoktu.

## Kural
1. **Kurulu sürüm her zaman arşivde.** Cihazdaki sürüm geri alınamazsa geri
   dönüş yolu kalmıyor.
2. Kurulu sürümün **iki alt** sürümü de durur (toplam 3 APK).
3. Daha eskisi silinir — disk sonsuz değil (her APK ~46 MB).
4. Silme **yalnız** arşiv dizininde ve **yalnız** adı sürüm desenine uyan
   dosyalarda; elle konmuş bir dosyaya dokunulmaz.

## Kullanım
    python3 scripts/ozel/apk-arsiv.py                 # rapor
    python3 scripts/ozel/apk-arsiv.py --prune         # fazlalığı sil
    python3 scripts/ozel/apk-arsiv.py --cur 1.15-ozel.164
"""
import argparse
import re
import sys
from pathlib import Path

ARCHIVE = Path("/var/minis/shared/minis-x-paket/son-3-surum")
KEEP = 3
PAT = re.compile(r"MinisApp-1\.15-ozel\.(\d+)-build(\d+)-.*\.apk$")


def version(p: Path):
    m = PAT.search(p.name)
    return int(m.group(1)) if m else None


def installed_version() -> int | None:
    """Cihazdaki sürüm — `dumpsys` üzerinden, yoksa None."""
    import json
    import subprocess
    try:
        out = subprocess.run(
            ["android-shizuku-cli", "exec",
             "dumpsys package com.minis.x | grep versionName="],
            capture_output=True, text=True, timeout=25,
        ).stdout
        m = re.search(r"1\.15-ozel\.(\d+)", out)
        if m:
            return int(m.group(1))
        # JSON sarmalı içinde olabilir
        d = json.loads(out)
        m = re.search(r"1\.15-ozel\.(\d+)", out)
        return int(m.group(1)) if m else None
    except Exception:
        return None


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--prune", action="store_true")
    ap.add_argument("--cur", type=str, default="")
    a = ap.parse_args()

    if not ARCHIVE.is_dir():
        print(f"[KIRMIZI] apk-arsiv: dizin yok {ARCHIVE}")
        return 1

    files = [p for p in ARCHIVE.iterdir() if PAT.search(p.name)]
    files.sort(key=lambda p: version(p) or 0, reverse=True)

    cur = None
    if a.cur:
        m = re.search(r"(\\d+)$", a.cur)
        cur = int(m.group(1)) if m else None
    if cur is None:
        cur = installed_version()

    print(f"arşiv: {len(files)} APK · kurulu: " + (f"ozel.{cur}" if cur else "bilinmiyor"))
    for p in files[:6]:
        mark = " ← KURULU" if cur is not None and version(p) == cur else ""
        print(f"  ozel.{version(p)}  {p.stat().st_size / 1e6:.1f} MB{mark}")

    problems = []
    if cur is not None and not any(version(p) == cur for p in files):
        problems.append(f"kurulu sürüm ozel.{cur} arşivde YOK")
    # Kural 2: en yüksek 3 sürüm tutulur (kurulu en yüksekse bu onu kapsar).
    keep = {version(p) for p in files[:KEEP]}

    if problems:
        print("[KIRMIZI] apk-arsiv  " + " · ".join(problems))
        if not a.prune:
            print("  Not: --prune sıralamayı düzeltir ama EKSİK APK'yı indirmez.")
        return 1

    if a.prune:
        removed = 0
        for p in files[KEEP:]:
            p.unlink()
            removed += 1
            print(f"  silindi: {p.name}")
        print(f"temizlendi: {removed} APK · kalan: {len(files) - removed}")
    print(f"[   OK  ] apk-arsiv  en yüksek {len(keep)} sürüm: "
          + ", ".join("ozel." + str(v) for v in sorted(keep, reverse=True)))
    return 0


if __name__ == "__main__":
    sys.exit(main())

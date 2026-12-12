#!/usr/bin/env python3
"""yasam_ortak.py — `yasam.py` ve `yasam-ek.py`'nin ortak küçük yardımcıları.

Ayrı dosya çünkü iki üreteç de aynı okuma/önbellek davranışını kullanmalı:
`read()` dosyayı süreç başına bir kez okur (ölçüm: 1000 dosya × 8 sayfa =
78 sn; önbellekle 7 sn) ve `git()` her çağrıda yeni süreç açar ama başarısız
olursa **boş dize** döner — çağıran "ölçülmedi" yazar, sıfır yazmaz.
"""
from __future__ import annotations

import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
_CACHE: dict[str, str] = {}


def read(p: Path) -> str:
    k = str(p)
    if k not in _CACHE:
        try:
            _CACHE[k] = p.read_text(encoding="utf-8")
        except OSError:
            _CACHE[k] = ""
    return _CACHE[k]


_GIT_CACHE: dict[tuple[str, ...], str] = {}


def git(*args: str) -> str:
    """`git` çağrısı — süreç başına bir kez.

    Neden: `90-SAGLIK` 165 belge için ayrı `git log` çağırıyordu; ölçüm 54 sn.
    Aynı soru iki kez sorulmuyorsa önbellek bedava; soruluyorsa 30 kat hız.
    """
    if args in _GIT_CACHE:
        return _GIT_CACHE[args]
    try:
        r = subprocess.run(["git", "-C", str(ROOT), *args],
                           capture_output=True, text=True, timeout=60)
        out = r.stdout.strip() if r.returncode == 0 else ""
    except (OSError, subprocess.SubprocessError):
        out = ""
    _GIT_CACHE[args] = out
    return out


TUR = [
    ("feat", "Yeni özellik"), ("fix", "Düzeltme"), ("test", "Test"),
    ("docs", "Belge"), ("ci", "CI/derleme"), ("chore", "Bakım"),
    ("refactor", "Yeniden düzenleme"), ("perf", "Performans"),
]


def tur_bul(baslik: str) -> str:
    m = re.match(r"([a-z]+)(\([^)]*\))?:", baslik)
    return m.group(1) if m else "diğer"

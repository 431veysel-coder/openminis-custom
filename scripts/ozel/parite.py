"""Platform paritesi kapısı — Android ↔ iOS aynı kuralı taşıyor mu.

## Neden var (ölçüldü, 2026-11-30)

İki ayrı kod tabanı var: **1 733 Kotlin** ve **1 040 Swift** dosya, ortak modül (`src/shared`) **yok**.
Bugüne kadarki planların hiçbiri iki platformu birlikte ele almadı (YOL-HARITASI §0).
Aynı sabit iki yerde farklı değere kayarsa kimse fark etmez — ta ki bir cihazda davranış bozulana dek.

Ölçüm (bu kapı yazıldığında): eşzamanlılık sınırları **zaten eşit**
  · oturum yuvası 6 = 6 · ebeveyn başına alt iş 3 = 3 · kuyruk 10 = 10
Yani kapı bugün yeşil; işi bu eşitliği **kilitlemek**.

## Ne yapar

`PAIRS` tablosundaki her satır için iki platformdaki sabiti regex ile okur,
sayısal değerleri karşılaştırır. Bir taraf bulunamazsa **ihlal** (sessiz atlama yok — İ3 ruhu).

## Kullanım

    python3 scripts/ozel/parite.py             # denetle
    python3 scripts/ozel/parite.py --kendini-sina   # tabloyu bozup kırmızı verdiğini kanıtla

Çıkış: 0 eşit · 1 sapma/bulunamayan.
"""

from __future__ import annotations

import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2] / "src"

# (ad, android dosya, android desen, ios dosya, ios desen)
PAIRS = [
    ("eşzamanlı oturum yuvası",
     "android/app/src/main/java/com/openminis/app/service/SessionConcurrencyManager.kt",
     r"MAX_CONCURRENT\s*=\s*(\d+)",
     "ios/Agent/Chat/ChatLifecycleSupport.swift",
     r"shippingSessionSlots\s*=\s*(\d+)"),
    ("ebeveyn başına eşzamanlı alt iş",
     "android/app/src/main/java/com/openminis/app/agent/jobs/AgentJobRegistry.kt",
     r"MAX_CONCURRENT_CHILD_JOBS_PER_PARENT\s*=\s*(\d+)",
     "ios/Agent/Chat/ChatLifecycleSupport.swift",
     r"shippingChildJobsPerParent\s*=\s*(\d+)"),
    ("ebeveyn başına kuyruk",
     "android/app/src/main/java/com/openminis/app/agent/jobs/AgentJobRegistry.kt",
     r"MAX_QUEUED_DELEGATIONS_PER_PARENT\s*=\s*(\d+)",
     "ios/Agent/Chat/ChatLifecycleSupport.swift",
     r"shippingQueuedDelegationsPerParent\s*=\s*(\d+)"),
]


def read_value(rel: str, pattern: str, root: Path) -> str | None:
    p = root / rel
    if not p.is_file():
        return None
    m = re.search(pattern, p.read_text(encoding="utf-8", errors="ignore"))
    return m.group(1) if m else None


def check(root: Path, pairs=None) -> tuple[int, int, list[str]]:
    pairs = pairs or PAIRS
    ok = bad = 0
    problems: list[str] = []
    for name, arel, apat, irel, ipat in pairs:
        a = read_value(arel, apat, root)
        i = read_value(irel, ipat, root)
        if a is None or i is None:
            bad += 1
            problems.append(f"{name}: sabit okunamadı (android={a}, ios={i})")
        elif a != i:
            bad += 1
            problems.append(f"{name}: SAPMA android={a} ios={i}")
        else:
            ok += 1
    return ok, bad, problems


def kendini_sina() -> int:
    """Sahte kökte bir sabiti boz: kapı kırmızı vermeli."""
    import tempfile
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        (root / "android").mkdir()
        (root / "ios").mkdir()
        (root / "a.kt").write_text("const val MAX_X = 6\n")
        (root / "i.swift").write_text("static let maxX = 12\n")
        pairs = [("örnek", "a.kt", r"MAX_X\s*=\s*(\d+)", "i.swift", r"maxX\s*=\s*(\d+)")]
        ok, bad, probs = check(root, pairs)
        print(f"  sapma senaryosu: ok={ok} bad={bad} → {probs[0] if probs else '-'}")
        good = bad == 1
        (root / "i.swift").write_text("static let maxX = 6\n")
        ok2, bad2, _ = check(root, pairs)
        print(f"  eşit senaryosu:  ok={ok2} bad={bad2}")
        good = good and bad2 == 0
        print(f"kendini-sına {'1/1' if good else '0/1'}")
        return 0 if good else 1


def main(argv: list[str]) -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--kendini-sina", action="store_true")
    a = ap.parse_args(argv)
    if a.kendini_sina:
        return kendini_sina()
    if not ROOT.is_dir():
        print(f"kaynak yok: {ROOT}")
        return 1
    ok, bad, problems = check(ROOT)
    for p in problems:
        print(f"IHLAL  {p}")
    print(f"\n{ok}/{ok + bad} davranış iki platformda aynı")
    if ok:
        print("  parite tablosu: " + " · ".join(n for n, *_ in PAIRS))
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

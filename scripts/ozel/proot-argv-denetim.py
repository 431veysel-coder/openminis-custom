#!/usr/bin/env python3
"""[2026-12-06 · g50] **proot-argv-denetim** — aynı argv dört yere kopyalanmasın.

## Ölçülen arıza
`.117`'de `--kill-on-exit` dört yolun **yalnız birine** eklendi
(`PRootKernel`). `PersistentShell`, `FreshProcessShell`, `TerminalSession`
bilmedi. Aynı özellik yola göre açık/kapalı oldu ve **hiçbir kapı bunu
söylemedi** — çünkü kimse "kaç yerde `--link2symlink` var" diye sormuyordu.

## Kural
`--link2symlink` dizenin geçtiği her `.kt` dosyası, ya [PRootArgv] kullanmalı
ya da bu listede affedilmiş olmalı. Listeye yeni dosya **elle** eklenir —
bu, bilinçli bir istisna demektir, kazara kopya değil.
"""
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SRC = ROOT / "src" / "android" / "app" / "src" / "main" / "java"
# Bilinçli istisnalar: gerekçesiyle. Boş olması hedef.
AFFEDILEN = {
    # PRootArgv'nin kendisi tanımı taşır.
    "sandbox/PRootArgv.kt",
}


def main() -> int:
    hits = []
    for p in SRC.rglob("*.kt"):
        rel = str(p.relative_to(SRC))
        if "com/openminis/app/" in rel:
            rel = rel.split("com/openminis/app/", 1)[1]
        text = p.read_text(encoding="utf-8", errors="ignore")
        if '"--link2symlink"' in text and rel not in AFFEDILEN:
            hits.append((rel, text.count('"--link2symlink"')))

    if hits:
        print(f"[KIRMIZI] proot-argv-denetim  {len(hits)} kopya:")
        for rel, n in hits:
            print(f"   - {rel} ({n} kez)")
        print("  Kural: argv PRootArgv.build() ile kurulur; kopya = eksik bayrak riski.")
        print("         Bilinçli istisna ise AFFEDILEN listesine gerekçesiyle ekle.")
        return 1
    print(f"[   OK  ] proot-argv-denetim  tek kurucu (affedilen {len(AFFEDILEN)})")
    return 0


if __name__ == "__main__":
    sys.exit(main())

#!/usr/bin/env python3
"""[2026-12-08 · g175] **iliski** — modül grafiği: döngü var mı, yön doğru mu?

## Neden

Kullanıcının listesi: "ilişkiler, bağımlılıklar, kütüphaneler, bağımsızlıklar,
bağlılıklar". Derleme acısının bir numaralı sebebi **döngüsel bağımlılıktır**:

- A, B'ye bağlı; B, A'ya bağlı → biri değişince **ikisi** derlenir.
- İki modül birbirine bağlıysa **paralel geliştirme imkânsız** (benim 3 kez
  yarım kalan `ChatViewModel` bölmemin sebebi tam buydu).

## Ölçüt — hedef yön

    ui/  →  agent/  →  data/  →  (androidx, kotlinx)

Ters yön (data → ui gibi) **katman ihlali**dir: veri katmanı arayüzü tanımamalı.

## Neden bu bir "kapı" ama yumuşak

Bu depo zaten iç içe geçmiş; döngüleri bir turda çözmek imkânsız. Bu yüzden:
- **Yeni döngü** → kırmızı (taban büyüyemez)
- **Mevcut döngü** → tabanda kayıtlı, küçülmesi hedef

## Kullanım

    python3 scripts/ozel/iliski-denetim.py
    python3 scripts/ozel/iliski-denetim.py --grafik
    python3 scripts/ozel/iliski-denetim.py --dosya ui/chat/ChatViewModel.kt
    python3 scripts/ozel/iliski-denetim.py --kendini-sina
"""
import argparse
import json
import re
import sys
from collections import defaultdict
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / "src/android/app/src/main/java/com/openminis/app"
TABAN = ROOT / "docs/ozel/iliski-taban.json"

IMPORT = re.compile(r"^import\s+com\.openminis\.app\.([a-z0-9_.]+)\.([A-Za-z0-9_]+)", re.M)
KATMAN = ["ui", "agent", "data", "network", "provider", "sandbox", "tools", "policy"]


def modul(yol: Path) -> str:
    try:
        rel = yol.relative_to(MAIN)
    except ValueError:
        return "?"
    parca = rel.parts
    return parca[0] if len(parca) > 1 else "_kok"


def graf(dosyalar=None):
    """→ {modul: {hedef_modul: [import eden dosyalar]}}"""
    dosyalar = dosyalar or sorted(MAIN.rglob("*.kt"))
    g = defaultdict(lambda: defaultdict(list))
    for p in dosyalar:
        kaynak = modul(p)
        s = p.read_text(encoding="utf-8", errors="ignore")
        for m in IMPORT.finditer(s):
            hedef_paket = m.group(1).split(".")
            hedef = hedef_paket[0] if hedef_paket else "_kok"
            if hedef != kaynak and hedef in KATMAN + ["_kok"]:
                try:
                    g[kaynak][hedef].append(str(p.relative_to(MAIN)))
                except ValueError:
                    g[kaynak][hedef].append(p.name)   # kendini sına: geçici dizin
    return g


def donguler(g):
    """İki yönlü kenarlar: A→B ve B→A."""
    out = []
    for a, hedefler in g.items():
        for b in hedefler:
            if b in g and a in g[b]:
                anahtar = tuple(sorted((a, b)))
                if anahtar not in [(tuple(sorted((x, y)))) for x, y, _ in out]:
                    # Sıra ALFABETİK sabitlenir: "ui<>data" == "data<>ui".
                    out.append((anahtar[0], anahtar[1], len(hedefler[b])))
    return out


def katman_ihlali(g):
    """data → ui gibi ters bağımlılıklar."""
    sira = {k: i for i, k in enumerate(KATMAN)}
    out = []
    for a, hedefler in g.items():
        if a not in sira:
            continue
        for b in hedefler:
            if b in sira and sira[b] < sira[a]:
                out.append((a, b))
    return out


def denetle(g, taban):
    hatalar, bilgi = [], []
    d = donguler(g)
    yeni = [x for x in d if f"{x[0]}<>{x[1]}" not in taban]
    for a, b, n in yeni:
        hatalar.append(f"YENİ DÖNGÜ: {a} ↔ {b} ({n} import) — biri değişince ikisi derlenir")
    kapanan = [x for x in taban if "<>" in x and
               x.split("<>")[0] not in {y[0] for y in d}]
    bilgi.append(f"{len(g)} modül · {len(d)} döngü · taban {len(taban)} · "
                 f"yeni {len(yeni)} · kapanan {len(kapanan)}")
    return hatalar, bilgi, d, kapanan


def sina():
    import tempfile
    ok = True
    d = Path(tempfile.mkdtemp())
    (d / "ui").mkdir(); (d / "data").mkdir()

    (d / "ui").mkdir(exist_ok=True)
    (d / "ui" / "A.kt").write_text("import com.openminis.app.data.Db\n", encoding="utf-8")
    (d / "data" / "B.kt").write_text("import com.openminis.app.ui.Screen\n", encoding="utf-8")
    g = graf(sorted(d.rglob("*.kt")))
    global MAIN
    eski = MAIN
    MAIN = d
    try:
        g = graf(sorted(d.rglob("*.kt")))
        dn = donguler(g)
        ok1 = len(dn) == 1
        print(f"  {'✓' if ok1 else '✗'} A↔B döngüsü yakalandı")
        ok = ok and ok1

        ihl = katman_ihlali(g)
        ok2 = any(x == ("data", "ui") for x in ihl)
        print(f"  {'✓' if ok2 else '✗'} data→ui katman ihlali yakalandı")
        ok = ok and ok2

        h, _, _, _ = denetle(g, set())
        ok3 = any("YENİ DÖNGÜ" in x for x in h)
        print(f"  {'✓' if ok3 else '✗'} tabansız döngü → kırmızı")
        ok = ok and ok3

        h, _, _, kapanan = denetle(g, {"data<>ui"})
        ok4 = not h
        print(f"  {'✓' if ok4 else '✗'} tabanda kayıtlı döngü → susar")
        ok = ok and ok4
    finally:
        MAIN = eski

    (d / "data" / "B.kt").write_text("import com.openminis.app.ui.Screen\n", encoding="utf-8")
    print(f"[{'OK' if ok else 'KIRMIZI'}] iliski-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--grafik", action="store_true")
    ap.add_argument("--dosya")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()

    g = graf()
    taban = set()
    if TABAN.exists():
        taban = set(json.loads(TABAN.read_text(encoding="utf-8")).get("donguler", []))

    h, b, d, kapanan = denetle(g, taban)

    if a.dosya:
        m = modul(MAIN / a.dosya)
        print(f"{a.dosya} → modül {m}")
        for hedef, kaynaklar in g.get(m, {}).items():
            print(f"   → {hedef} ({len(kaynaklar)} dosya)")
        return 0

    if a.grafik:
        for a2, hedefler in sorted(g.items()):
            print(f"{a2}: " + ", ".join(f"{k}({len(v)})" for k, v in sorted(hedefler.items())))
        for x in katman_ihlali(g):
            print(f"   ! katman ihlali: {x[0]} → {x[1]}")

    if not TABAN.exists():
        TABAN.parent.mkdir(parents=True, exist_ok=True)
        TABAN.write_text(json.dumps(
            {"aciklama": "2026-12-08 oncesi dongu bagimliliklari. Taban BUYUYEMEZ; "
                         "her turda bir dongu kirilir.",
             "donguler": sorted(f"{x[0]}<>{x[1]}" for x in d)}, ensure_ascii=False, indent=1),
            encoding="utf-8")
        print(f"   taban yazıldı: {len(d)} döngü")
        h = []

    for x in b:
        print(f"   ~ {x}")
    for x in h[:6]:
        print(f"   - {x}")
    print(f"[{'KIRMIZI' if h else '   OK  '}] iliski  {len(h)} yeni döngü")
    return 1 if h else 0


if __name__ == "__main__":
    sys.exit(main())

#!/usr/bin/env python3
"""[2026-12-08 · g176] **kok** — kök tanımı, sahipliği ve "tek kök" kuralı.

## Ölçülen arıza (bugün 3 kez)

Aynı hata sınıfı üç kez tekrarladı — hepsi **yanlış kök**:

1. `olu-cekirdek.py`: `MAIN.parents[4]` → dizin derinliği değişince **sessizce**
   yanlış yola gitti, `referenced()` 0 döndü, `RoomContract` "ölü" sayıldı.
2. `yerel-tip-denetim.py`: `JAVA_DIR / "scheduled/X.kt"` → dosya `com/openminis/app/`
   altında; araç dosyayı bulamadı ve **"0 hata"** dedi (başarı raporladı).
3. `eksen-denetim.py`: `MAIN / "tools"` → "tools dizini yok" dedi; doğrusu
   `PAKET / "tools"`.

Ortak sınıf: **`java` dizini paket kökü değildir**. `.../java` sadece kaynak
köküdür; Kotlin paketi `com/openminis/app` altındadır.

## Kural — tek kök tablosu

Depoda **beş** anlamlı kök var. Her araç kökünü buradan okumalı, kendi yolunu
uydurmamalı:

| Kök | Yol | Ne için |
|---|---|---|
| `REPO` | depo kökü | git, docs |
| `JAVA` | `src/android/app/src/main/java` | kaynak **sınırı** (dosya taraması) |
| `PAKET` | `JAVA/com/openminis/app` | Kotlin **paket** kökü (dosya çözümü) |
| `TEST` | `src/android/app/src/test/java` | birim testleri |
| `SCRIPTS` | `scripts` | araçlar |

`SCRIPTS` dışında sert `parents[N]` yasak: `next(p for p in Y.parents if (p/"x").is_dir())`.

## Denetim

1. **Tanım bütünlüğü** — beş kökün hepsi gerçekten var mı.
2. **Sert parents** — `scripts/` altında `X.parents[N]` (X ≠ `__file__`/`_HERE`).
3. **Kendi kendini kullanma** — bir araç `PAKET` yerine `JAVA` kullanıp dosya
   arıyorsa uyarı (sessiz "bulunamadı" riski).

## Kullanım

    python3 scripts/ozel/kok-denetim.py
    python3 scripts/ozel/kok-denetim.py --tablo
    python3 scripts/ozel/kok-denetim.py --kendini-sina
"""
import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
JAVA = ROOT / "src/android/app/src/main/java"
PAKET = JAVA / "com/openminis/app"
TEST = ROOT / "src/android/app/src/test/java"
SCRIPTS = ROOT / "scripts"

KOKLER = {"REPO": ROOT, "JAVA": JAVA, "PAKET": PAKET, "TEST": TEST, "SCRIPTS": SCRIPTS}

PARENTS = re.compile(r"(\w+)\.parents\[(\d+)\]")
# Dosya çözümünde PAKET yerine JAVA kullanma belirtisi
JAVA_ARAMA = re.compile(r'(?:JAVA_DIR|JAVA)\s*/\s*["\'](?:ui|agent|data|network|tools|'
                        r'provider|sandbox|policy|scheduled|logging)["\']')


def tanim_denetle(kokler=None):
    hatalar, bilgi = [], []
    kokler = kokler if kokler is not None else KOKLER
    for ad, yol in kokler.items():
        if not Path(yol).exists():
            hatalar.append(f"{ad} kökü YOK: {yol}")
        else:
            n = len(list(Path(yol).rglob("*.kt"))) if ad in ("JAVA", "PAKET", "TEST") else 0
            bilgi.append(f"{ad}: var{' · ' + str(n) + ' .kt' if n else ''}")
    # PAKET, JAVA içinde olmalı
    try:
        PAKET.relative_to(JAVA)
    except ValueError:
        hatalar.append("PAKET, JAVA içinde değil — kök tanımı bozuk")
    return hatalar, bilgi


def sert_parents(dosyalar=None):
    hatalar = []
    dosyalar = dosyalar or sorted(SCRIPTS.rglob("*.py"))
    for p in dosyalar:
        s = p.read_text(encoding="utf-8", errors="ignore").splitlines()
        doc = set()
        ilk = "\n".join(s).find('"""')
        if ilk >= 0:
            g = "\n".join(s)
            son = g.find('"""', ilk + 3)
            if son > ilk:
                doc = set(range(g[:ilk].count("\n") + 1, g[:son].count("\n") + 2))
        for i, l in enumerate(s, 1):
            if i in doc or "write_text(" in l:
                continue
            kod = l.split("#", 1)[0]
            m = PARENTS.search(kod)
            if not m:
                continue
            degisken, n = m.group(1), int(m.group(2))
            if degisken in ("__file__", "_HERE", "_FILE"):
                continue
            # Üst 4 satırda `next(` ile aranmışsa güvenli
            ctx = "\n".join(s[max(0, i - 5):i])
            if "next(" in ctx:
                continue
            try:
                konum = p.relative_to(ROOT)
            except ValueError:
                konum = p.name
            hatalar.append(f"{konum}:{i} — `{degisken}.parents[{n}]` "
                           f"sert indeks: derinlik değişince SESSİZCE yanlış yol")
    return hatalar


def java_arama(dosyalar=None):
    uyarilar = []
    dosyalar = dosyalar or sorted(SCRIPTS.rglob("*.py"))
    for p in dosyalar:
        if p.name in ("kok-denetim.py", "yol-denetim.py"):
            continue
        s = p.read_text(encoding="utf-8", errors="ignore")
        for m in JAVA_ARAMA.finditer(s):
            try:
                konum = p.relative_to(ROOT)
            except ValueError:
                konum = p.name
            uyarilar.append(f"{konum} — dosya çözümünde JAVA kullanılmış "
                            f"({m.group(0)[:40]}); PAKET doğru kök olabilir")
    return uyarilar


def sina():
    import tempfile
    ok = True
    d = Path(tempfile.mkdtemp())

    # 1 — eksik kök
    h, _ = tanim_denetle({"REPO": d / "yok"})
    ok1 = any("kökü YOK" in x for x in h)
    print(f"  {'✓' if ok1 else '✗'} olmayan kök → kırmızı")
    ok = ok and ok1

    # 2 — sert parents
    p = d / "a.py"
    p.write_text("MAIN = 1\nX = MAIN.parents[4]\n", encoding="utf-8")
    h = sert_parents([p])
    ok2 = any("sert indeks" in x for x in h)
    print(f"  {'✓' if ok2 else '✗'} sert parents[4] → kırmızı")
    ok = ok and ok2

    # 3 — __file__ güvenli
    p.write_text("ROOT = Path(__file__).resolve().parents[2]\n", encoding="utf-8")
    ok3 = not sert_parents([p])
    print(f"  {'✓' if ok3 else '✗'} __file__.parents → güvenli (sessiz)")
    ok = ok and ok3

    # 4 — next() araması güvenli
    p.write_text("R = next(q for q in MAIN.parents if (q / 'scripts').is_dir())\n",
                 encoding="utf-8")
    ok4 = not sert_parents([p])
    print(f"  {'✓' if ok4 else '✗'} next(...) araması → güvenli")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] kok-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--tablo", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()

    h, b = tanim_denetle()
    p_h = sert_parents()
    j_u = java_arama()
    if a.tablo:
        for x in b:
            print(f"   {x}")
    for x in h + p_h:
        print(f"   - {x}")
    for x in j_u[:4]:
        print(f"   ~ {x}")
    print(f"[{'KIRMIZI' if h + p_h else '   OK  '}] kok  {len(KOKLER)} kök · "
          f"{len(p_h)} sert parents · {len(j_u)} JAVA/PAKET karışması")
    return 1 if (h or p_h) else 0


if __name__ == "__main__":
    sys.exit(main())

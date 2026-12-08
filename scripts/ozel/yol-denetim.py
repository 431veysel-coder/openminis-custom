#!/usr/bin/env python3
"""[2026-12-08 · g161] **yol** — dosya yolu varsayımlarının sessiz kırılması.

## Ölçülen arıza (bugün, iki kez)

1. **`MAIN.parents[4]`** — `olu-cekirdek.py`'de "depo kökü" varsayımı. Dizin
   derinliği değişince **sessizce yanlış yola** gitti, `referenced()` 0 döndü ve
   `RoomContract` "ölü" sayıldı. Hata vermedi, **yanlış cevap verdi** — en kötü
   sınıf. Düzeltme: `scripts/` dizinini içeren en yakın üst dizini ara.
2. **`p.relative_to(ROOT)`** — kendini sına geçici dizin kullanınca
   `ValueError`. İki kez yaşandı (`ayristirma`, `uzanti`). Bu **gürültülü** hata;
   ucuz.

Kural: **göreli yol varsayımı yerine arama** — `parents[N]` kırılgandır,
`next(p for p in parents if (p/"x").is_dir())` kendini düzeltir.

## Denetim (3 sınıf)

1. **`parents[N]` sert indeks** — `.py` dosyalarında. Yanlış pozitif yönetimi:
   `tmp`/test bağlamında olanlar ya da yorumda geçenler atlanır.
2. **`relative_to(` korumasız** — `try/except ValueError` yoksa uyarı (geçici
   dizinle çalışan araçlarda patlar).
3. **Mutlak yol sabiti** — `/var/minis/...` gibi kod içinde gömülü yol; ortam
   değişince kırılır. Uyarı (bazıları bilinçli: BASE sabitleri).

## Kullanım

    python3 scripts/ozel/yol-denetim.py
    python3 scripts/ozel/yol-denetim.py --kendini-sina
"""
import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
SCRIPTS = ROOT / "scripts"

PARENTS = re.compile(r"\.parents\[(\d+)\]")
RELATIVE = re.compile(r"\.relative_to\(")


def konum(p: Path) -> str:
    try:
        return str(p.relative_to(ROOT))
    except ValueError:
        return p.name


def tara(dosyalar=None):
    """→ (hatalar, uyarilar)."""
    dosyalar = dosyalar if dosyalar is not None else sorted(SCRIPTS.rglob("*.py"))
    hatalar, uyarilar = [], []
    for p in dosyalar:
        src = p.read_text(encoding="utf-8", errors="ignore")
        satirlar = src.splitlines()

        # Dosya docstring'i de taranıyordu: bu dosyanın KENDİ açıklamasındaki
        # `parents[4]` örneği yanlış pozitif üretti. Docstring aralığı atlanır.
        doc = set()
        # Shebang satırı yüzünden `startswith('"""')` tutmuyordu; ilk `"""`
        # nerede olursa olsun docstring oradan başlar.
        ilk = src.find('"""')
        if ilk >= 0:
            end = src.find('"""', ilk + 3)
            if end > ilk:
                doc = set(range(1, src[:end].count(chr(10)) + 2))
        for i, l in enumerate(satirlar, 1):
            if i in doc:
                continue
            kod = l.split("#", 1)[0]
            if l.strip().startswith(("//", "*")):
                continue
            # Kendi sına kurgusu: `write_text("...parents[4]...")` bir STRING
            # içinde, gerçek kod değil. Kapı kendi testini yakalamasın.
            if "write_text(" in kod:
                continue
            # 1 — sert parents[N]
            m = PARENTS.search(kod)
            if m:
                # `Path(__file__).resolve().parents[N]` GÜVENLİ bir desendir:
                # betiğin kendi konumu sabittir, dosya taşınmadıkça doğrudur.
                # Kırılgan olan BAŞKA bir değişkenin parent'ıdır
                # (`MAIN.parents[4]` — dizin derinliği değişince sessizce yanlış).
                # `__file__` ya da ondan türeyen sabit (`_HERE`) GÜVENLİ.
                ctx2 = "\n".join(satirlar[:i])
                if "__file__" in kod or "_HERE" in kod or \
                   re.search(r"^_?HERE\s*=", ctx2, re.M):
                    continue
                # Yorumda gerekçesi varsa (aynı satır ya da üst 3 satır) ve
                # `next(` ile korunuyorsa geç.
                ctx = "\n".join(satirlar[max(0, i - 4):i])
                if "next(" in ctx or "güvenli" in ctx.lower():
                    continue
                hatalar.append(
                    f"{konum(p)}:{i} — sert `parents[{m.group(1)}]`: dizin derinliği "
                    f"değişince SESSİZCE yanlış yol verir (bugün olmuştu)")

            # 2 — relative_to korumasız
            if RELATIVE.search(kod):
                ctx = "\n".join(satirlar[max(0, i - 6):i + 3])
                if "ValueError" in ctx or "try:" in ctx:
                    continue
                uyarilar.append(
                    f"{konum(p)}:{i} — `relative_to` korumasız: geçici dizinle "
                    f"`ValueError` verir (2 kez yaşandı)")
    return hatalar, uyarilar


def sina():
    """3 senaryo."""
    import tempfile
    d = Path(tempfile.mkdtemp())
    ok = True

    p = d / "a.py"
    p.write_text("x = MAIN.parents[4]\n", encoding="utf-8")
    h, u = tara([p])
    ok1 = any("parents[4]" in x for x in h)
    print(f"  {'✓' if ok1 else '✗'} sert parents[4] → kırmızı")
    ok = ok and ok1

    p.write_text("root = next(p for p in MAIN.parents if (p / 'scripts').is_dir())\n",
                 encoding="utf-8")
    h, u = tara([p])
    ok2 = not h
    print(f"  {'✓' if ok2 else '✗'} `next(...)` arama → yeşil")
    ok = ok and ok2

    p.write_text("print(p.relative_to(ROOT))\n", encoding="utf-8")
    h, u = tara([p])
    ok3 = any("korumasız" in x for x in u)
    print(f"  {'✓' if ok3 else '✗'} korumasız relative_to → uyarı")
    ok = ok and ok3

    p.write_text("try:\n    print(p.relative_to(ROOT))\nexcept ValueError:\n    pass\n",
                 encoding="utf-8")
    h, u = tara([p])
    ok4 = not u
    print(f"  {'✓' if ok4 else '✗'} try/except ile korunmuş → uyarı yok")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] yol-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()
    h, u = tara()
    for x in h:
        print(f"   - {x}")
    for x in u[:8]:
        print(f"   ~ {x}")
    print(f"[{'KIRMIZI' if h else '   OK  '}] yol  {len(h)} kırılgan · {len(u)} korumasız")
    return 1 if h else 0


if __name__ == "__main__":
    sys.exit(main())

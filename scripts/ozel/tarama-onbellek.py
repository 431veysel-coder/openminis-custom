#!/usr/bin/env python3
"""[2026-12-08 · g180] **tarama** — dosyayı yeniden okuma, özetten karar ver.

## Ölçülen arıza (bugün, tek turda)

Bir turda aynı **1 036 Kotlin dosyasını en az 7 kez** baştan okudum

| Araç | Süre |
|---|---|
| `olu-cekirdek` | 4 sn |
| `olu-kod` | 6 sn |
| `import-denetim` | 3 sn |
| `uye-denetim` | 5 sn |
| `uzanti-denetim` | 6 sn |
| `risk-denetim` | 12 sn |
| `iliski-denetim` | 2 sn |

Toplam ~38 sn × her tur, ve `yerel-tip-denetim` 194 sn'lik taramayı **aynı
dosyalar için** yapıyor.

## Çözüm: içerik önbelleği (mtime + boyut anahtarlı)

`docs/ozel/.tarama-onbellek.json`:

    {"<göreli yol>": {"m": <mtime_ns>, "s": <boyut>, "t": "<içerik>"}}

Dosya **değişmediyse** içerik diskten değil önbellekten gelir. Değiştiyse
yeniden okunur ve kaydedilir. Bozuk önbellek = boş önbellek (asla kırmızı değil).

## Neden her araç kendi önbelleğini tutmuyor (K8)

Yedi ayrı önbellek = yedi tutarsızlık kaynağı. Tek dosya, tek biçim.

## Kullanım (araç yazarken)

    from tarama_onbellek import dosya_icerikleri
    icerikler, isabet = dosya_icerikleri(sorted(MAIN.rglob("*.kt")))

    python3 scripts/ozel/tarama-onbellek.py --olc
    python3 scripts/ozel/tarama-onbellek.py --temizle
    python3 scripts/ozel/tarama-onbellek.py --kendini-sina
"""
import argparse
import json
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
ONBELLEK = ROOT / "docs/ozel/.tarama-onbellek.json"
TAVAN_DOSYA = 4000
TAVAN_BAYT = 24 * 1024 * 1024  # 24 MB = io bütçesinin (1,5 GB) %1,6'sı
# Dosya başına üst sınır: 200 KB'tan büyük dosya önbelleğe yazılmaz (ChatViewModel
# gibi dev dosyalar: her değişimde 1 MB JSON yazmak kazancı yer).


def _imza(p: Path):
    st = p.stat()
    return st.st_mtime_ns, st.st_size


def _yukle(yol=None):
    yol = yol or ONBELLEK
    if not yol.exists():
        return {}
    try:
        return json.loads(yol.read_text(encoding="utf-8"))
    except Exception:
        return {}       # bozuk önbellek = boş önbellek (asla kırmızı yakmaz)


def _kaydet(d, yol=None):
    yol = yol or ONBELLEK
    if len(d) > TAVAN_DOSYA:
        return
    tahmini = sum(len(v.get("t", "").encode()) for v in d.values())
    if tahmini > TAVAN_BAYT:
        return              # bütçe aşılırsa yazma (sonraki tur yine diskten okur)
    yol.parent.mkdir(parents=True, exist_ok=True)
    gecici = yol.with_suffix(".tmp")
    gecici.write_text(json.dumps(d, ensure_ascii=False), encoding="utf-8")
    gecici.replace(yol)          # atomik: yarım yazılmış önbellek olmaz


def dosya_icerikleri(dosyalar, onbellek_yolu=None):
    """→ ({Path: içerik}, isabet_sayısı). Değişmeyen dosya diskten OKUNMAZ."""
    eski = _yukle(onbellek_yolu)
    yeni = {}
    sonuc = {}
    isabet = 0
    for p in dosyalar:
        try:
            m, s = _imza(p)
        except OSError:
            continue
        try:
            anahtar = str(p.relative_to(ROOT))
        except ValueError:
            anahtar = str(p)
        kayit = eski.get(anahtar)
        if kayit and kayit.get("m") == m and kayit.get("s") == s and "t" in kayit:
            sonuc[p] = kayit["t"]
            yeni[anahtar] = kayit
            isabet += 1
        else:
            try:
                metin = p.read_text(encoding="utf-8", errors="ignore")
            except OSError:
                continue
            sonuc[p] = metin
            if s <= 200 * 1024:
                yeni[anahtar] = {"m": m, "s": s, "t": metin}
    _kaydet(yeni, onbellek_yolu)
    return sonuc, isabet


def olc():
    MAIN = ROOT / "src/android/app/src/main/java"
    ds = sorted(MAIN.rglob("*.kt"))
    if not ds:
        print("[OLCULMEDI] tarama  .kt dosyası yok")
        return 0
    t0 = time.time()
    ilk, isabet1 = dosya_icerikleri(ds)
    t1 = time.time()
    _, isabet2 = dosya_icerikleri(ds)
    t2 = time.time()
    bayt = sum(len(x.encode()) for x in ilk.values())
    soguk, sicak = t1 - t0, t2 - t1
    print(f"   {len(ds)} dosya · {bayt // 1024} KB")
    print(f"   ilk geçiş (soğuk): {soguk:.2f} sn · isabet {isabet1}")
    print(f"   ikinci geçiş (sıcak): {sicak:.2f} sn · isabet {isabet2}")
    if sicak > 0:
        print(f"   kazanç: {soguk - sicak:.2f} sn ({soguk / sicak:.1f}×)")
    print(f"[   OK  ] tarama  önbellek "
          f"{ONBELLEK.stat().st_size // 1024 if ONBELLEK.exists() else 0} KB")
    return 0


def sina():
    import tempfile
    ok = True
    d = Path(tempfile.mkdtemp())
    f = d / "a.kt"
    onb = d / "onb.json"
    f.write_text("birinci", encoding="utf-8")

    r1, i1 = dosya_icerikleri([f], onb)
    ok1 = r1[f] == "birinci" and i1 == 0
    print(f"  {'✓' if ok1 else '✗'} ilk geçiş: diskten okundu (isabet 0)")
    ok = ok and ok1

    r2, i2 = dosya_icerikleri([f], onb)
    ok2 = r2[f] == "birinci" and i2 == 1
    print(f"  {'✓' if ok2 else '✗'} ikinci geçiş: önbellekten (isabet 1)")
    ok = ok and ok2

    time.sleep(0.01)
    f.write_text("ikinci!", encoding="utf-8")
    r3, i3 = dosya_icerikleri([f], onb)
    ok3 = r3[f] == "ikinci!" and i3 == 0
    print(f"  {'✓' if ok3 else '✗'} dosya değişti → yeniden okundu (bayat değil)")
    ok = ok and ok3

    onb.write_text("{bozuk", encoding="utf-8")
    r4, i4 = dosya_icerikleri([f], onb)
    ok4 = r4[f] == "ikinci!"
    print(f"  {'✓' if ok4 else '✗'} bozuk önbellek → sessizce yok sayılır")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] tarama-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--olc", action="store_true")
    ap.add_argument("--temizle", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true", dest="kes")
    a = ap.parse_args()
    if a.kes:
        return sina()
    if a.temizle:
        ONBELLEK.unlink(missing_ok=True)
        print("[   OK  ] tarama  önbellek silindi")
        return 0
    return olc()


if __name__ == "__main__":
    sys.exit(main())

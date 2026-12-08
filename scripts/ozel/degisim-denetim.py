#!/usr/bin/env python3
"""[2026-12-08 · g172] **degisim** — içerik özeti: değişmeyeni yeniden işleme.

## Kullanıcının sözü

"Daha önce derlediğimiz birçok şey var; sürekli onları tekrar tekrar okuyup
yazmak, tekrar paketlemek, derlemek biraz sıkıntı oluyor, uzun sürüyor. Bu konuda
ne yapabiliriz?"

## Ölçülen arıza (bugün, kendi işimde)

Bir turda aynı **1 036 Kotlin dosyasını** en az 6 kez baştan taradım
(`olu-cekirdek` 4 kez, `import-denetim`, `uzanti-denetim`, `mimari-cirici`).
Her tarama 4-8 sn, ama asıl maliyet: her turda **CI 4,7 dk** ve **derleme
17 dk**, çoğu zaman tek satır değişmediği hâlde.

Ayrıca `olu-cekirdek` bugün 4 kez **düzeltildi** ve her düzeltmeden sonra tüm
ağaç yeniden tarandı — değişen tek şey 20 satırlık araçtı, 1 036 dosya değildi.

## Kural: özet tabanlı artımlı denetim

`docs/ozel/degisim-ozet.json` her izlenen dosyanın **içerik özetini** tutar:

    {"dosyalar": {"<göreli yol>": {"sha": "...", "n": 1234, "at": "..."}}}

- `--yaz`: bugünkü özeti kaydet (kapı yeşilse tur sonunda).
- `--degisen`: yalnız **değişen** dosyaları listele → araçlar bunları işler.
- `--denetle`: hiç değişmeyen dosya sayısını ve oranını raporla. Amaç: bir turda
  ağacın **%90'ından fazlası değişmiyorsa** bunu bilmek ve pahalı işi (CI,
  derleme) tetiklememek.

## Neden bu bir "kapı" değil, bir "yardımcı"

Değişmemek bir hata değil. Bu araç **karar** verir: "bu turda neyi yeniden
işlemek gerekir?" Kapı olarak kullanılınca yanlış kırmızı yakardı (her turda
bir şey değişir). `kapi.py`'ye **uyarı** olarak bağlanır.

## Kullanım

    python3 scripts/ozel/degisim-denetim.py --degisen     # ne değişti
    python3 scripts/ozel/degisim-denetim.py --denetle     # oran raporu
    python3 scripts/ozel/degisim-denetim.py --yaz         # özeti güncelle
    python3 scripts/ozel/degisim-denetim.py --kendini-sina
"""
import argparse
import hashlib
import json
import sys
import time
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OZET = ROOT / "docs/ozel/degisim-ozet.json"

# İzlenen ağaçlar — pahalı taramaların hedefi.
AGACLAR = [
    "src/android/app/src/main/java",
    "src/android/app/src/test",
    "scripts",
    ".github/workflows",
]
UZANTI = {".kt", ".kts", ".py", ".yml", ".json"}


def dosyalar(root=ROOT):
    out = []
    for agac in AGACLAR:
        d = root / agac
        if not d.is_dir():
            continue
        for p in d.rglob("*"):
            if p.is_file() and p.suffix in UZANTI:
                out.append(p)
    return sorted(out)


def ozet(p):
    h = hashlib.sha256()
    n = 0
    with p.open("rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
            n += len(chunk)
    return h.hexdigest()[:16], n


def olc(root=ROOT):
    d = {}
    for p in dosyalar(root):
        try:
            d[str(p.relative_to(root))] = ozet(p)
        except Exception:
            continue
    return d


def karsilastir(eski, yeni):
    """→ (eklenen, degisen, silinen)."""
    e = set(eski or {})
    y = set(yeni)
    return (sorted(y - e), sorted(x for x in (y & e) if yeni[x][0] != eski[x][0]),
            sorted(e - y))


def sina():
    """3 senaryo — kurgu özet, gerçek dosya sistemi."""
    import tempfile
    ok = True
    d = Path(tempfile.mkdtemp())
    (d / "src").mkdir()
    (d / "a.kt").write_text("x", encoding="utf-8")

    eski = {"a.kt": ("aaaa", 1)}
    ek, deg, sil = karsilastir(eski, {"a.kt": ("aaaa", 1)})
    ok1 = not ek and not deg and not sil
    print(f"  {'✓' if ok1 else '✗'} hiç değişmedi → boş")
    ok = ok and ok1

    ek, deg, sil = karsilastir(eski, {"a.kt": ("bbbb", 1), "b.kt": ("cccc", 2)})
    ok2 = ek == ["b.kt"] and deg == ["a.kt"] and not sil
    print(f"  {'✓' if ok2 else '✗'} içerik değişti + dosya eklendi → doğru ayrım")
    ok = ok and ok2

    ek, deg, sil = karsilastir(eski, {})
    ok3 = sil == ["a.kt"]
    print(f"  {'✓' if ok3 else '✗'} dosya silindi → yakalanıyor")
    ok = ok and ok3

    # ölçüm gerçekten çalışıyor mu (boş sonuç uydurma değil)
    o = olc(ROOT)
    ok4 = len(o) > 100
    print(f"  {'✓' if ok4 else '✗'} gerçek ölçüm {len(o)} dosya")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] degisim-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--yaz", action="store_true")
    ap.add_argument("--degisen", action="store_true")
    ap.add_argument("--denetle", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()

    yeni = olc()
    eski = {}
    if OZET.exists():
        try:
            eski = json.loads(OZET.read_text(encoding="utf-8")).get("dosyalar", {})
        except Exception:
            eski = {}

    ek, deg, sil = karsilastir(eski, yeni)
    toplam = max(len(yeni), 1)
    degisen = len(ek) + len(deg) + len(sil)

    if a.yaz:
        OZET.parent.mkdir(parents=True, exist_ok=True)
        OZET.write_text(json.dumps(
            {"at": time.strftime("%Y-%m-%dT%H:%M:%SZ", time.gmtime()),
             "dosyalar": yeni}, ensure_ascii=False), encoding="utf-8")
        print(f"[   OK  ] degisim  özet yazıldı · {len(yeni)} dosya")
        return 0

    if a.degisen:
        for x in ek:
            print(f"   + {x}")
        for x in deg:
            print(f"   ~ {x}")
        for x in sil:
            print(f"   - {x}")
        # Tamsayı bölmesi 2/2056'yı "%0" yapıyordu — "hiç değişmedi" yalanı.
        print(f"[   OK  ] degisim  {degisen} değişti / {toplam} dosya "
              f"(%{100 * degisen / toplam:.1f})")
        return 0

    # varsayılan: oran raporu
    oran = 100 * degisen / toplam
    print(f"   {degisen}/{toplam} dosya değişti (%{oran:.1f}) · "
          f"{toplam - degisen} dosya AYNI — yeniden işlenmesi gerekmez")
    if not eski:
        print("   (özet yok: ilk ölçüm, --yaz ile kaydet)")
    print(f"[   OK  ] degisim  %{oran:.1f} değişim")
    return 0


if __name__ == "__main__":
    sys.exit(main())

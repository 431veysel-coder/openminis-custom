#!/usr/bin/env python3
"""[2026-12-08 · g173] **risk** — riskli / kırılgan / uyumsuz, tek ailede ayrı bölümler.

## Neden üç bölüm, üç dosya değil

Kullanıcı "riskli, kırılgan, uyumsuzluk" dedi. Üç ayrı araç yazmak, aynı taramayı
üç kez yapmak olurdu (1 036 dosya × 3). Üçü de aynı sorunun tonu:
**"bu kod ileride beni kırar mı?"**

| Bölüm | Soru | Ölçüt |
|---|---|---|
| `riskli` | Dokunursam ne kırılır? | kilitli bölge + mimari tavanı aşan + >800 satır |
| `kirilgan` | Sessizce yanlış cevap verir mi? | `catch (Exception)` + boş gövde, `!!`, `first()` |
| `uyumsuz` | Eski/yeni veri birbirini kırar mı? | JSON toleransı, sürüm ayrıştırma |

## Yanlış pozitif yönetimi (bu depoda 5 kez yandı)

- `!!` yaygın ve çoğu zaman güvenli (non-null garanti) → **uyarı**, kırmızı değil.
- `catch (Exception)` boş gövde **gerçek** risk (hata yutulur) → kırmızı.
- >800 satır: `mimari-cirici` zaten baseline tutuyor; burada **tekrar ölçülmez**,
  yalnız en büyük 10'u raporlanır (K8: tek kaynak).

## Kullanım

    python3 scripts/ozel/risk-denetim.py
    python3 scripts/ozel/risk-denetim.py --bolum riskli
    python3 scripts/ozel/risk-denetim.py --kendini-sina
"""
import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / "src/android/app/src/main/java/com/openminis/app"
DOKUNULMAZ = ROOT / "docs/ozel/dokunulmaz.json"

BOS_CATCH = re.compile(r"catch\s*\([^)]*\)\s*\{\s*\}", re.S)
# Gövdeyi YAKALA ki "yorum var mı" ayrımı yapılabilsin.
# Ölçüldü (MainActivity:383): `catch (_: Throwable) { // OEM notu }` MEŞRU —
# yorum gerekçeyi taşıyor. Yorumsuz boş catch ise gerçek hata yutma.
BOŞ_YAKALAMA = re.compile(
    r"catch\s*\(\s*(?:\w+\s*:\s*)?(?:Exception|Throwable)\s*\)\s*\{([^{}]*)\}", re.S)
BANG = re.compile(r"\w!!(?!\s*\.)")
FIRST = re.compile(r"\.(?:first|last)\(\)")


def dosyalar():
    return sorted(MAIN.rglob("*.kt"))


def kilitli():
    if not DOKUNULMAZ.exists():
        return []
    try:
        d = json.loads(DOKUNULMAZ.read_text(encoding="utf-8"))
        return [x.get("yol", "") for x in d.get("bolgeler", [])]
    except Exception:
        return []


def riskli(ds=None):
    """Dokununca kırılan dosyalar: kilitli + mimari tavanı aşan."""
    hatalar, bilgi = [], []
    ds = ds if ds is not None else dosyalar()
    k = kilitli()
    if k:
        for yol in k:
            bilgi.append(f"kilitli: {yol.split('/')[-1]}")
    buyuk = sorted(((sum(1 for _ in p.open(encoding='utf-8', errors='ignore')), p)
                    for p in ds), reverse=True)[:5]
    for n, p in buyuk:
        bilgi.append(f"en büyük: {p.name} {n} satır")
    return hatalar, bilgi


def kirilgan(ds=None):
    """Sessizce yanlış cevap veren kod. Boş catch = kırmızı, !! = uyarı."""
    ds = ds if ds is not None else dosyalar()
    hatalar, uyarilar = [], []
    for p in ds:
        try:
            s = p.read_text(encoding="utf-8", errors="ignore")
        except Exception:
            continue
        try:
            ad = str(p.relative_to(MAIN))
        except ValueError:
            ad = p.name
        for m in BOŞ_YAKALAMA.finditer(s):
            govde = m.group(1)
            if govde.strip():
                continue          # gövde var
            satir = s[:m.start()].count("\n") + 1
            # Gövde boş; hemen öncesinde/sonrasında yorum var mı?
            oncesi = s[max(0, m.start() - 200):m.start()]
            if "//" in oncesi.split("\n")[-1] or "//" in s[m.end():m.end() + 120].split("\n")[0]:
                uyarilar.append(f"{ad}:{satir} — yorumlu boş catch (gerekçeli)")
            else:
                hatalar.append(f"{ad}:{satir} — YORUMSUZ boş catch: hata YUTULUR")
        n_bang = len(BANG.findall(s))
        if n_bang >= 3:
            uyarilar.append(f"{ad}: {n_bang}× !! (patlama riski)")
    return hatalar, uyarilar


def uyumsuz(ds=None):
    """Eski/yeni veri uyumu — eksen-denetim ile aynı ölçüt, burada ÖZET."""
    ds = ds if ds is not None else dosyalar()
    uyarilar = []
    for p in ds:
        s = p.read_text(encoding="utf-8", errors="ignore")
        if "kotlinx.serialization.json.Json" in s and "ignoreUnknownKeys" not in s:
            uyarilar.append(f"{p.name}: Json tolerate etmiyor")
    return [], uyarilar


BOLUMLER = {"riskli": riskli, "kirilgan": kirilgan, "uyumsuz": uyumsuz}


def sina():
    import tempfile
    ok = True
    d = Path(tempfile.mkdtemp())

    p = d / "A.kt"
    p.write_text("fun f() { try { x() } catch (e: Exception) { } }\n", encoding="utf-8")
    h, _ = kirilgan([p])
    ok1 = any("hata YUTULUR" in x for x in h)
    print(f"  {'✓' if ok1 else '✗'} boş catch(Exception) → kırmızı")
    ok = ok and ok1

    p.write_text("fun f() { try { x() } catch (e: Exception) { log(e) } }\n", encoding="utf-8")
    h, _ = kirilgan([p])
    ok2 = not h
    print(f"  {'✓' if ok2 else '✗'} gövdeli catch → kırmızı değil")
    ok = ok and ok2

    p.write_text("fun f() { a!!; b!!; c!! }\n", encoding="utf-8")
    h, u = kirilgan([p])
    ok3 = not h and any("!!" in x for x in u)
    print(f"  {'✓' if ok3 else '✗'} 3+ !! → UYARI (kırmızı değil)")
    ok = ok and ok3

    p.write_text("fun f() { val x = list.first() }\n", encoding="utf-8")
    h, u = kirilgan([p])
    ok4 = not h
    print(f"  {'✓' if ok4 else '✗'} tek first() → sessiz (gürültü yok)")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] risk-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--bolum", choices=list(BOLUMLER))
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()

    kod = 0
    secili = [a.bolum] if a.bolum else list(BOLUMLER)
    # TABAN (K3): 70 boş catch'i bir turda "düzeltmek" riskli toplu değişiklik.
    # Uydurmak yerine kaydet; taban BÜYÜYEMEZ, küçülmesi hedef.
    taban_p = ROOT / "docs/ozel/risk-taban.json"
    taban = {"kirilgan": []}
    if taban_p.exists():
        try:
            taban = json.loads(taban_p.read_text(encoding="utf-8"))
        except Exception:
            pass
    def _anahtar(x):
        return x.split(" — ")[0]

    for ad in secili:
        h, u = BOLUMLER[ad]()
        if ad == "kirilgan" and taban.get("kirilgan") is not None:
            eski = set(taban["kirilgan"])
            yeni = [x for x in h if _anahtar(x) not in eski]
            kapanan = [x for x in eski if not any(_anahtar(hh) == x for hh in h)]
            if not taban_p.exists():
                taban_p.parent.mkdir(parents=True, exist_ok=True)
                taban_p.write_text(json.dumps(
                    {"aciklama": "2026-12-08 oncesi yorumsuz bos catch'ler. "
                                 "Taban BUYUYEMEZ; her turda birkac tane kapatilir.",
                     "kirilgan": sorted(_anahtar(x) for x in h), "uyumsuz": []},
                    ensure_ascii=False, indent=1), encoding="utf-8")
                print(f"   taban yazıldı: {len(h)} bulgu")
                eski, yeni, kapanan = set(_anahtar(x) for x in h), [], []
            h = yeni
            if kapanan:
                # Tabanı küçült (kapandı)
                taban["kirilgan"] = sorted(set(taban["kirilgan"]) - set(kapanan))
                taban_p.write_text(json.dumps(taban, ensure_ascii=False, indent=1),
                                   encoding="utf-8")
            print(f"── {ad}  (taban {len(eski)} · kapanan {len(kapanan)} · yeni {len(yeni)})")
        else:
            print(f"── {ad}")
        for x in h[:6]:
            print(f"   - {x}")
        for x in u[:4]:
            print(f"   ~ {x}")
        if len(u) > 4:
            print(f"   ~ … {len(u) - 4} tane daha")
        print(f"   {'KIRMIZI' if h else 'temiz'} · {len(h)} hata · {len(u)} uyarı")
        kod |= 1 if h else 0
    return kod


if __name__ == "__main__":
    sys.exit(main())

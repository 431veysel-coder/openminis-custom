#!/usr/bin/env python3
"""[2026-12-08 · g183] **kural** — yazılı kuralın UYGULAYANI var mı?

## Kullanıcının sorusu (asıl gerekçe)

"Soru kurallarımıza ne kadar uyuyoruz, kurallarımız ne kadar geçerli? Bazı
kurallarımız yanlış, hatalı, eksik olabilir; bunlara iyice bakalım."

## Ölçülen arıza

`docs/ozel/SERT-KURALLAR.md` 12 kural (K1–K12) yazıyor. Ama **K2'nin kendisi**
ihlal ediliyordu:

- "Sabit ≠ kapı: bir sayıyı yazdıysan onu **okuyan** adım da yaz."
- GLOBAL.md'de "≤120 satır" yazıyordu → okuyan adım **yoktu** (g158'de eklendi)
- "Son 10 sürüm" bir niyetti → CI'da karşılığı **0 satır** (102 yayın birikti)
- 25 kapı `--kendini-sina` taşımıyordu (K10), kimse saymıyordu (g164)

Yani kural defteri, kendi kuralını uygulamıyordu. Bu kapı onu kapatır.

## Kural → kapı eşlemesi

Her kural için **en az bir çalışan kapı** olmalı. Eşleme `KURAL_KAPI`
tablosunda; her satır bir kapı adıdır ve `kapi.py`'de kayıtlı olmak zorundadır.
Kapı silinirse ya da adı değişirse bu denetim kırmızı yanar — böylece
"kural var, uygulayan yok" sessizce oluşamaz.

## Üçüncü denetim: kural metni ile kapı niyeti çelişiyor mu

`docs/ozel/SERT-KURALLAR.md`'deki kural sayısı ile `KURAL_KAPI` anahtar sayısı
eşit değilse kırmızı (yeni kural yazılmış, eşleme unutulmuş).

## Kullanım

    python3 scripts/ozel/kural-denetim.py
    python3 scripts/ozel/kural-denetim.py --liste
    python3 scripts/ozel/kural-denetim.py --kendini-sina
"""
import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
KURALLAR = ROOT / "docs/ozel/SERT-KURALLAR.md"
KAPI = ROOT / "scripts/ozel/kapi.py"

# Kural → onu UYGULAYAN kapı(lar). Boş liste = uygulayan yok (kırmızı).
KURAL_KAPI = {
    "K1": ["defter"],                 # kanıtsız iş kapanmaz
    "K2": ["eksen"],                  # sabit ≠ kapı (parametre ekseni)
    "K3": ["pano", "eksen"],          # ölçemediğini uydurma (⚪ ayrımı)
    "K4": ["pano"],                   # kırmızıda gönderme (KARAR satırı)
    "K5": ["is-akisi"],               # en az yetki (gerekçesiz write)
    "K6": ["is-akisi", "etiket"],     # tedarikçi sabitlenir (action SHA)
    "K7": ["dokunulmaz"],             # geri alınamaz işlem (kilitli bölge)
    "K8": ["cift-tanim", "varlik-parite"],  # tek kaynak
    "K9": ["olu-cekirdek"],           # yazılan kod görünmüyorsa yoktur
    "K10": ["eksen"],                 # kapı kendi kendini sınar (dürüstlük)
    "K11": ["ayristirma"],            # her görevde eksen taranır
    "K12": ["karar"],                 # iki rol çakışırsa karar YAZILIR (denetlenir)
    "K13": ["istisna"],               # istisna yazılı + kanıtlı olur
}


def kayitli_kapilar():
    if not KAPI.exists():
        return set()
    s = KAPI.read_text(encoding="utf-8")
    return set(re.findall(r'^\s+"([a-z0-9\-]+)": \(', s, re.M))


def metindeki_kurallar():
    if not KURALLAR.exists():
        return []
    s = KURALLAR.read_text(encoding="utf-8")
    return sorted(set(re.findall(r"^##\s+(K\d+)\s", s, re.M)),
                  key=lambda x: int(x[1:]))


def denetle(kayitli=None, metin=None, esleme=None):
    kayitli = kayitli if kayitli is not None else kayitli_kapilar()
    metin = metin if metin is not None else metindeki_kurallar()
    esleme = esleme if esleme is not None else KURAL_KAPI
    hatalar, bilgi = [], []

    # 1 — metinde olup eşlemede olmayan kural
    for k in metin:
        if k not in esleme:
            hatalar.append(f"{k} metinde var, KURAL_KAPI eşlemesinde YOK — "
                           f"uygulayan kapısı yazılmamış (K2'nin kendisi)")
    # 2 — eşlemede olup metinde olmayan
    for k in esleme:
        if metin and k not in metin:
            hatalar.append(f"{k} eşlemede var, kural metninde YOK — silinmiş kural")
    # 3 — eşlenen kapı gerçekten kayıtlı mı
    for k, kapilar in esleme.items():
        if not kapilar:
            hatalar.append(f"{k} için kapı tanımlı değil")
            continue
        for kap in kapilar:
            if kap not in kayitli:
                hatalar.append(f"{k} → '{kap}' kapısı kapi.py'de YOK "
                               f"(silinmiş ya da adı değişmiş)")
    bilgi.append(f"{len(metin)} kural · {len(esleme)} eşleme · {len(kayitli)} kapı")
    return hatalar, bilgi


def sina():
    ok = True

    h, _ = denetle({"a"}, ["K1", "K2"], {"K1": ["a"]})
    ok1 = any("K2 metinde var" in x for x in h)
    print(f"  {'✓' if ok1 else '✗'} eşlemesiz kural → kırmızı")
    ok = ok and ok1

    h, _ = denetle({"a"}, ["K1"], {"K1": ["silinmis-kapi"]})
    ok2 = any("kapi.py'de YOK" in x for x in h)
    print(f"  {'✓' if ok2 else '✗'} eşlenen kapı silinmiş → kırmızı")
    ok = ok and ok2

    h, _ = denetle({"a", "b"}, ["K1", "K2"], {"K1": ["a"], "K2": ["b"]})
    ok3 = not h
    print(f"  {'✓' if ok3 else '✗'} tam eşleme → yeşil")
    ok = ok and ok3

    h, _ = denetle({"a"}, ["K1"], {"K1": ["a"], "K9": ["a"]})
    ok4 = any("kural metninde YOK" in x for x in h)
    print(f"  {'✓' if ok4 else '✗'} metinde olmayan kural → kırmızı")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] kural-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--liste", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()

    h, b = denetle()
    if a.liste:
        for k, v in KURAL_KAPI.items():
            print(f"   {k} → {', '.join(v) if v else '(yok)'}")
    for x in b:
        print(f"   ~ {x}")
    for x in h:
        print(f"   - {x}")
    print(f"[{'KIRMIZI' if h else '   OK  '}] kural  {len(h)} uygulanmayan")
    return 1 if h else 0


if __name__ == "__main__":
    sys.exit(main())

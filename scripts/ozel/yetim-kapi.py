#!/usr/bin/env python3
"""yetim-kapi.py — kayıtlı ama CI'da hiç koşmayan kapı var mı?

## Neden var (2026-12-12)
Ölçüm: `kapi.py`'de **84 kapı** kayıtlı, bunların yalnız **29'u** CI'da koşuyor.
`apk.yml`'nin kendi yorumu 2026-12-05'te "22 kapının 11'i koşmuyordu" diyordu —
kayma sürüyor ve büyümüş. Yeni eklediğimiz `anayasa-kapsam`, `katalog`,
`rol-kapsam`, `surum-iddia`, `harf-cakismasi` **zorunlu** (`True`) işaretli ama
hiçbir iş akışında çağrılmıyor: depo, ölçtüğünden fazlasını vaat ediyor.

Bu, "kapı var" ile "kapı koşuyor" arasındaki farktır ve sessizdir.

## Yöntem
1. `kapi.py` `GATES` sözlüğünden kapı adlarını çıkar.
2. Her iş akışında iki tür çağrı ara:
   · `kapi.py <ad1> <ad2> …` — o adlar koşuyor.
   · `python3 scripts/ozel/<betik>.py` — kapı kapi.py dışında doğrudan koşuyor.
3. Yorum satırları **sayılmaz**: `apk.yml`'de bir yorumda `kapi.py` geçiyor;
   onu çağrı sanmak kapıyı kör yapar.

## Sınıflar
- **koşuyor** — kapi.py ile ya da doğrudan bir iş akışında çağrılıyor.
- **dış yol** — betiği depo dışında (`devir`): CI'da fiziksel olarak yok, ama
  kaydı silmek yerine işaretliyoruz.
- **yetim** — hiçbir yerde çağrılmıyor.

Çıkış: 0 yetim yok · 1 yetim var · 2 kör
"""
import os
import re
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
KAPI = os.path.join(ROOT, "scripts/ozel/kapi.py")
WF = os.path.join(ROOT, ".github/workflows")

ASGARI_KAPI = 40

# [2026-12-12] Bilerek CI'da koşmayan kapılar — GEREKÇESİ ZORUNLU.
# Gerekçesiz muafiyet kapının kendisini öldürür (bu deponun kuralı).
BILEREK_DISARIDA = {
    "io": "sandbox'a özgü (/var/minis yolu CI'da yok); CI'da '0 sorun' sahte yeşil olurdu",
    "tip": "yerel kotlinc ister; CI'da Gradle derlemesi onun yerini tutar (4 dk tasarruf)",
    "pano": "yerel özet aracı: kapıları koşar ve renkli tek ekran basar; "
            "CI'da faydası yok (raporu GitHub zaten veriyor)",
}


def oku(yol):
    try:
        with open(yol, encoding="utf-8") as f:
            return f.read()
    except OSError:
        return ""


def kapilar(metin):
    """GATES içindeki (ad, betik yolu ya da '') çiftleri."""
    bas = metin.find("GATES")
    if bas < 0:
        return []
    sonuc = []
    # Çok satırlı tuple'lar var (`ceviri-kapsam`); bloğu ad-ad izleyerek oku.
    # Çok satırlı tuple'da `True` ile `)` arasında virgül var:
    #     "ceviri-kapsam": (
    #         [...],
    #         True,
    #     ),
    # İlk hâlde `True\)` beklendiği için bu kapı hiç görülmüyordu ve
    # kendini-sına 2/3 düştü — sınavın yakaladığı gerçek bir ayrıştırma hatası.
    for m in re.finditer(r'^\s{4}"([a-z0-9-]+)":\s*\(\s*\[(.*?)\],\s*(True|False)\s*,?\s*\)',
                         metin[bas:], re.M | re.S):
        ad, komut = m.group(1), m.group(2)
        betik = re.search(r'"(scripts/ozel/[a-z0-9_-]+\.py)"', komut)
        if betik:
            sonuc.append((ad, betik.group(1).split("/")[-1]))
        elif re.search(r'"/var/minis/', komut):
            # Depo dışı betik: CI'da fiziksel olarak yok.
            sonuc.append((ad, "!dis"))
        else:
            sonuc.append((ad, ""))
    return sonuc


def yorumlari_at(metin):
    """YAML'de `#` sonrasını at — yorumdaki `kapi.py` bir çağrı değildir."""
    return "\n".join(
        satir.split("#", 1)[0] if not satir.lstrip().startswith("#") else ""
        for satir in metin.splitlines()
    )


def is_akislari():
    if not os.path.isdir(WF):
        return {}
    out = {}
    for ad in sorted(os.listdir(WF)):
        if ad.endswith((".yml", ".yaml")):
            out[ad] = yorumlari_at(oku(os.path.join(WF, ad)))
    return out


def denetle():
    metin = oku(KAPI)
    if not metin:
        print("yetim-kapi: kapi.py okunamadı (KÖR)", file=sys.stderr)
        return 2
    kayitli = kapilar(metin)
    if len(kayitli) < ASGARI_KAPI:
        print("yetim-kapi: KÖR — %d kapı bulundu (asgari %d). Ayrıştırma bozulmuş olabilir."
              % (len(kayitli), ASGARI_KAPI), file=sys.stderr)
        return 2

    akislar = is_akislari()
    if not akislar:
        print("yetim-kapi: iş akışı bulunamadı (KÖR)", file=sys.stderr)
        return 2

    # kapi.py çağrılarında geçen adlar (katlanmış YAML bloğu satır satır sayılır)
    kapi_ile = set()
    for ad, govde in akislar.items():
        for blok in re.finditer(r'kapi\.py([^\n]*(?:\n\s{2,}[^\n]*)*)', govde):
            for kapi_adi, _ in kayitli:
                if re.search(r'\b%s\b' % re.escape(kapi_adi), blok.group(1)):
                    kapi_ile.add(kapi_adi)

    # doğrudan betik çağrıları
    dogrudan = set()
    for ad, govde in akislar.items():
        for kapi_adi, betik in kayitli:
            if betik and re.search(r'scripts/ozel/%s\b' % re.escape(betik), govde):
                dogrudan.add(kapi_adi)

    kosan = kapi_ile | dogrudan
    yetim, dis_yol = [], []
    for ad, betik in kayitli:
        if ad in kosan:
            continue
        if betik == "!dis" or (
            betik and not os.path.exists(os.path.join(ROOT, "scripts/ozel", betik))
        ):
            dis_yol.append(ad)
        else:
            yetim.append(ad)

    # Gerekçeli istisnaları ayrı say — yetim listesini şişirmesinler.
    gerekceli = [a for a in yetim if a in BILEREK_DISARIDA]
    yetim = [a for a in yetim if a not in BILEREK_DISARIDA]
    print("yetim-kapi: %d kayıtlı · %d koşuyor (%d kapi.py, %d doğrudan) · %d yetim · "
          "%d gerekçeli-istisna · %d dış yol"
          % (len(kayitli), len(kosan), len(kapi_ile), len(dogrudan),
             len(yetim), len(gerekceli), len(dis_yol)))
    if gerekceli:
        for a in sorted(gerekceli):
            print("  gerekçeli: %s — %s" % (a, BILEREK_DISARIDA[a]))

    if dis_yol:
        print("  dış yol (betik depoda yok, CI'da koşamaz): %s" % ", ".join(sorted(dis_yol)))
    if yetim:
        print("  YETİM (%d):" % len(yetim))
        print("   " + ", ".join(sorted(yetim)))
        print("  Not: bir kapıyı CI'ya bağlamak tek satırlık iş olsa da, her turda")
        print("  çalışmayan kapı 'yeşil' değil 'ölçülmedi' demektir.")
        return 1
    print("yetim-kapi: temiz")
    return 0


def kendini_sina():
    gecen = toplam = 0
    ornek = '''GATES = {
    "bir": ([sys.executable, "scripts/ozel/bir.py"], True),
    "iki": ([sys.executable, "scripts/ozel/iki.py"], True),
}'''
    k = kapilar(ornek)
    toplam += 1
    gecen += int(len(k) == 2 and k[0][0] == "bir" and k[0][1] == "bir.py")

    toplam += 1
    y = yorumlari_at("run: kapi.py bir\n# run: kapi.py iki\n  # değil\n")
    gecen += int("iki" not in y and "bir" in y)

    toplam += 1
    coklu = '''GATES = {
    "ceviri-kapsam": (
        [sys.executable, "scripts/ozel/ceviri-kapsam.py", "--min-tr", "85"],
        True,
    ),
    "uc": ([sys.executable, "scripts/ozel/uc.py"], False),
}'''
    gecen += int(len(kapilar(coklu)) == 2)
    print("kendini-sina: %d/%d geçti" % (gecen, toplam))
    return 0 if gecen == toplam else 1


def main(argv):
    if "--kendini-sina" in argv:
        return kendini_sina()
    return denetle()


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

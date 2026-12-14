#!/usr/bin/env python3
"""[2026-12-08 · g194] **aile** — her ailenin üyeleri, kapısı ve sağlığı tek tabloda.

## Kullanıcının sorusu

"Diğer aileler için de geçerli; başka ailelerimiz de var, bunlar için de bir
bakalım: eklememiz gereken, düzenlememiz gereken, bağlamamız gereken."

## Ölçülen durum (bu dosyayı yazmadan önce)

7 paket, 60 kayıtlı kapı, ama **aile kavramı hiçbir yerde yazılı değildi**.
Hangi kapı hangi aileye ait, hangi ailenin kapısı yok — bunu yalnız ben biliyordum.
Yani bilgi, ölçülebilir bir yerde değil kafamdaydı. Bu dosya o boşluğu kapatır.

## Kural

Her aile:
1. **üye kapılar** listeler (en az 1),
2. bir **karar kapısı** taşır (ailenin sağlığını o kapı söyler),
3. üyeleri `kapi.py`'de **kayıtlı** olmalı.

Kayıtlı olmayan üye → kırmızı (silinmiş/yeniden adlandırılmış kapı).
Karar kapısı yok → kırmızı (aile var, hükmü yok).

## Aileler bugün

| Aile | Karar kapısı | Ne söyler |
|---|---|---|
| log | `log` | zincir bozuk mu, kanal üretecisi var mı |
| kırılganlık | `eksen` | riskli/kırılgan/uyumsuz |
| bağımlılık | `depo` | modül grafiği, döngü |
| ayıklama | `olu-cekirdek` | ölü çekirdek borcu |
| kural | `kural` | kural→kapı eşlemesi |
| iddia | `karar` | iddianın kanıtı |
| bağ | `bag` | defter↔DURUM↔plan |
| sabitleme | `dokunulmaz` | kilitli bölge |
| renk | `pano` | tek sayfa karar |
| yerel | `tip` | yerel tip denetimi + taban |
| akış | `is-akisi` | workflow güvenliği |
| yayın | `yayin` | yayın↔depo sapması |
| disk | `io` | bütçe, atomik yazma |

## Kullanım

    python3 scripts/ozel/aile-denetim.py
    python3 scripts/ozel/aile-denetim.py --tablo
    python3 scripts/ozel/aile-denetim.py --kendini-sina
"""
import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
KAPI = ROOT / "scripts/ozel/kapi.py"
LOG = ROOT / "docs/ozel/log.jsonl"

# Aile → (karar kapısı, üyeler, ne ölçer)
AILELER = {
    "log": ("log", ["log", "cokme-veri", "cokme"], "zincir, kanal, üretici"),
    # `uyum` bir kapı DEĞİL: `eksen --uzanti uyum` alt bölümü. Tabloya kapı
    # diye yazmak yanlıştı (kapı kendi kendini yakaladı).
    "kırılganlık": ("eksen", ["eksen", "yol", "uzanti"],
                    "riskli, kırılgan, uyumsuz"),
    "bağımlılık": ("depo", ["depo", "sorumluluk", "proot-argv"], "grafik, döngü, sürüm"),
    "ayıklama": ("olu-cekirdek", ["olu-cekirdek", "olu-kod", "olu-kod-sina", "cift-tanim"],
                 "ölü çekirdek, ölü kod, yinelenen ad"),
    "kural": ("kural", ["kural"], "kural→kapı eşlemesi"),
    "iddia": ("karar", ["karar", "istisna"], "iddianın kanıtı, istisna"),
    "bağ": ("bag", ["bag", "sayi", "defter", "paket", "ayristirma"], "defter↔DURUM↔plan"),
    "sabitleme": ("dokunulmaz", ["dokunulmaz", "bolge", "degisim"], "kilit, sahiplik, özet"),
    "renk": ("pano", ["pano"], "tek sayfa karar"),
    "yerel": ("tip", ["tip"], "yerel tip denetimi + taban"),
    "akış": ("is-akisi", ["is-akisi", "etiket"], "workflow güvenliği, SHA"),
    "yayın": ("yayin", ["yayin", "apk-butce", "apk-arsiv"],
              "yayın↔depo sapması, boyut"),
    "disk": ("io", ["io", "serpinti"], "bütçe, atomik yazma"),
    # --- 2026-12-08: sahipsiz kalan 25 kapı için eksik aileler ---
    "envanter": ("durum", ["durum", "durum-asset", "devir", "baglam", "baglam-sina",
                          "yapilacaklar", "korpus", "yapisal"],
                 "durum, devir, bağlam bütçesi, yapısal"),
    "dil": ("ceviri", ["ceviri", "ceviri-kapsam", "duyuru"], "çeviri kapsamı, duyuru"),
    "görünürlük": ("harita", ["harita", "gorunurluk", "parite", "varlik-parite"],
                   "harita, parite, görünürlük"),
    "CI": ("denetim", ["denetim", "derleme-sure", "entegrasyon", "hata-alani", "sessiz"],
           "denetim, süre, entegrasyon, sessiz bozulma"),
    "test": ("test-kalite", ["test-kalite", "ayristirma-sina"],
             "test kalitesi, kendini sına"),
    "sözdizimi": ("xml", ["xml", "kotlin", "import", "uye"],
                  "xml kaçışı, kotlin, import, üye"),
    "sözleşme": ("oda-sozlesmesi", ["oda-sozlesmesi"], "oda→olay eşlemesi"),
}


def kayitli():
    if not KAPI.exists():
        return set()
    return set(re.findall(r'^\s+"([a-z0-9\-]+)": \(',
                          KAPI.read_text(encoding="utf-8"), re.M))


def kanal_sagligi():
    """Log ailesinin gerçek sağlığı: kaç kanal doldu."""
    if not LOG.exists():
        return 0, 0
    import json
    kanallar = set()
    for l in LOG.read_text(encoding="utf-8").splitlines():
        try:
            kanallar.add(json.loads(l).get("kanal"))
        except Exception:
            pass
    return len(kanallar), 11


def denetle(aileler=None, kayit=None):
    aileler = aileler if aileler is not None else AILELER
    kayit = kayit if kayit is not None else kayitli()
    hatalar, bilgi = [], []
    gorulen = set()
    for ad, (karar, uyeler, ne) in aileler.items():
        if not karar:
            hatalar.append(f"{ad}: karar kapısı yok — aile var, hükmü yok")
        elif karar not in kayit:
            hatalar.append(f"{ad}: karar kapısı '{karar}' kapi.py'de YOK")
        if not uyeler:
            hatalar.append(f"{ad}: üye kapı yok")
        for u in uyeler:
            if u not in kayit:
                hatalar.append(f"{ad}: üye '{u}' kapi.py'de YOK (silinmiş/adı değişmiş)")
            if u in gorulen:
                hatalar.append(f"'{u}' iki aileye ait — sahiplik belirsiz (K8)")
            gorulen.add(u)
        bilgi.append(f"{ad:12} {ne}")
    # kapsam: hiçbir aileye ait olmayan kapılar
    sahipsiz = sorted(kayit - gorulen)
    return hatalar, bilgi, sahipsiz


def sina():
    ok = True
    h, _, _ = denetle({"a": ("x", ["x"], "n")}, {"x"})
    ok1 = not h
    print(f"  {'✓' if ok1 else '✗'} sağlıklı aile → yeşil")
    ok = ok and ok1

    h, _, _ = denetle({"a": ("yok", ["yok"], "n")}, {"x"})
    ok2 = any("YOK" in x for x in h)
    print(f"  {'✓' if ok2 else '✗'} kayıtsız üye → kırmızı")
    ok = ok and ok2

    h, _, _ = denetle({"a": ("", ["x"], "n")}, {"x"})
    ok3 = any("karar kapısı yok" in x for x in h)
    print(f"  {'✓' if ok3 else '✗'} karar kapısı yok → kırmızı")
    ok = ok and ok3

    h, _, sah = denetle({"a": ("x", ["x"], "n")}, {"x", "sahipsiz"})
    ok4 = sah == ["sahipsiz"]
    print(f"  {'✓' if ok4 else '✗'} sahipsiz kapı raporlanır (kırmızı değil)")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] aile-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--tablo", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()

    h, b, sahipsiz = denetle()
    if a.tablo:
        for x in b:
            print(f"   {x}")
    for x in h:
        print(f"   - {x}")
    dolu, toplam = kanal_sagligi()
    print(f"   log kanalları: {dolu}/{toplam} dolu")
    if sahipsiz:
        print(f"   sahipsiz kapı ({len(sahipsiz)}): {', '.join(sahipsiz[:8])}"
              f"{' …' if len(sahipsiz) > 8 else ''}")
    print(f"[{'KIRMIZI' if h else '   OK  '}] aile  {len(AILELER)} aile · {len(h)} sorun")
    return 1 if h else 0


if __name__ == "__main__":
    sys.exit(main())

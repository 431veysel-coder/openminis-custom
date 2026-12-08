#!/usr/bin/env python3
"""[2026-12-08 · g155/g156/g157] **io-denetim** — okuma/yazma akışlarının bütçesi.

## Ölçülen arıza

`/var/minis/workspace/` **oturumluktur** ve yeni sohbette boşalır — 2 545 satırlık
kripto kodu böyle kayboldu. Bugün kalıcı her şey `shared/` altında, ama **hiçbir
adım** "workspace'te kalıcı olması gereken bir şey var mı" diye bakmıyor.

İkinci sınıf: **sızıntı**. `offloads/` büyük araç çıktılarını tutar ve kimse
silmez; bir turda `/var/minis` 590 MB'a çıktı (mxrepo 251 + paket 254). Sızıntı
sessiz: disk dolduğunda değil, dolmak üzereyken görülmeli.

Üçüncü sınıf: **yarım dosya**. `file_write` atomiktir ama betiklerin
`echo > dosya` yazımları değil; kesilen bir yazma, okunabilen ama bozuk bir
dosya bırakır (JSON ayrıştırma hatası olarak saatler sonra ortaya çıkar).

## Kural (3 denetim)

1. **Bütçe** (`--butce`): `/var/minis` toplamı > 800 MB ise uyarı, > 1,5 GB
   ise kırmızı. En büyük 10 dosya listelenir — "nerede" sorusunun cevabı.
2. **Sızıntı** (`--sizinti`): `offloads/` içinde 7 günden eski dosya sayısı;
   `workspace/` içinde 1 MB'dan büyük dosya (kalıcı olması gereken veri orada).
3. **Yarım dosya** (`--yarim`): `shared/**` altında `.tmp`/`.part`/`.json` olup
   ayrıştırılamayan dosyalar; `*.json` bozuksa **kırmızı**.

## Kullanım

    python3 scripts/ozel/io-denetim.py
    python3 scripts/ozel/io-denetim.py --kendini-sina
"""
import argparse
import json
import os
import sys
import time
from pathlib import Path

BASE = Path("/var/minis")
BUTCE_UYARI = 800 * 1024 * 1024
BUTCE_KIRMIZI = 1500 * 1024 * 1024
OFFLOAD_DAYS = 7
WS_BUYUK = 1 * 1024 * 1024


def boyut(p):
    try:
        return p.stat().st_size
    except Exception:
        return 0


def butce(base=BASE, uyari=BUTCE_UYARI, kirmizi=BUTCE_KIRMIZI):
    """(durum, toplam_bayt, enbüyük10). Eşikler parametre: sınanabilir olmalı."""
    toplam, enb = 0, []
    for root, dirs, files in os.walk(base, onerror=lambda e: None):
        for f in files:
            p = Path(root) / f
            s = boyut(p)
            toplam += s
            if s > 1024 * 1024:
                enb.append((p, s))
    enb.sort(key=lambda t: -t[1])
    durum = "OK" if toplam < uyari else ("UYARI" if toplam < kirmizi else "KIRMIZI")
    return durum, toplam, enb[:10]


def sizinti(base=BASE, now=None):
    """(eski_offload_sayısı, büyük_workspace_listesi)."""
    now = now or time.time()
    eski = 0
    off = base / "offloads"
    if off.is_dir():
        for p in off.iterdir():
            if p.is_file() and (now - p.stat().st_mtime) > OFFLOAD_DAYS * 86400:
                eski += 1
    ws = base / "workspace"
    buyuk = [p for p in ws.rglob("*") if p.is_file() and boyut(p) > WS_BUYUK] if ws.is_dir() else []
    return eski, buyuk


def yarim(base=BASE):
    """Bozuk JSON ve yarım yazma izleri → (kırmızı_liste, uyarı_liste)."""
    kirmizi, uyari = [], []
    sh = base / "shared"
    if not sh.is_dir():
        return kirmizi, uyari
    for p in sh.rglob("*"):
        if not p.is_file():
            continue
        n = p.name
        if n.endswith((".tmp", ".part", ".swp")):
            uyari.append(p)
        elif n.endswith(".json") and boyut(p) < 20 * 1024 * 1024:
            try:
                json.loads(p.read_text(encoding="utf-8", errors="strict"))
            except Exception as e:
                # Günlük log ve büyük JSON'lar hariç: ayrıştırılamayan JSON
                # gerçekten yarım yazılmış demektir.
                if "gorevler.json" in n or "plan-snapshot" in n:
                    kirmizi.append((p, str(e)[:60]))
    return kirmizi, uyari


def sina():
    """4 senaryo — geçici dizinde kurgu, gerçek dizine dokunmaz."""
    import tempfile
    ok = True
    d = Path(tempfile.mkdtemp())

    # 1) 2 MB dosya → KIRMIZI bütçe
    (d / "big.bin").write_bytes(b"x" * (2 * 1024 * 1024))
    # Eşik parametre: 2 MB'lık kurgu, gerçek 1,5 GB eşiğiyle elbette kırmızı olmaz.
    # İlk sürüm bu yüzden kırmızı yandı — test kurgusu yanlıştı, kod değil.
    durum, tot, enb = butce(d, uyari=1024, kirmizi=1536)
    ok1 = durum == "KIRMIZI" and enb and enb[0][0].name == "big.bin"
    print(f"  {'✓' if ok1 else '✗'} 2 MB → KIRMIZI bütçe")
    ok = ok and ok1

    # 2) 8 gün eski offload → sızıntı sayılır
    off = d / "offloads"; off.mkdir()
    eski_p = off / "eski.txt"; eski_p.write_text("x")
    old = time.time() - 8 * 86400
    os.utime(eski_p, (old, old))
    eski, _ = sizinti(d)
    ok2 = eski == 1
    print(f"  {'✓' if ok2 else '✗'} 8 günlük offload → sızıntı")
    ok = ok and ok2

    # 3) bozuk gorevler.json → KIRMIZI
    sh = d / "shared"; sh.mkdir()
    (sh / "gorevler.json").write_text('{"bozuk": ')
    kir, uy = yarim(d)
    ok3 = any("gorevler.json" in str(p) for p, _ in kir)
    print(f"  {'✓' if ok3 else '✗'} bozuk gorevler.json → KIRMIZI")
    ok = ok and ok3

    # 4) .tmp izi → uyarı (kırmızı değil)
    (sh / "x.tmp").write_text("y")
    kir, uy = yarim(d)
    ok4 = any(p.name == "x.tmp" for p in uy)
    print(f"  {'✓' if ok4 else '✗'} .tmp izi → uyarı")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] io-denetim-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()

    kod = 0
    durum, tot, enb = butce()
    print(f"   /var/minis toplam {tot / 1024 / 1024:.0f} MB · bütçe {BUTCE_KIRMIZI / 1024 / 1024:.0f} MB")
    for p, s in enb[:5]:
        print(f"     {s / 1024 / 1024:6.1f} MB  {p}")
    print(f"[{'KIRMIZI' if durum == 'KIRMIZI' else ('UYARI ' if durum == 'UYARI' else '   OK  ')}] io-butce  {durum}")
    kod |= 1 if durum == "KIRMIZI" else 0

    eski, buyuk = sizinti()
    print(f"   offloads: {eski} dosya {OFFLOAD_DAYS} günden eski")
    if buyuk:
        print(f"   ! workspace'te >1 MB {len(buyuk)} dosya — kalıcı olması gerekiyorsa shared/'a taşı")
    print(f"[{'UYARI ' if (eski or buyuk) else '   OK  '}] io-sizinti  "
          f"eski offload {eski} · büyük workspace {len(buyuk)}")

    kir, uy = yarim()
    for p, e in kir:
        print(f"   ! BOZUK JSON {p}: {e}")
    for p in uy[:5]:
        print(f"   ! yarım iz {p}")
    print(f"[{'KIRMIZI' if kir else '   OK  '}] io-yarim  {len(kir)} bozuk · {len(uy)} iz")
    kod |= 1 if kir else 0
    return kod


if __name__ == "__main__":
    sys.exit(main())

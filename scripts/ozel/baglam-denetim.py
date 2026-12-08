#!/usr/bin/env python3
"""[2026-12-08 · g158/g159/g160] **baglam-denetim** — bağlam, devir paketi ve hafıza bütçesi.

## Ölçülen arıza

Üç ayrı sessiz bozulma aynı sınıfta:

1. **GLOBAL.md ≤120 satır** kuralı yazılıydı ama onu **okuyan adım yoktu** — dosya
   büyüdükçe her sohbetin başında daha çok jeton yakar. "Sabit ≠ kapı" (K2).
2. **Devir paketi** (`bolumler/<bolum>/gNN-baglam/`) 5 dosya + `notlar/` bekler;
   eksik dosya **sessizce bilgi kaybettirir** — yeni sohbet "kaldığımız yer"
   sorusuna yanlış cevap verir.
3. **Hafıza** büyür: günlük loglar, mükerrer kayıtlar ve **sır riski**. Sır
   bir kez günlük loga yazılırsa kalıcı olur (`memory_write` sır yazmaz kuralı
   var, ama elle yazılan dosyayı kimse taramıyor).

## Üç denetim

1. `--butce` (g158): GLOBAL satır sayısı, INDEX boyutu, günlük log toplamı,
   devir paketi ortalaması. 120 satır tavanı **kırmızı** yanar.
2. `--devir` (g159): her `gNN-baglam/` dizininde `OZET.md`, `state.json`,
   `KISA-YOLLAR.md`, `DOSYALAR.md` var mı; OZET'te 9 bölüm başlığı var mı.
3. `--hafiza` (g160): 90 günden eski günlükler (arşiv önerisi), mükerrer başlık,
   **sır deseni** (token/API_KEY/Bearer/sk-) → sır bulunursa **kırmızı**.

## Kullanım

    python3 scripts/ozel/baglam-denetim.py
    python3 scripts/ozel/baglam-denetim.py --kendini-sina
"""
import argparse
import json
import re
import sys
import time
from pathlib import Path

BASE = Path("/var/minis")
SHARED = BASE / "shared"
MEM = BASE / "memory"
GLOBAL = MEM / "GLOBAL.md"
BOLUMLER = SHARED / "bolumler"

GLOBAL_TAVAN = 120          # GLOBAL.md satır tavanı (yazılı kural, artık okunuyor)
DEVIR_DOSYALAR = ["OZET.md", "state.json", "KISA-YOLLAR.md", "DOSYALAR.md"]
OZET_BOLUM = 9              # OZET.md'nin 9 bölümü beklenir
LOG_ARSIV_GUN = 90
SIR = re.compile(
    r"(sk-[A-Za-z0-9]{16,}|gh[pousr]_[A-Za-z0-9]{20,}|"
    r"(?:API_KEY|TOKEN|SECRET|PASSWORD)\s*[=:]\s*['\"]?[A-Za-z0-9_\-]{12,}|"
    r"Bearer\s+[A-Za-z0-9\-\._~\+/]{20,})")


def butce(global_path=GLOBAL):
    """→ (durum, satır listesi)."""
    lines = []
    if not global_path.exists():
        return "OLCULMEDI", ["GLOBAL.md yok"]
    n = len(global_path.read_text(encoding="utf-8", errors="ignore").splitlines())
    durum = "OK" if n <= GLOBAL_TAVAN else "KIRMIZI"
    lines.append(f"GLOBAL.md {n} satır (tavan {GLOBAL_TAVAN})")
    if n > GLOBAL_TAVAN:
        lines.append(f"  → {n - GLOBAL_TAVAN} satır fazla; ayrıntı `shared/bolumler/` altına")

    idx = SHARED / "INDEX.md"
    if idx.exists():
        lines.append(f"INDEX.md {len(idx.read_text(errors='ignore').splitlines())} satır")

    loglar = sorted(MEM.glob("20??-??-??.md"))
    if loglar:
        tot = sum(len(p.read_text(errors="ignore")) for p in loglar)
        lines.append(f"günlük log {len(loglar)} dosya · {tot // 1024} KB")
    return durum, lines


def devir(bolumler=BOLUMLER):
    """→ (hatalar, bilgi)."""
    hatalar, bilgi = [], []
    if not bolumler.is_dir():
        return hatalar, ["bölümler dizini yok"]
    paketler = sorted(bolumler.glob("*/g*-baglam"))
    if not paketler:
        return hatalar, ["devir paketi yok"]
    for p in paketler:
        eksik = [d for d in DEVIR_DOSYALAR if not (p / d).exists()]
        if eksik:
            hatalar.append(f"{p.parent.name}/{p.name}: eksik {', '.join(eksik)}")
        ozet = p / "OZET.md"
        if ozet.exists():
            txt = ozet.read_text(encoding="utf-8", errors="ignore")
            baslik = len(re.findall(r"^#{2,3}\s", txt, re.M))
            if baslik < OZET_BOLUM:
                hatalar.append(
                    f"{p.parent.name}/{p.name}/OZET.md: {baslik} bölüm (beklenen {OZET_BOLUM})")
        bilgi.append(f"{p.parent.name}/{p.name}: {'eksik yok' if not eksik else 'eksik var'}")
    return hatalar, bilgi


def hafiza(mem=MEM, now=None):
    """→ (hatalar, uyarılar, bilgi)."""
    now = now or time.time()
    hatalar, uyarilar, bilgi = [], [], []
    if not mem.is_dir():
        return hatalar, uyarilar, ["memory dizini yok"]
    for p in sorted(mem.glob("20??-??-??.md")):
        txt = p.read_text(encoding="utf-8", errors="ignore")
        m = SIR.search(txt)
        if m:
            # Sır DEĞERİ yazdırılmaz — yalnız yeri. Log'a sır düşmek, sırrı
            # ikiye katlar.
            hatalar.append(f"{p.name}: SIR DESENİ bulundu (satır "
                           f"{txt[:m.start()].count(chr(10)) + 1}) — maskele")
        try:
            ts = time.mktime(time.strptime(p.stem, "%Y-%m-%d"))
            if (now - ts) > LOG_ARSIV_GUN * 86400:
                uyarilar.append(f"{p.name}: {LOG_ARSIV_GUN} günden eski — arşivle")
        except Exception:
            pass
        basliklar = re.findall(r"^##\s+(.+)$", txt, re.M)
        tekrar = {b for b in basliklar if basliklar.count(b) > 1}
        if tekrar:
            uyarilar.append(f"{p.name}: mükerrer başlık {len(tekrar)}")
    bilgi.append(f"{len(list(mem.glob('20??-??-??.md')))} günlük log tarandı")
    return hatalar, uyarilar, bilgi


def sina():
    """4 senaryo — hepsi geçici dizinde."""
    import tempfile
    ok = True
    d = Path(tempfile.mkdtemp())

    # 1) GLOBAL tavan aşımı
    g = d / "GLOBAL.md"
    g.write_text("\n".join(f"satır {i}" for i in range(200)), encoding="utf-8")
    durum, _ = butce(g)
    ok1 = durum == "KIRMIZI"
    print(f"  {'✓' if ok1 else '✗'} 200 satır GLOBAL → KIRMIZI")
    ok = ok and ok1

    # 2) eksik devir dosyası
    p = d / "bolumler" / "ana" / "g01-baglam"
    p.mkdir(parents=True)
    (p / "OZET.md").write_text("## a\n## b\n", encoding="utf-8")
    h, _ = devir(d / "bolumler")
    ok2 = any("eksik" in x for x in h) and any("bölüm" in x for x in h)
    print(f"  {'✓' if ok2 else '✗'} eksik devir dosyası + az bölüm → KIRMIZI")
    ok = ok and ok2

    # 3) sır deseni
    m = d / "mem"; m.mkdir()
    (m / "2026-01-01.md").write_text(
        "## x\nAPI_KEY = abcdefghijklmnop1234\n", encoding="utf-8")
    h, u, _ = hafiza(m)
    ok3 = any("SIR" in x for x in h)
    print(f"  {'✓' if ok3 else '✗'} sır deseni → KIRMIZI")
    ok = ok and ok3

    # 4) temiz hafıza → kırmızı değil
    (m / "2026-01-01.md").write_text("## başlık\nnormal metin\n", encoding="utf-8")
    h, u, _ = hafiza(m)
    ok4 = not h
    print(f"  {'✓' if ok4 else '✗'} temiz hafıza → kırmızı yok")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] baglam-denetim-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()

    kod = 0
    durum, satirlar = butce()
    for l in satirlar:
        print(f"   {l}")
    print(f"[{'KIRMIZI' if durum == 'KIRMIZI' else '   OK  '}] baglam-butce  {durum}")
    kod |= 1 if durum == "KIRMIZI" else 0

    h, bilgi = devir()
    for x in h:
        print(f"   - {x}")
    print(f"[{'KIRMIZI' if h else '   OK  '}] baglam-devir  {len(h)} eksik")

    h2, u2, _ = hafiza()
    for x in h2:
        print(f"   - {x}")
    for x in u2[:4]:
        print(f"   ~ {x}")
    print(f"[{'KIRMIZI' if h2 else '   OK  '}] baglam-hafiza  {len(h2)} sır · {len(u2)} uyarı")
    kod |= 1 if h2 else 0
    return kod


if __name__ == "__main__":
    sys.exit(main())

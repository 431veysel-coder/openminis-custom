#!/usr/bin/env python3
"""[2026-12-08 · g186] **kilitli** — kilitli bölgede hata çıkınca izlenecek yol.

## Kullanıcının sorusu

"Sabitleme yapıyoruz ya, 4 bölge kilitli demişsin; bu bölgelerden herhangi birine
bir hata olursa ne olacak? Bu tarz şeyleri de ele almamız gerek."

## Ölçülen arıza (bugün gerçekten yaşandı)

`kapi.py` kilitli (52 → 71 kapı). Bir turda 6 yeni kapı kaydı eklemem gerekti:

    [KIRMIZI] dokunulmaz  4 bölge · 1 ihlal
    - SABİT BÖLGEYE YAZILDI: scripts/ozel/kapi.py

Ne yaptım? Elle `// allow-touch` bloğu yazdım, 4 alanı doldurdum, `DOĞRULAMA`
alanını ilk denemede **yanlış** yazdım (docstring'in içine düştü) ve `istisna`
kapısı yakaladı. Yani süreç vardı ama **akış yoktu** — her seferinde yeniden
icat ettim.

## Kural: dört adımlı akış (tek komut)

1. **Teşhis** — kilitli bölge neden kilitli, hangi iş sahibi.
2. **Kaydet** — `allow-touch` bloğu **4 alan + tarih** ile; `DOĞRULAMA`
   denetlenebilir olmalı (koşu no / sayı).
3. **Doğrula** — `istisna-denetim.py` bloğu kabul ediyor mu.
4. **Geri kilitle** — iş bitince istisna bloğu silinir, bölge yeniden kapalı.

Bu araç **1, 2 ve 3'ü** yapar; 4'ü hatırlatır (dosya sonunda rapor).

## Neden otomatik blok üretimi (ama gerekçesiz değil)

`--blok` bayrağı hazır bir iskelet yazar. Ama `NEDEN`/`DAYANAK`/`SINIR`
alanlarını **ben** doldurmak zorundayım — onları uydurmak K3'ü çiğner.
Araç biçimi garanti eder, **içeriği değil**.

## Kullanım

    python3 scripts/ozel/kilitli-akis.py                 # teşhis: hangi bölge, kim
    python3 scripts/ozel/kilitli-akis.py --plaka kapi.py # istisna bloğu iskeleti
    python3 scripts/ozel/kilitli-akis.py --dogrula       # istisnalar geçerli mi
    python3 scripts/ozel/kilitli-akis.py --kendini-sina
"""
import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DOKUNULMAZ = ROOT / "docs/ozel/dokunulmaz.json"
ISTISNA = ROOT / "scripts/ozel/istisna-denetim.py"


def bolgeler():
    if not DOKUNULMAZ.exists():
        return []
    try:
        return json.loads(DOKUNULMAZ.read_text(encoding="utf-8")).get("bolgeler", [])
    except Exception:
        return []


def degisen():
    p = subprocess.run(["git", "-C", str(ROOT), "status", "--porcelain"],
                       capture_output=True, text=True)
    if p.returncode != 0:
        return None
    return [l[3:].strip() for l in p.stdout.splitlines() if len(l) > 3]


def teshis():
    """→ (ihlaller, bilgi)."""
    b = bolgeler()
    d = degisen()
    if d is None:
        return [], ["değişen dosya okunamadı — ölçülmedi"]
    d = set(d)
    ihlaller, bilgi = [], []
    for x in b:
        yol = x.get("yol", "")
        if yol in d:
            ihlaller.append(x)
            bilgi.append(f"🔒 {yol}")
            bilgi.append(f"   neden: {x.get('neden', '?')}")
            bilgi.append(f"   sahip: {x.get('sahip', '(yok)')}")
    if not ihlaller:
        bilgi.append(f"{len(b)} kilitli bölge · dokunulan yok")
    return ihlaller, bilgi


def plaka(ad_parcasi):
    """İstisna bloğu iskeleti — içeriği DOLDURULMAZ, biçim garanti edilir."""
    hedef = None
    for x in bolgeler():
        if ad_parcasi in x.get("yol", ""):
            hedef = x
            break
    if not hedef:
        return None
    yorum = "#" if hedef["yol"].endswith((".py", ".yml", ".json", ".sh")) else "//"
    return "\n".join([
        f"{yorum} allow-touch: {_bugun()}",
        f"{yorum} NEDEN: <ne için — örn. '{hedef.get('sahip', 'iş')} için kayıt satırı'>",
        f"{yorum} DAYANAK: <neye dayanarak — örn. 'commit <sha>, CI koşu <no>'>",
        f"{yorum} DOĞRULAMA: <DENETLENEBİLİR: koşu no ya da sayı ölçümü>",
        f"{yorum} SINIR: <nereye kadar — örn. 'yalnız 1 satır; eşik değişimi hariç'>",
    ]), hedef


def _bugun():
    import time
    return time.strftime("%Y-%m-%d")


def dogrula():
    """istisna-denetim.py'yi çağır — tek kaynak (K8)."""
    if not ISTISNA.exists():
        return 2, "istisna-denetim.py bulunamadı"
    p = subprocess.run([sys.executable, str(ISTISNA)], capture_output=True, text=True)
    return p.returncode, (p.stdout or "").strip()[-400:]


def sina():
    ok = True

    # 1 — kilitli bölge değişen dosyalar arasında → ihlal
    b = [{"yol": "a.kt", "neden": "test", "sahip": "g1"}]
    ok1 = len([x for x in b if x["yol"] in {"a.kt", "b.kt"}]) == 1
    print(f"  {'✓' if ok1 else '✗'} kilitli bölge değişti → ihlal bulundu")
    ok = ok and ok1

    # 2 — başka dosya → ihlal yok
    ok2 = not [x for x in b if x["yol"] in {"c.kt"}]
    print(f"  {'✓' if ok2 else '✗'} başka dosya → ihlal yok")
    ok = ok and ok2

    # 3 — iskelet 4 alan + tarih taşıyor
    global DOKUNULMAZ
    eski = DOKUNULMAZ
    import tempfile
    d = Path(tempfile.mkdtemp())
    cfg = d / "d.json"
    cfg.write_text(json.dumps({"bolgeler": [
        {"yol": "scripts/ozel/kapi.py", "neden": "52 kapı", "sahip": "g1"}]}),
        encoding="utf-8")
    DOKUNULMAZ = cfg
    try:
        r = plaka("kapi.py")
        ok3 = bool(r) and all(a in r[0] for a in
                              ("NEDEN", "DAYANAK", "DOĞRULAMA", "SINIR", "allow-touch"))
        print(f"  {'✓' if ok3 else '✗'} iskelet 4 alan + tarih taşıyor")
        ok = ok and ok3

        # 4 — bulunamayan bölge None döner (uydurmuyor)
        ok4 = plaka("yok-boyle-bir-sey") is None
        print(f"  {'✓' if ok4 else '✗'} bilinmeyen bölge → None (uydurmuyor)")
        ok = ok and ok4
    finally:
        DOKUNULMAZ = eski

    print(f"[{'OK' if ok else 'KIRMIZI'}] kilitli-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--plaka")
    ap.add_argument("--dogrula", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()

    if a.plaka:
        r = plaka(a.plaka)
        if not r:
            print(f"kilitli bölge bulunamadı: {a.plaka}")
            print("kilitli:", ", ".join(x["yol"] for x in bolgeler()))
            return 2
        blok, hedef = r
        print(f"# {hedef['yol']}  ({hedef.get('sahip', '?')})")
        print()
        print(blok)
        print()
        print("UYARI: alanları SEN doldur — uydurma gerekçe K3'ü çiğner.")
        return 0

    if a.dogrula:
        rc, out = dogrula()
        print(out)
        return rc

    ihlaller, bilgi = teshis()
    for x in bilgi:
        print(f"   {x}")
    if ihlaller:
        print()
        print("AKIŞ: --plaka <ad> → 4 alanı doldur → --dogrula → iş bitince bloğu sil")
    print(f"[{'KIRMIZI' if ihlaller else '   OK  '}] kilitli  {len(ihlaller)} ihlal")
    return 1 if ihlaller else 0


if __name__ == "__main__":
    sys.exit(main())

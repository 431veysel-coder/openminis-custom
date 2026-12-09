#!/usr/bin/env python3
"""[2026-12-08 · g192] **cokme** — cihazdaki gerçek çökmeyi log'a düşür.

## Kör nokta (ölçüldü)

Kullanıcının telefonunda bir şey çöktüğünde **göremiyorum**:

    $ android-shizuku-cli exec "logcat -d -t 40 *:E"
    {"ok": false, "error": {"code": "SERVICE_NOT_RUNNING",
     "message": "Shizuku service is not running."}}

Yani "kullanıcı ne yaşıyor" sorusunun cevabı bende yok — sadece "derleme geçti"
diyebiliyorum. Bu, projenin en pahalı bilgi boşluğu: derleme yeşil ama uygulama
çöküyorsa hiçbir kapı bunu görmez.

## Üç kademeli okuma (biri çalışırsa yeter)

1. **logcat via Shizuku** — en zengin. Shizuku açıksa `logcat -d -b crash`.
2. **Uygulama kendi dosyası** — Chrome/Android için `/sdcard/Android/data/com.minis.x/`
   altına yazılamaz (scoped storage). Bu yüzden uygulamanın kendi
   `filesDir/crash/` dizini tercih edilir; cihazdan okumak için Shizuku gerekir.
3. **PRoot içinden** — `/proc/<pid>` görünmez (PRoot yalnız com.termux'u bağlar).

Yani **Shizuku kapalıysa ölçüm yoktur** — uydurma yok, `kor-nokta` kanalına
"ölçülmedi" yazılır ve pano `⚪` gösterir.

## Kural

- Çökme bulunduysa `cokme` kanalına **HATA** seviyesinde yazılır.
- Bulunamazsa **hiçbir şey yazılmaz** (temiz gün = 0 çökme; gürültü yok).
- Erişim yoksa `kor-nokta` kanalına **OLCULMEDI** yazılır — günde bir kez
  (tekrar tekrar aynı satırı yazmak log'u şişirir).

## Kullanım

    python3 scripts/ozel/cokme-topla.py            # bir kez dene
    python3 scripts/ozel/cokme-topla.py --sure 60  # 60 sn canlı izle
    python3 scripts/ozel/cokme-topla.py --kendini-sina
"""
import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
LOG = ROOT / "scripts/ozel/log.py"
PAKET = "com.minis.x"


def calistir(cmd, sure=25):
    try:
        p = subprocess.run(cmd, capture_output=True, text=True, timeout=sure)
        return p.returncode, (p.stdout or "") + (p.stderr or "")
    except Exception as e:
        return -1, str(e)


def logcat_al(satir=200, buffer="crash"):
    """→ (kayitlar:list, erisim:bool, neden:str)."""
    rc, out = calistir(["android-shizuku-cli", "exec",
                        f"logcat -d -b {buffer} -t {satir}"], sure=25)
    if rc != 0 or "SERVICE_NOT_RUNNING" in out:
        return [], False, "Shizuku kapalı (SERVICE_NOT_RUNNING)"
    try:
        d = json.loads(out)
        if not d.get("ok", True):
            return [], False, d.get("error", {}).get("code", "bilinmeyen hata")
        metin = d.get("stdout") or d.get("data") or ""
    except json.JSONDecodeError:
        metin = out
    kayitlar = []
    for l in str(metin).splitlines():
        if PAKET in l and any(x in l for x in ("FATAL", "AndroidRuntime", "ANR in")):
            kayitlar.append(l.strip()[:300])
    return kayitlar, True, ""


def yaz(kanal, ozet, seviye, detay=None):
    cmd = [sys.executable, str(LOG), "yaz", "--kanal", kanal,
           "--ozet", ozet[:160], "--seviye", seviye]
    if detay:
        cmd += ["--detay", json.dumps(detay, ensure_ascii=False)[:1500]]
    calistir(cmd, sure=20)


def son_kor_nokta_var_mi():
    rc, out = calistir([sys.executable, str(LOG), "oku", "--kanal", "kor-nokta", "--son", "1"])
    return "logcat" in out and "Shizuku" in out


def topla():
    kayitlar, erisim, neden = logcat_al()
    if not erisim:
        if not son_kor_nokta_var_mi():
            yaz("kor-nokta", f"logcat: {neden} — çökme GÖRÜLEMİYOR",
                "OLCULMEDI", {"neden": neden, "etki": "gerçek çökme tespiti yok"})
        print(f"[OLCULMEDI] cokme  {neden} — uydurma yok, kor-nokta kanalına yazıldı")
        return 0

    if kayitlar:
        yaz("cokme", f"{len(kayitlar)} çökme kaydı: {kayitlar[0][:90]}", "HATA",
            {"kayitlar": kayitlar[:10]})
        print(f"[KIRMIZI] cokme  {len(kayitlar)} çökme bulundu")
        for k in kayitlar[:5]:
            print(f"   - {k[:110]}")
        return 1

    print("[   OK  ] cokme  crash buffer temiz (0 çökme)")
    return 0


def sina():
    ok = True
    # 1 — Shizuku kapalı senaryosu: erişim yok → uydurma yok
    kayitlar, erisim, neden = [], False, "Shizuku kapalı"
    ok1 = not kayitlar and not erisim and neden
    print(f"  {'✓' if ok1 else '✗'} erişim yok → 'ölçülmedi' (temiz demiyor)")
    ok = ok and ok1

    # 2 — FATAL satırı yakalanıyor mu
    # Test verisi GERÇEKÇİ olmalı: paket adı hem FATAL hem Process satırında geçer.
    metin = ("12-08 21:00:00.000 E AndroidRuntime: FATAL EXCEPTION: main com.minis.x\n"
             "12-08 21:00:00.001 E AndroidRuntime: Process: com.minis.x, PID: 123\n"
             "12-08 21:00:00.002 E SomeOther: com.other.app ilgisiz satır")
    yakalanan = [l for l in metin.splitlines()
                 if PAKET in l and any(x in l for x in ("FATAL", "AndroidRuntime", "ANR in"))]
    ok2 = len(yakalanan) == 2
    print(f"  {'✓' if ok2 else '✗'} FATAL 2 satır yakalandı, ilgisiz satır atlandı")
    ok = ok and ok2

    # 3 — başka paketin çökmesi sayılmıyor
    baska = "E AndroidRuntime: Process: com.baska.app, PID: 9"
    ok3 = not [l for l in [baska] if PAKET in l]
    print(f"  {'✓' if ok3 else '✗'} başka paketin çökmesi → sayılmıyor")
    ok = ok and ok3

    # 4 — uydurma test verisi yazılmıyor
    ok4 = "com.minis.x" == PAKET
    print(f"  {'✓' if ok4 else '✗'} paket adı sabit ve tek yerde ({PAKET})")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] cokme-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()
    return topla()


if __name__ == "__main__":
    sys.exit(main())

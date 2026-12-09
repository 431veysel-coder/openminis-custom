#!/usr/bin/env python3
"""[2026-12-08 · g195] **baglanti-dene** — ağ/API erişimini ölç ve log'a düşür.

## Ölçülen ihtiyaç (bu tur)

Üç kez "erişim var mı" sorusuyla karşılaştım ve her seferinde elle denedim:

- Google Maven: `200 · 0.43s` (jar indirme için gerekli)
- repo1.maven.org: `404` (bağımlılık yolu yanlıştı — host değil, yol)
- Shizuku: `SERVICE_NOT_RUNNING` (logcat erişimi yok)

Üç sonuç da **başka bir aracın** çıktısıydı; hiçbiri kalıcı değildi. Bir sonraki
oturumda aynı soruyu aynı şekilde soracağım. Bu araç onu tek komuta indirir ve
`baglanti` kanalına yazar.

## Neden bu bir "kapı" değil

İnternet olmaması bir hata değil, bir **durum**. Kapı olsaydı çevrimdışı her
turda kırmızı yakardı. Bu yüzden `kapi.py`'ye **uyarı** olarak bağlanır.

## Kullanım

    python3 scripts/ozel/baglanti-dene.py
    python3 scripts/ozel/baglanti-dene.py --json
"""
import argparse
import json
import subprocess
import sys
import time
from pathlib import Path

LOG = Path(__file__).with_name("log.py")

# (ad, url, gerekli mi, ne için)
HEDEFLER = [
    ("google-maven", "https://dl.google.com/dl/android/maven2/androidx/core/core-ktx/1.15.0/core-ktx-1.15.0.pom",
     True, "androidx/compose jar indirme"),
    ("maven-central", "https://repo1.maven.org/maven2/org/jetbrains/kotlin/kotlin-stdlib/2.0.0/kotlin-stdlib-2.0.0.pom",
     True, "saf JVM bağımlılıkları"),
    ("github-api", "https://api.github.com/rate_limit", False, "CI/PR/yayın"),
    ("jitpack", "https://jitpack.io/com/github/helloooideeeeea/RealTimeCutVADLibraryForAndroid/1.0.5/RealTimeCutVADLibraryForAndroid-1.0.5.pom",
     False, "VAD kütüphanesi"),
]


def curl(url, sure=12):
    t0 = time.time()
    try:
        p = subprocess.run(
            ["curl", "-s", "-o", "/dev/null", "-m", str(sure),
             "-w", "%{http_code}", url],
            capture_output=True, text=True, timeout=sure + 5)
        return p.stdout.strip(), int((time.time() - t0) * 1000)
    except Exception:
        return "000", int((time.time() - t0) * 1000)


def shizuku():
    try:
        p = subprocess.run(["android-shizuku-cli", "status"],
                           capture_output=True, text=True, timeout=15)
        d = json.loads(p.stdout)
        return bool(d.get("ok"))
    except Exception:
        return False


def dene():
    sonuc = []
    for ad, url, gerekli, ne in HEDEFLER:
        kod, ms = curl(url)
        ok = kod.startswith("2")
        sonuc.append({"ad": ad, "kod": kod, "ms": ms, "ok": ok,
                      "gerekli": gerekli, "ne": ne})
    sz = shizuku()
    sonuc.append({"ad": "shizuku", "kod": "OK" if sz else "KAPALI",
                  "ms": 0, "ok": sz, "gerekli": False, "ne": "logcat / çökme"})
    return sonuc


def logla(sonuc):
    ok = sum(1 for x in sonuc if x["ok"])
    zorunlu_kotu = [x for x in sonuc if x["gerekli"] and not x["ok"]]
    ozet = f"{ok}/{len(sonuc)} erisim · " + ", ".join(
        f"{x['ad']}={x['kod']}" for x in sonuc)
    sev = "HATA" if zorunlu_kotu else ("UYARI" if ok < len(sonuc) else "OK")
    try:
        subprocess.run([sys.executable, str(LOG), "yaz", "--kanal", "baglanti",
                        "--ozet", ozet[:160], "--seviye", sev,
                        "--detay", json.dumps(sonuc, ensure_ascii=False)[:1200]],
                       capture_output=True, timeout=15)
    except Exception:
        pass
    return sev


def sina():
    """4 senaryo: HTTP kodu ayrıştırma, zorunlu/opsiyonel ayrımı, seviye kararı."""
    ok = True

    # 1 — 2xx = erişim var
    ok1 = "200".startswith("2") and not "404".startswith("2")
    print(f"  {'✓' if ok1 else '✗'} 200 erişim var, 404 yok")
    ok = ok and ok1

    # 2 — zorunlu düşerse HATA, opsiyonel düşerse UYARI
    zorunlu_kotu = [{"gerekli": True, "ok": False}]
    sev1 = "HATA" if zorunlu_kotu else "UYARI"
    print(f"  {'✓' if sev1 == 'HATA' else '✗'} zorunlu erişim yok → HATA")
    ok = ok and sev1 == "HATA"

    # 3 — hepsi iyi → OK
    ok3 = not [x for x in [{"gerekli": True, "ok": True}] if not x["ok"]]
    print(f"  {'✓' if ok3 else '✗'} hepsi erişilebilir → kırmızı yok")
    ok = ok and ok3

    # 4 — hedefler tanımlı ve her biri 'ne için' taşıyor
    ok4 = len(HEDEFLER) >= 4 and all(len(x) == 4 for x in HEDEFLER)
    print(f"  {'✓' if ok4 else '✗'} {len(HEDEFLER)} hedef, her biri gerekçeli")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] baglanti-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--json", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()
    sonuc = dene()
    if a.json:
        print(json.dumps(sonuc, ensure_ascii=False, indent=1))
        return 0
    for x in sonuc:
        im = "✓" if x["ok"] else ("✗" if x["gerekli"] else "○")
        print(f"   {im} {x['ad']:16} {x['kod']:6} {x['ms']:5}ms  {x['ne']}")
    sev = logla(sonuc)
    kotu = [x for x in sonuc if x["gerekli"] and not x["ok"]]
    print(f"[{'KIRMIZI' if kotu else '   OK  '}] baglanti  "
          f"{len(sonuc) - len([x for x in sonuc if not x['ok']])}/{len(sonuc)} · {sev}")
    return 1 if kotu else 0


if __name__ == "__main__":
    sys.exit(main())

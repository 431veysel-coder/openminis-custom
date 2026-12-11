#!/usr/bin/env python3
"""[2026-12-08 · g189] **tip** — yerel tip denetimi (CI'yı beklemeden).

## Neden

H-029: yerelde tip denetimi yok → her turda 1-2 kırmızı CI (4,7–17 dk boşa).
Son 7 kırmızının **6'sı** tip hatasıydı. Ölçüm: bu cihazda kotlinc 2.5.0 +
android.jar çalışıyor, 1 036 dosya **203 sn**'de taranıyor.

## Ölçülen gerçekler (uydurma yok)

- `android.jar` tek başına yetmiyor: 707 dosyada **6 173 unresolved** → gerçek
  bağımlılıklar gerekiyor.
- Gradle ile 149 jar indirildi (93 MB, **54 sn**, tek seferlik).
- Compose **1.7.6** indirildi ama uygulama **BOM 2025.09** (Compose ~1.9)
  kullanıyor → `isImeVisible`, `rememberOverscrollEffect` gibi farklar.
- `rclone.aar` / `Gomobile` / `VADWrapper` / `mikepenz` repo'da YOK (rclone
  `deps/build_rclone_android.sh` çıktısı, gomobile gerektirir → cihazda üretilemez).
- Sonuç: 45 796 → **486 hata / 118 dosya**. Bunların tamamı **eksik kütüphane
  veya sürüm farkı**; gerçek kod hatası değil.

## Kural: taban çizgisi (baseline)

Bilinen-denetlenemez dosyalar `docs/ozel/yerel-tip-taban.json`'da. Kapı:

- Taban **dışında** hata varsa → **KIRMIZI** (yeni hata, benim hatam).
- Tabanda olan dosyada hata → susar (bilinen sınır).
- Taban **dışında** hata sayısı 0 → **yeşil** (değiştirdiğim kod tip-temiz).

Bu, "sabit ≠ kapı" kuralının doğru uygulaması: borç kayıtlı, büyümesi engelli.

## Kullanım

    python3 scripts/ozel/yerel-tip-denetim.py            # denetle
    python3 scripts/ozel/yerel-tip-denetim.py --taban    # tabanı yeniden yaz
    python3 scripts/ozel/yerel-tip-denetim.py --kur      # bağımlılıkları kur
    python3 scripts/ozel/yerel-tip-denetim.py --dosya X.kt   # tek dosya
    python3 scripts/ozel/yerel-tip-denetim.py --kendini-sina
"""
import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
YEREL = Path("/var/minis/shared/yerel-derleme")
JAVA_DIR = ROOT / "src/android/app/src/main/java"
# DİKKAT: `java` paket kökü DEĞİL; dosyalar com/openminis/app altında.
# İlk sürüm `JAVA_DIR / "scheduled/X.kt"` diye aradı, dosyayı bulamadı ve
# "0 hata" dedi — sessiz yanlış cevap (yol-denetim'in yakaladığı sınıf).
PAKET = JAVA_DIR / "com/openminis/app"
STUB = YEREL / "stub/com/openminis/app"
TABAN = ROOT / "docs/ozel/yerel-tip-taban.json"
KOTLINC = "/data/data/com.termux/files/usr/bin/kotlinc"
HATA_RE = re.compile(r"^(.+?\.kt):(\d+):\d+: error: (.+)$", re.M)


def sinif_yolu():
    cp = YEREL / "cp.txt"
    if not cp.exists():
        raise SystemExit("[KIRMIZI] tip  cp.txt yok — önce --kur")
    return cp.read_text().strip()


def stub_uret():
    """R ve BuildConfig — aapt2 olmadan üretilen sınıflar."""
    STUB.mkdir(parents=True, exist_ok=True)
    tur = {}
    for p in JAVA_DIR.rglob("*.kt"):
        for t, n in re.findall(r"R\.([a-z]+)\.([a-zA-Z0-9_]+)",
                               p.read_text(errors="ignore")):
            tur.setdefault(t, set()).add(n)
    s = ["package com.openminis.app", "", "// [g189] R stub — küçük harf (R.string).",
         "object R {"]
    for t, ns in sorted(tur.items()):
        s.append(f"    object {t} {{")
        s += [f"        const val {n}: Int = 0" for n in sorted(ns)]
        s.append("    }")
    s.append("}")
    (STUB / "R.kt").write_text("\n".join(s))
    alanlar = set()
    for p in JAVA_DIR.rglob("*.kt"):
        alanlar.update(re.findall(r"BuildConfig\.([A-Z_]+)", p.read_text(errors="ignore")))
    b = ["package com.openminis.app", "", "// [g189] BuildConfig stub."]
    for a in sorted(alanlar):
        tip = "Boolean" if a in ("DEBUG", "DEV_TOOLS", "SELF_UPDATE", "AUTO_UPDATE_CHECK",
                                 "IN_APP_INSTALL") else "String"
        deger = {"DEBUG": "true", "DEV_TOOLS": "true", "SELF_UPDATE": "true",
                 "AUTO_UPDATE_CHECK": "true", "IN_APP_INSTALL": "true"}.get(a, '""')
        b.append(f"object BuildConfig_{a} {{}}\nconst val {a}: {tip} = {deger}")
    # Basit ve doğru: nesne içinde topla
    govde = ["package com.openminis.app", "", "object BuildConfig {"]
    for a in sorted(alanlar):
        tip = "Boolean" if a in ("DEBUG", "DEV_TOOLS", "SELF_UPDATE", "AUTO_UPDATE_CHECK",
                                 "IN_APP_INSTALL") else "String"
        deger = {"DEBUG": "true", "DEV_TOOLS": "true", "SELF_UPDATE": "true",
                 "AUTO_UPDATE_CHECK": "true", "IN_APP_INSTALL": "true"}.get(a, '""')
        govde.append(f"    const val {a}: {tip} = {deger}")
    govde.append("}")
    (STUB / "BuildConfig.kt").write_text("\n".join(govde))


def _logla(kanal, ozet, seviye, detay=None):
    """[g193] Ölçüm log'a düşer — 'olcum' kanalının üreticisi."""
    import subprocess as _sp
    try:
        _sp.run([sys.executable, str(Path(__file__).with_name("log.py")), "yaz",
                 "--kanal", kanal, "--ozet", ozet[:160], "--seviye", seviye,
                 "--detay", json.dumps(detay or {}, ensure_ascii=False)],
                capture_output=True, timeout=15)
    except Exception:
        pass


def hizli_ozet():
    """Kaynak ağacının ucuz parmak izi (yol, boyut, mtime). 1 sn'den kısa."""
    import hashlib
    h = hashlib.sha256()
    for p in sorted(JAVA_DIR.rglob("*.kt")):
        st = p.stat()
        h.update(f"{p.relative_to(JAVA_DIR)}:{st.st_size}:{st.st_mtime_ns}\n".encode())
    return h.hexdigest()[:16]


def bellek_elde():
    """Kullanılabilir bayt (MemAvailable). Ölçülemezse None — uydurma yok."""
    try:
        for satir in Path("/proc/meminfo").read_text().splitlines():
            if satir.startswith("MemAvailable:"):
                return int(satir.split()[1]) * 1024
    except OSError:
        pass
    return None

# [p23 · 2026-12-11] SIGNAL 9 bütçesi.
#
# Ölçülen arıza: kotlinc `-J-Xmx3500m` ile çağrılıyor; cihazda
# MemAvailable 3.5 GB civarında. JVM heap'e 3.5 GB isteyip üzerine
# metaspace/thread stack eklenince toplam sınırı aşıyor → çekirdek
# SIGKILL (signal 9), çıktı boş, kapı "kırmızı" değil **çökmüş** oluyor.
# Birden fazla ağır koşu üst üste gelince olasılık artıyor.
#
# Kural: yeterli bellek yoksa DERLEME YAPILMAZ. Sessizce yanlış cevap
# ("0 hata") vermektense "ölçülmedi" demek doğru.
ESIK_BAYT = 2600 * 1024 * 1024   # heap + metaspace + marj
MIN_HEAP_MB = 1200


def derle(dosyalar=None, out=None):
    """kotlinc çalıştır → (hatalar:list[(dosya,satir,mesaj)], süre_ms).

    Bellek yetersizse [] DEĞİL None döner: çağıran "ölçülmedi" demeli.
    `[]` dönmek sessiz yanlış cevaptır (0 hata sanılır).
    """
    import time
    stub_uret()
    el = bellek_elde()
    if el is not None and el < ESIK_BAYT:
        print(f"   [bellek] MemAvailable {el//1048576} MB < eşik "
              f"{ESIK_BAYT//1048576} MB — derleme ATLANDI (signal 9 önleniyor)",
              file=sys.stderr)
        return None, 0
    # Heap'i eldeki belleğe göre kıs: 3500 sabit, sınırın üstünde kalabiliyordu.
    heap_mb = 3500
    if el is not None:
        heap_mb = max(MIN_HEAP_MB, min(3500, el // 1048576 - 900))
    hedef = dosyalar or [str(p) for p in sorted(JAVA_DIR.rglob("*.kt"))]
    arg = YEREL / "args-last.txt"
    arg.write_text("\n".join(hedef))
    out = out or (YEREL / "out")
    t0 = time.time()
    p = subprocess.run(
        [KOTLINC, f"-J-Xmx{heap_mb}m", "-nowarn", "-cp", sinif_yolu(),
         f"@{arg}", str(STUB / "R.kt"), str(STUB / "BuildConfig.kt"), "-d", str(out)],
        capture_output=True, text=True)
    ms = int((time.time() - t0) * 1000)
    hatalar = []
    for m in HATA_RE.finditer((p.stdout or "") + (p.stderr or "")):
        yol = m.group(1)
        try:
            yol = str(Path(yol).relative_to(ROOT))
        except ValueError:
            pass
        hatalar.append((yol, int(m.group(2)), m.group(3).strip()))
    return hatalar, ms


def denetle(hatalar, taban):
    yeni = [h for h in hatalar if h[0] not in taban]
    return yeni


def sina():
    ok = True
    taban = {"src/a.kt", "src/b.kt"}
    yeni = denetle([("src/a.kt", 1, "x")], taban)
    ok1 = not yeni
    print(f"  {'✓' if ok1 else '✗'} tabandaki dosya → susuyor")
    ok = ok and ok1

    yeni = denetle([("src/c.kt", 5, "tip hatası")], taban)
    ok2 = len(yeni) == 1
    print(f"  {'✓' if ok2 else '✗'} taban dışı → KIRMIZI")
    ok = ok and ok2

    yeni = denetle([("src/a.kt", 1, "x"), ("src/yeni.kt", 2, "y")], taban)
    ok3 = [h[0] for h in yeni] == ["src/yeni.kt"]
    print(f"  {'✓' if ok3 else '✗'} karışık → yalnız yeni dosya raporlanır")
    ok = ok and ok3

    ok4 = HATA_RE.search("src/x/Foo.kt:12:34: error: unresolved reference 'a'") is not None
    print(f"  {'✓' if ok4 else '✗'} kotlinc çıktısı ayrıştırılıyor")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] tip-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--taban", action="store_true")
    ap.add_argument("--kur", action="store_true")
    ap.add_argument("--dosya", nargs="*")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()
    if a.kur:
        print("bağımlılık kurulumu: scripts/ozel/yerel-kur.sh")
        return 0

    if a.dosya:
        hedef = [(PAKET / d if not d.startswith("/") else Path(d)) for d in a.dosya]
        # Var olmayan yol → sessiz "0 hata" olmasın, açık hata ver.
        yok = [str(x) for x in hedef if not x.exists()]
        if yok:
            print(f"[KIRMIZI] tip  dosya yok: {', '.join(yok)}")
            return 2
        hatalar, ms = derle([str(x) for x in hedef])
    else:
        hatalar, ms = derle(None)
    # [p23] Bellek yetersizse derle() None döner: "0 hata" DEME, "ölçülmedi" de.
    if hatalar is None:
        print("[UYARI ] tip  bellek yetersiz — ÖLÇÜLMEDİ (signal 9 yerine)")
        return 3
    dosyalar = sorted({h[0] for h in hatalar})

    if a.taban:
        TABAN.parent.mkdir(parents=True, exist_ok=True)
        TABAN.write_text(json.dumps(
            {"aciklama": "Bilinen denetlenemez dosyalar: eksik rclone/Gomobile/VAD/"
                         "mikepenz artefaktı veya Compose sürüm farkı (1.7.6 vs BOM 2025.09). "
                         "Taban BÜYÜMEMELİ; küçülmesi hedef.",
             "dosyalar": dosyalar, "ozet": hizli_ozet()}, ensure_ascii=False, indent=1),
            encoding="utf-8")
        print(f"[   OK  ] tip  taban yazıldı · {len(dosyalar)} dosya · {len(hatalar)} hata")
        return 0

    taban = set()
    if not a.dosya and TABAN.exists():
        kayit = json.loads(TABAN.read_text(encoding="utf-8"))
        if kayit.get("ozet") and kayit["ozet"] == hizli_ozet():
            print("[   OK  ] tip  .kt değişmedi (özet aynı) — 0 sn, denetim atlandı")
            return 0
    if TABAN.exists():
        taban = set(json.loads(TABAN.read_text(encoding="utf-8")).get("dosyalar", []))

    yeni = denetle(hatalar, taban)
    if a.dosya:
        for d, s, m in hatalar[:20]:
            print(f"   - {d}:{s} {m[:80]}")
        print(f"[{'KIRMIZI' if hatalar else '   OK  '}] tip  {len(hatalar)} hata · {ms // 1000} sn")
        return 1 if hatalar else 0

    if yeni:
        for d, s, m in yeni[:12]:
            print(f"   - {d}:{s} {m[:80]}")
    print(f"   taban {len(taban)} dosya · ölçülen {len(dosyalar)} · hata {len(hatalar)}"
          f" · YENİ {len(yeni)} · {ms // 1000} sn")
    _logla("olcum", f"tip denetimi {len(dosyalar)} dosya hata {len(hatalar)} · {ms // 1000} sn",
           "OK" if not yeni else "HATA", {"sn": ms // 1000, "hata": len(hatalar),
                                          "yeni": len(yeni)})
    print(f"[{'KIRMIZI' if yeni else '   OK  '}] tip  "
          f"{'taban dışı yeni hata var' if yeni else 'değişen kod tip-temiz'}")
    return 1 if yeni else 0


if __name__ == "__main__":
    sys.exit(main())

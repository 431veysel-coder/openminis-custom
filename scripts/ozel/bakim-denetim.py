#!/usr/bin/env python3
"""[2026-12-10 · p8] **bakim** — Bakım Yolu ölü satır taşımaz, kural tüketicisiz kalmaz.

## Neden (K5 + .22 sınıfı)

Bakım Yolu ekranı 6 satır çizer ve her satır **bir başka ekrana** gider. Bir
navigasyon hedefi yanlış yazılırsa satır çalışır ama **hiçbir yere gitmez** —
kullanıcı dokunur, hiçbir şey olmaz. Bu, derlemede yakalanmayan türdür
(`navigate("typo")` derler).

`PostRunCompact` ise kural sınıfı: yazılıp kimse çağırmazsa `.22` sınıfı olur
(üreten var, kullanan yok — bu depoda 5 kez yaşandı).

## Kural — dört denetim

1. Ekran ve giriş var mı (`MaintenancePathScreen`, `onMaintenancePathClick`).
2. **Her `Routes.X` navigasyon sabiti gerçekten tanımlı mı.** Tanımsız sabit
   derlemede de patlar ama mesaj uzak olur; burada tek satırda görünür.
3. `PostRunCompact` **çağrılıyor** mu (ChatViewModel'de).
4. Ayar varsayılanı **kapalı** mı (kullanıcı istemeden bilgi kaybı olmasın).

## Kullanım

    python3 scripts/ozel/bakim-denetim.py
    python3 scripts/ozel/bakim-denetim.py --kendini-sina
"""
import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
APP = ROOT / "src/android/app/src/main/java/com/openminis/app"
EKRAN = APP / "ui/settings/MaintenancePathScreen.kt"
AYARLAR = APP / "ui/settings/SettingsScreen.kt"
NAV = APP / "ui/navigation/AppNavigation.kt"
VM = APP / "ui/chat/ChatViewModel.kt"
PREFS = APP / "data/PostRunCompactPrefs.kt"

ROTA_KULLANIM = re.compile(r"navigate\((?:Routes\.)?([A-Z_][A-Z0-9_]+)\)")
ROTA_TANIM = re.compile(r"const val ([A-Z_][A-Z0-9_]+) =")


def kontrol(metinler=None):
    """→ (hatalar, bilgi). Sına için metinler dışarıdan verilebilir."""
    def y(p):
        if metinler is not None and p in metinler:
            return metinler[p]
        return p.read_text(encoding="utf-8", errors="ignore") if p.exists() else ""

    ekran, ayarlar, nav, vm, prefs = (y(EKRAN), y(AYARLAR), y(NAV), y(VM), y(PREFS))
    hatalar, bilgi = [], []

    # 1 — ekran + giriş
    if not ekran:
        hatalar.append("MaintenancePathScreen yok — bakım yolu ekranı silinmiş")
    if "onMaintenancePathClick" not in ayarlar:
        hatalar.append("Ayarlar'da bakım yolu girişi yok (onMaintenancePathClick)")
    if ekran and "onMaintenancePathClick" in ayarlar:
        bilgi.append("giriş: Ayarlar → Bakım yolu")

    # 2 — rota sabitleri
    tanimli = set(ROTA_TANIM.findall(nav))
    kullanilan = set(ROTA_KULLANIM.findall(nav))
    eksik = sorted(kullanilan - tanimli)
    bilgi.append(f"rota: {len(kullanilan)} kullanım · {len(tanimli)} tanım")
    for e in eksik[:4]:
        hatalar.append(f"TANIMSIZ rota: Routes.{e} — navigate derler, hiçbir yere gitmez")

    # 3 — PostRunCompact tüketicisi
    if "PostRunCompact.decide" not in vm:
        hatalar.append("PostRunCompact.decide çağrılmıyor (.22 sınıfı: kural var, tüketici yok)")
    else:
        bilgi.append("PostRunCompact.decide → ChatViewModel (koşu-sonu kenarı)")

    # 4 — varsayılan kapalı
    if prefs:
        if re.search(r"getBoolean\(KEY,\s*true\)", prefs):
            hatalar.append("PostRunCompactPrefs varsayılanı AÇIK — kullanıcı "
                           "istemeden bağlam kaybeder")
        else:
            bilgi.append("varsayılan: kapalı")
    else:
        hatalar.append("PostRunCompactPrefs yok — ayar kalıcı değil")
    return hatalar, bilgi


def sina():
    ok = True

    # 1 — tanımsız rota
    h, _ = kontrol({
        NAV: 'const val A = "a"\ncomposable { nav.navigate(Routes.BB) }',
        EKRAN: "x", AYARLAR: "onMaintenancePathClick", VM: "PostRunCompact.decide",
        PREFS: 'getBoolean(KEY, false)',
    })
    ok1 = any("TANIMSIZ" in x for x in h)
    print(f"  {'✓' if ok1 else '✗'} tanımsız rota → kırmızı")
    ok = ok and ok1

    # 2 — tüketicisiz kural
    h, _ = kontrol({
        NAV: 'const val A = "a"', EKRAN: "x", AYARLAR: "onMaintenancePathClick",
        VM: "// hiçbir çağrı", PREFS: 'getBoolean(KEY, false)',
    })
    ok2 = any(".22" in x for x in h)
    print(f"  {'✓' if ok2 else '✗'} tüketicisiz kural → kırmızı")
    ok = ok and ok2

    # 3 — varsayılan açık
    h, _ = kontrol({
        NAV: 'const val A = "a"', EKRAN: "x", AYARLAR: "onMaintenancePathClick",
        VM: "PostRunCompact.decide", PREFS: 'getBoolean(KEY, true)',
    })
    ok3 = any("varsayılanı AÇIK" in x for x in h)
    print(f"  {'✓' if ok3 else '✗'} varsayılan açık → kırmızı")
    ok = ok and ok3

    # 4 — temiz
    h, _ = kontrol({
        NAV: 'const val A = "a"\nnavigate(A)', EKRAN: "x",
        AYARLAR: "onMaintenancePathClick", VM: "PostRunCompact.decide",
        PREFS: 'getBoolean(KEY, false)',
    })
    ok4 = not h
    print(f"  {'✓' if ok4 else '✗'} yol kapalı uçlu değil → yeşil")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] bakim-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()
    h, b = kontrol()
    for x in b:
        print(f"   {x}")
    for x in h:
        print(f"   - {x}")
    print(f"[{'KIRMIZI' if h else '   OK  '}] bakim  {len(h)} sorun")
    return 1 if h else 0


if __name__ == "__main__":
    sys.exit(main())

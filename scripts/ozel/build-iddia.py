#!/usr/bin/env python3
"""build-iddia.py — BUILDING.md'deki sürüm tablosu gerçekten gerçek mi?

## Neden var (2026-12-12)
`belge-gecikme` BUILDING.md'yi "gecikmiş" işaretledi: anlattığı kaynaklar
(`build.gradle.kts`, `apk.yml`) ondan sonra 272 kez değişmişti. Elle baktım:
**içerik doğruydu** — JDK 17, compileSdk 36, targetSdk 35, minSdk 26,
Gradle 8.11.1, AGP 8.7.3, Kotlin 2.1.0.

Yani asıl eksik gecikme değil, **doğrulama**ydı. Elle yazılan belge iki yolla
dürüst kalır:
  1. **gecikme ölçümü** — kaynak değişti, belge değişmedi → uyar,
  2. **iddia kapısı** — belgenin saydığı değerler kaynaktan okunur → çelişki kırmızı.

Bu betik (2)'yi yapıyor: BUILDING.md tablosundaki sürüm iddialarını gradle
dosyalarından okunan değerlerle karşılaştırır.

## Kural
Bir belge "donmuş sayı" yazıyorsa o sayı **okunmalı**. Okunmuyorsa sayı yoktur;
en fazla bir temennidir.

Çıkış: 0 uyumlu · 1 çelişki · 2 kaynak okunamadı
"""
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
BUILDING = ROOT / "BUILDING.md"
GRADLE_APP = ROOT / "src/android/app/build.gradle.kts"
GRADLE_ROOT = ROOT / "src/android/build.gradle.kts"
WRAPPER = ROOT / "src/android/gradle/wrapper/gradle-wrapper.properties"


def oku(p: Path) -> str:
    try:
        return p.read_text(encoding="utf-8")
    except OSError:
        return ""


def gercek() -> dict[str, str]:
    """Kaynaktan okunan gerçek değerler."""
    app = oku(GRADLE_APP)
    kok = oku(GRADLE_ROOT)
    wrap = oku(WRAPPER)
    d: dict[str, str] = {}
    for anahtar, desen, metin in (
        ("compileSdk", r"compileSdk\s*=\s*(\d+)", app),
        ("targetSdk", r"targetSdk\s*=\s*(\d+)", app),
        ("minSdk", r"minSdk\s*=\s*(\d+)", app),
        ("JDK", r"JavaVersion\.VERSION_(\d+)", app),
        ("Kotlin", r'org\.jetbrains\.kotlin\.android"\)\s*version\s*"([^"]+)"', kok),
        ("AGP", r'com\.android\.application"\)\s*version\s*"([^"]+)"', kok),
        ("Gradle", r"gradle-([0-9.]+)-bin\.zip", wrap),
    ):
        m = re.search(desen, metin)
        if m:
            d[anahtar] = m.group(1)
    return d


def iddialar() -> dict[str, str]:
    """BUILDING.md'deki tablo satırlarından sürüm iddiaları."""
    metin = oku(BUILDING)
    d: dict[str, str] = {}
    # | JDK | **17** (...) |
    m = re.search(r"\|\s*JDK\s*\|\s*\**(\d+)\**", metin)
    if m:
        d["JDK"] = m.group(1)
    m = re.search(r"compileSdk\s*(\d+).*?targetSdk\s*(\d+).*?minSdk\s*(\d+)", metin, re.S)
    if m:
        d["compileSdk"], d["targetSdk"], d["minSdk"] = m.group(1), m.group(2), m.group(3)
    m = re.search(r"Gradle\s*([0-9.]+),\s*AGP\s*([0-9.]+),\s*Kotlin\s*([0-9.]+)", metin)
    if m:
        d["Gradle"], d["AGP"], d["Kotlin"] = m.group(1), m.group(2), m.group(3)
    return d


def denetle() -> int:
    if not BUILDING.exists():
        print("build-iddia: BUILDING.md yok", file=sys.stderr)
        return 2
    g = gercek()
    i = iddialar()
    if not i:
        print("build-iddia: BUILDING.md'de sürüm iddiası bulunamadı (KÖR)", file=sys.stderr)
        return 2
    if len(g) < 4:
        print("build-iddia: kaynak değerleri okunamadı (KÖR): %s" % sorted(g), file=sys.stderr)
        return 2

    hata = 0
    for anahtar, iddia in sorted(i.items()):
        gercek_deger = g.get(anahtar)
        if gercek_deger is None:
            print("UYARI %s: iddia var, kaynakta karşılığı yok" % anahtar)
            continue
        if gercek_deger != iddia:
            hata = 1
            print("KIRMIZI %s: BUILDING.md `%s` diyor, kaynak `%s`"
                  % (anahtar, iddia, gercek_deger))

    print("build-iddia: %d iddia, %d kaynak değeri, %s"
          % (len(i), len(g), "çelişki var" if hata else "uyumlu"))
    return hata


def kendini_sina() -> int:
    import tempfile
    gecen = toplam = 0
    ornek_belge = """
| JDK | **17** (`sourceCompatibility` are 17) |
| Android SDK | **compileSdk 36**, targetSdk 35, **minSdk 26** |
Gradle itself comes from the wrapper (Gradle 8.11.1, AGP 8.7.3, Kotlin 2.1.0)
"""
    ornek_app = 'compileSdk = 36\n minSdk = 26\n targetSdk = 35\n JavaVersion.VERSION_17'
    ornek_kok = 'id("com.android.application") version "8.7.3"\n id("org.jetbrains.kotlin.android") version "2.1.0"'
    ornek_wrap = "distributionUrl=https\\://services.gradle.org/distributions/gradle-8.11.1-bin.zip"

    with tempfile.TemporaryDirectory() as td:
        kok = Path(td)
        (kok / "src/android/app").mkdir(parents=True)
        (kok / "src/android/gradle/wrapper").mkdir(parents=True)
        (kok / "BUILDING.md").write_text(ornek_belge, encoding="utf-8")
        (kok / "src/android/app/build.gradle.kts").write_text(ornek_app, encoding="utf-8")
        (kok / "src/android/build.gradle.kts").write_text(ornek_kok, encoding="utf-8")
        (kok / "src/android/gradle/wrapper/gradle-wrapper.properties").write_text(ornek_wrap, encoding="utf-8")

        eski = {k: globals()[k] for k in ("ROOT", "BUILDING", "GRADLE_APP", "GRADLE_ROOT", "WRAPPER")}
        try:
            globals()["ROOT"] = kok
            globals()["BUILDING"] = kok / "BUILDING.md"
            globals()["GRADLE_APP"] = kok / "src/android/app/build.gradle.kts"
            globals()["GRADLE_ROOT"] = kok / "src/android/build.gradle.kts"
            globals()["WRAPPER"] = kok / "src/android/gradle/wrapper/gradle-wrapper.properties"

            toplam += 1
            gecen += int(denetle() == 0)          # uyumlu belge yeşil
            # belge yanlış sürüm yazarsa kırmızı
            (kok / "BUILDING.md").write_text(
                ornek_belge.replace("Kotlin 2.1.0", "Kotlin 2.0.0"), encoding="utf-8")
            toplam += 1
            gecen += int(denetle() == 1)
            # minSdk yanlış
            (kok / "BUILDING.md").write_text(
                ornek_belge.replace("minSdk 26", "minSdk 24"), encoding="utf-8")
            toplam += 1
            gecen += int(denetle() == 1)
        finally:
            for k, v in eski.items():
                globals()[k] = v
    print("kendini-sina: %d/%d geçti" % (gecen, toplam))
    return 0 if gecen == toplam else 1


def main(argv: list[str]) -> int:
    if "--kendini-sina" in argv:
        return kendini_sina()
    return denetle()


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

#!/usr/bin/env python3
"""bagimlilik-kaymasi.py — sürümler sabit mi, iki modülde çakışıyor mu?

## Neden var (2026-12-12)
Anayasa belgesindeki "Teknoloji İzleme Uzmanı" rolü gerçek bir boşluğu işaret
ediyordu: hiçbir adım bağımlılık sürümlerini **okumuyordu**.

Üç ayrı sessiz arıza sınıfı:
 1. **Çakışma** — aynı `grup:ad` iki farklı sürümle geçerse Gradle birini seçer
    ve hangisini seçtiğini kimse bilmez.
 2. **Dinamik sürüm** (`+`, `latest.release`, `[1.0,)`) — aynı commit iki farklı
    gün derlendiğinde farklı ikili üretir; hata tekrar üretilemez.
 3. **Sabitlenmemiş** — BOM/`libs.` kataloğundan gelir; kırmızı değil ama
    listelenir, çünkü sürüm başka bir dosyada yaşıyor.

## Ölçüm (2026-12-12, ilk koşu)
50 beyan · 48 eşsiz koordinat · **0 çakışma · 0 dinamik** · 7 sabitlenmemiş
(6'sı Compose BOM, 1'i `rclone.aar` adlandırılmış argümanla).

Çıkış: 0 temiz · 1 ihlal · 2 okunamadı
"""
import os
import re
import sys

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
GRADLE = [
    "src/android/app/build.gradle.kts",
    "src/android/build.gradle.kts",
]
ASGARI_BEYAN = 10

# implementation("g:a:v") · ksp("g:a:v") · api(group="g", name="a", version="v")
BILDIRIM = re.compile(
    r'\b(implementation|api|ksp|kapt|debugImplementation|releaseImplementation'
    r'|testImplementation|androidTestImplementation)\s*\(\s*"([^"]+)"')
ADLI = re.compile(
    # `group` BOŞ olabilir (`implementation(group = "", name = "rclone", ext = "aar")`)
    # — gerçek dosyada tam olarak öyle ve ilk hâlde bu beyan kaçıyordu.
    r'\b(implementation|api|ksp|kapt)\s*\(\s*group\s*=\s*"([^"]*)"\s*,\s*'
    r'name\s*=\s*"([^"]+)"(?:\s*,\s*version\s*=\s*"([^"]+)")?')
DINAMIK = re.compile(r'(\+$|^\+|latest\.release|latest\.integration|^\s*[\[\(])')


def oku(yol):
    try:
        with open(yol, encoding="utf-8") as f:
            return f.read()
    except OSError:
        return ""


def beyanlar(metin):
    """(grup, ad, sürüm|None, ham) listesi. Sürüm None = sabitlenmemiş."""
    sonuc = []
    for m in BILDIRIM.finditer(metin):
        koord = m.group(2)
        # Adlandırılmış argüman biçimi burada yakalanmaz; aşağıda AYRI okunur.
        parca = koord.split(":")
        if len(parca) == 3:
            sonuc.append((parca[0], parca[1], parca[2], koord))
        else:
            # Üç parçadan az: katalog/BOM referansı (`libs.x`) ya da yalın modül
            # adı (`"androidx.compose.material3"`). Sürüm başka dosyada yaşıyor.
            sonuc.append((parca[0], parca[1] if len(parca) > 1 else "", None, koord))
    for m in ADLI.finditer(metin):
        sonuc.append((m.group(2), m.group(3), m.group(4), "%s:%s" % (m.group(2), m.group(3))))
    return sonuc


def denetle():
    metinler = [(y, oku(os.path.join(ROOT, y))) for y in GRADLE]
    metinler = [(y, m) for y, m in metinler if m]
    if not metinler:
        print("bagimlilik-kaymasi: gradle dosyası okunamadı (KÖR)", file=sys.stderr)
        return 2

    hepsi = []
    for yol, metin in metinler:
        for g, a, v, ham in beyanlar(metin):
            hepsi.append((g, a, v, ham, yol))

    if len(hepsi) < ASGARI_BEYAN:
        print("bagimlilik-kaymasi: KÖR — %d beyan bulundu (asgari %d)."
              % (len(hepsi), ASGARI_BEYAN), file=sys.stderr)
        return 2

    # 1) çakışma: aynı grup:ad, farklı sürümler
    surumler = {}
    for g, a, v, _, _ in hepsi:
        if v:
            surumler.setdefault("%s:%s" % (g, a), set()).add(v)
    cakisan = {k: sorted(v) for k, v in surumler.items() if len(v) > 1}

    # 2) dinamik sürüm
    dinamik = sorted({ham for _, _, v, ham, _ in hepsi if v and DINAMIK.search(v)})

    # 3) sabitlenmemiş
    sabitsiz = sorted({ham for _, _, v, ham, _ in hepsi if not v})

    essiz = len({"%s:%s" % (g, a) for g, a, _, _, _ in hepsi})
    print("bagimlilik-kaymasi: %d beyan · %d eşsiz koordinat · %d çakışma · %d dinamik · %d sabitlenmemiş"
          % (len(hepsi), essiz, len(cakisan), len(dinamik), len(sabitsiz)))

    hata = 0
    if cakisan:
        hata = 1
        print("KIRMIZI çakışma — aynı bağımlılık iki sürümle:")
        for k, v in sorted(cakisan.items()):
            print("  · %s: %s" % (k, ", ".join(v)))
    if dinamik:
        hata = 1
        print("KIRMIZI dinamik sürüm — derleme tekrar üretilemez:")
        for h in dinamik:
            print("  · %s" % h)
    if sabitsiz:
        print("bilgi — sürümü başka yerde (BOM/katalog):")
        for h in sabitsiz:
            print("  · %s" % h)

    if not hata:
        print("bagimlilik-kaymasi: temiz")
    return hata


def kendini_sina():
    gecen = toplam = 0
    temiz = 'implementation("androidx.core:core-ktx:1.13.1")'
    toplam += 1
    gecen += int(beyanlar(temiz) == [("androidx.core", "core-ktx", "1.13.1", "androidx.core:core-ktx:1.13.1")])

    toplam += 1
    gecen += int(bool(DINAMIK.search("1.0+")) and bool(DINAMIK.search("[1.0,2.0)"))
            and not DINAMIK.search("1.13.1"))

    toplam += 1
    # Gerçek dosyadaki biçim: group BOŞ, version yok (BOM'dan).
    adli = 'implementation(group = "", name = "rclone", ext = "aar")'
    b = beyanlar(adli)
    gecen += int(any(a == "rclone" and v is None for _, a, v, _ in b))

    toplam += 1
    catalogsuz = 'implementation("androidx.compose.material3")'
    gecen += int(any(x[2] is None for x in beyanlar(catalogsuz)))

    print("kendini-sina: %d/%d geçti" % (gecen, toplam))
    return 0 if gecen == toplam else 1


def main(argv):
    if "--kendini-sina" in argv:
        return kendini_sina()
    return denetle()


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

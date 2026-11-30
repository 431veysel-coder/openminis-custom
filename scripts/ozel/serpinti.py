#!/usr/bin/env python3
"""serpinti.py — ajan serpintisi (agent distraction) tarayıcısı.

Neden var: Google'ın "Agent Distraction" (2026-11-06) yazısı, kod içinde kalan
eski TODO/FIXME izlerinin, kodu okuyan ajana "beni yap" diye göründüğünü ölçtü.
Bizim karşılığı: ajana konuşan her yorum bir iddiadır. İddianın kaydı varsa
(K/H/#) ölçülebilir; yoksa "sahipsiz"dir.

Kovalar:
  ÖLÜ      bir kayda (H-xxx) bağlı ama kayıt kapanmış/düzeltilmiş
  SAHİPSİZ hiçbir kayda bağlı değil (ajan nereye gideceğini bilemez)
  DIŞ      #123 gibi çevrimdışı çözülemeyen referans (karantina)
  AÇIK     geçerli kayda bağlı, yapılacak iş

Ayrıca "hayalet iddia": yorumda "TODO ... hâlâ var" denip o işin artık
bulunmadığı durum (eski yorum, yeni gerçek).

Çıkış kodu: 0 temiz · 1 ÖLÜ/SAHİPSİZ var · 2 kullanım hatası.
Kendini sına: python3 serpinti.py --kendini-sina
"""
import argparse
import os
import re
import sys

ATLA_DIZIN = (
    "/.git/", "/build/", "/deps/", "/Vendor/", "/vendor/", "/assets/",
    "/cppjieba/", "/katex/", "/node_modules/", "/.gradle/", "/arsiv/",
)
ATLA_UZANTI = (".ttf", ".otf", ".woff", ".woff2", ".png", ".jpg", ".jpeg",
               ".gif", ".webp", ".zip", ".jar", ".apk", ".so", ".a")
KOD_UZANTI = (".kt", ".kts", ".java", ".py", ".swift", ".c", ".h", ".cpp",
              ".hpp", ".js", ".ts", ".sh", ".gradle", ".xml", ".yml", ".yaml")

ETIKET = re.compile(r"\b(TODO|FIXME|HACK|XXX)\b")
KAYIT_H = re.compile(r"\bH-\d{3}\b")
KAYIT_K = re.compile(r"\bK-\d{3}\b")
DIS_REF = re.compile(r"(?<![\w/])#(\d{2,5})\b")
HAYALET = re.compile(
    r"\b(TODO|FIXME)\b[^\n]{0,60}\b(hâlâ|hala|hâlen|still|remains?)\b", re.I)


def yorum_mu(satir, etiket_pos):
    """Etiket bir yorumun içinde mi, yoksa dizge/anahtar sözcük mü?"""
    once = satir[:etiket_pos]
    if once.count('"') % 2 == 1:
        return False  # açık tırnak: etiket bir dizgenin içinde
    for isaret in ("//", "#", "/*", "*", "--"):
        i = once.find(isaret)
        if i != -1:
            return '"' not in once[i:]
    return False


def oku_defterler(kok):
    """H ve K kayıtlarını durumlarıyla oku."""
    h, k = {}, {}
    p = os.path.join(kok, "docs/ozel/HATA-DEFTERI.md")
    if os.path.exists(p):
        metin = open(p, encoding="utf-8", errors="ignore").read()
        for blok in re.split(r"(?m)^## ", metin)[1:]:
            blok = blok.strip()
            m = KAYIT_H.match(blok)
            if not m:
                continue
            kim = m.group(0)
            kucuk = blok.lower()
            kapisiz = "kapsiz" in kucuk or "kapsız" in kucuk
            # Bu depoda "kapandı"nın kanıtı Kapı satırıdır: kapı dosyası varsa
            # kayıt gerçekten kapanmıştır (düzeltme + otomatik kontrol).
            kapi_var = False
            for yol in re.findall(r"`([^`]+)`", blok):
                if "/" in yol or yol.endswith((".py", ".kt", ".yml", ".yaml")):
                    if os.path.exists(os.path.join(kok, yol)):
                        kapi_var = True
                        break
            h[kim] = {"kapanmis": kapi_var and not kapisiz, "kapsiz": kapisiz,
                      "baslik": blok.split("\n", 1)[0][:70]}
    p = os.path.join(kok, "docs/ozel/KARAR-DEFTERI.md")
    if os.path.exists(p):
        metin = open(p, encoding="utf-8", errors="ignore").read()
        for blok in re.split(r"(?m)^## ", metin)[1:]:
            blok = blok.strip()
            m = KAYIT_K.match(blok)
            if m:
                k[m.group(0)] = {"baslik": blok.split("\n", 1)[0][:70]}
    return h, k


def tara(kok, defterler):
    h_defter, k_defter = defterler
    bulgular = []
    for dizin, altlar, dosyalar in os.walk(kok):
        d = dizin + "/"
        if any(x in d for x in ATLA_DIZIN):
            altlar[:] = []
            continue
        for ad in dosyalar:
            if ad.endswith(ATLA_UZANTI) or not ad.endswith(KOD_UZANTI):
                continue
            yol = os.path.join(dizin, ad)
            goreli = os.path.relpath(yol, kok)
            try:
                satirlar = open(yol, encoding="utf-8", errors="ignore").read().split("\n")
            except OSError:
                continue
            for no, satir in enumerate(satirlar, 1):
                m = ETIKET.search(satir)
                if not m or not yorum_mu(satir, m.start()):
                    continue
                h = KAYIT_H.search(satir)
                k = KAYIT_K.search(satir)
                dis = DIS_REF.search(satir)
                if h:
                    kayit = h.group(0)
                    bilgi = h_defter.get(kayit)
                    if bilgi is None:
                        kova, neden = "SAHİPSİZ", "%s defterde yok" % kayit
                    elif bilgi["kapanmis"]:
                        kova = "ÖLÜ"
                        neden = ("%s kapanmış (KAPSIZ)" % kayit if bilgi["kapsiz"]
                                 else "%s kapanmış" % kayit)
                    else:
                        kova, neden = "AÇIK", "%s açık" % kayit
                elif k:
                    kayit = k.group(0)
                    kova = "AÇIK" if kayit in k_defter else "SAHİPSİZ"
                    neden = ("%s karar kaydı var" % kayit if kova == "AÇIK"
                             else "%s defterde yok" % kayit)
                elif dis:
                    kova, neden = "DIŞ", "#%s çevrimdışı çözülemez" % dis.group(1)
                else:
                    kova, neden = "SAHİPSİZ", "kayıt yok"
                bulgular.append({
                    "kova": kova, "yol": goreli, "satir": no, "neden": neden,
                    "metin": satir.strip()[:120],
                    "hayalet": bool(HAYALET.search(satir)),
                })
    return bulgular


def rapor(bulgular):
    sira = {"ÖLÜ": 0, "SAHİPSİZ": 1, "DIŞ": 2, "AÇIK": 3}
    bulgular = sorted(bulgular, key=lambda b: (sira[b["kova"]], b["yol"], b["satir"]))
    sayac = {}
    for b in bulgular:
        sayac[b["kova"]] = sayac.get(b["kova"], 0) + 1
    print("AJAN SERPİNTİSİ — %d yorum izi" % len(bulgular))
    print("  " + " · ".join("%s %d" % (k, sayac.get(k, 0))
                            for k in ("ÖLÜ", "SAHİPSİZ", "DIŞ", "AÇIK")))
    print()
    for b in bulgular:
        im = " !HAYALET" if b["hayalet"] else ""
        print("[%s]%s %s:%d — %s" % (b["kova"], im, b["yol"], b["satir"], b["neden"]))
        print("        %s" % b["metin"])
    return bulgular


def kendini_sina():
    import tempfile
    kok = tempfile.mkdtemp()
    os.makedirs(os.path.join(kok, "docs/ozel"))
    open(os.path.join(kok, "docs/ozel/HATA-DEFTERI.md"), "w").write(
        "## H-001 · kapali olan\n- **Kapı:** `scripts/a.py`\n\n"
        "## H-002 · acik olan\n- **Belirti:** suruyor\n")
    open(os.path.join(kok, "docs/ozel/KARAR-DEFTERI.md"), "w").write(
        "## K-001 · bir karar\n")
    os.makedirs(os.path.join(kok, "scripts"))
    open(os.path.join(kok, "scripts/a.py"), "w").write("# kapi\n")
    os.makedirs(os.path.join(kok, "src"))
    open(os.path.join(kok, "src/a.kt"), "w").write(
        "// TODO H-001 temizle\n"
        "// TODO H-002 devam\n"
        "// TODO K-001 bak\n"
        "// TODO sahipsiz is\n"
        "// FIXME #123 dis\n"
        'val s = "TODO dizge icinde"\n'
        "// TODO H-009 yok\n"
        "// TODO hala burada mi?\n")
    b = tara(kok, oku_defterler(kok))
    kova = sorted(x["kova"] for x in b)
    beklenen = sorted(["ÖLÜ", "AÇIK", "AÇIK", "SAHİPSİZ", "DIŞ", "SAHİPSİZ", "SAHİPSİZ"])
    hayalet = sum(1 for x in b if x["hayalet"])
    ok = (kova == beklenen and hayalet == 1)
    print("kendini sina: %s (%d bulgu, %d hayalet)"
          % ("GEÇTİ" if ok else "KALDI", len(b), hayalet))
    if not ok:
        print("  gelen   :", [x["kova"] for x in b])
        print("  beklenen:", beklenen)
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--kok", default=".")
    ap.add_argument("--kendini-sina", action="store_true")
    ap.add_argument("--md", help="markdown rapor dosyası")
    a = ap.parse_args()
    if a.kendini_sina:
        return kendini_sina()
    kok = os.path.abspath(a.kok)
    bulgular = rapor(tara(kok, oku_defterler(kok)))
    if a.md:
        with open(a.md, "w", encoding="utf-8") as f:
            f.write("# Ajan serpintisi\n\n")
            for b in bulgular:
                f.write("- **%s** `%s:%d` — %s\n  - `%s`\n"
                        % (b["kova"], b["yol"], b["satir"], b["neden"], b["metin"]))
    return 1 if any(b["kova"] in ("ÖLÜ", "SAHİPSİZ") for b in bulgular) else 0


if __name__ == "__main__":
    sys.exit(main())

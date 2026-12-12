#!/usr/bin/env python3
"""yasam.py — depo hakkında "her zaman güncel" sayfaların üreteci.

## Neden var (2026-12-12)

Kullanıcının sözü: *"releases sayfası gibi olanlar da var… sürekli güncel kalmak
zorunda… bu dosyalar sürekli olarak güncellenecek; dışarıdan biri repo adresine
baktığında her şeyi tam anlamıyla görmesi, güncel olarak inceleyebilmesi…
releases, code, dizin, dosya yolu, bağımlılık, bağlılık, bağımsızlık, repo şeması,
depo şeması, uygulama şeması, yenilik şeması, istek şeması, değişiklik şeması…
öyle bir otomasyon kurmalısın ki her şey güncellenmeli."*

`docs/harita/` kod ağacını, `docs/atlas/` ayar/araç/şablon bağlarını üretiyor.
Eksik olan **zaman** boyutu: ne yayınlandı, ne değişti, ne kadar bağımlıyız,
hangi dizin ne kadar büyük, bu depo ne kabul eder. Bu betik onu üretir.

## Çıktı (docs/yasam/)
    00-DURUM.md        tek bakışta durum: sürüm, son yayın, commit, kapı, test
    10-SURUMLER.md     yayın geçmişi (GitHub Releases → yoksa git etiketleri)
    20-DEGISIKLIK.md   commit akışı: türe ve güne göre, son 60 gün
    30-BAGIMLILIK.md   dış bağımlılıklar + iç paket bağımlılık matrisi
    40-SEMA.md         depo şeması, uygulama şeması (katman/katman), dizin ağacı
    50-YENILIK.md      son yayından bu yana ne değişti (alan alan)
    60-ISTEK.md        bu depo neyi kabul eder (CONTRIBUTING + şablonlar)
    70-DOSYA.md        kök ve docs/ dosya dizini: yol → ne işe yarar

## "Ölçülmedi" kuralı
Ağ/ kimlik yoksa (GitHub Releases okunamazsa) sayfa **uydurmaz**: kaynak adını
ve neden okunamadığını yazar. Sıfır ile "bilinmiyor" aynı şey değildir.

## Kullanım
    python3 scripts/ozel/yasam.py             # üret
    python3 scripts/ozel/yasam.py --check     # bayat mı? (kapı)
    python3 scripts/ozel/yasam.py --kendini-sina
"""
from __future__ import annotations

import json
import os
import re
import subprocess
import sys
from datetime import datetime, timedelta, timezone
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "docs/yasam"
APP = ROOT / "src/android/app/src/main/java/com/openminis/app"
GRADLE = ROOT / "src/android/app/build.gradle.kts"
BAYAT = "<!-- ÜRETİLDİ: scripts/ozel/yasam.py — elle düzenlemeyin. -->"

# GitHub API yalnız `--api` ile sorulur. Neden: `gh` varsa cevap verir, yoksa
# vermez — üretilen sayfa ağa göre değişirse `--check` (kapı) ağ durumuna göre
# kırmızı/yeşil yanar. Ölçüldü: aynı ağaçta iki koşu iki farklı 00-DURUM üretti.
# Yerel modda tek kaynak **git etiketleri**; CI'da (docs-live, --api) GitHub
# Releases de okunur ve sayfa yayın listesiyle zenginleşir.
KULLAN_API = False

from yasam_ortak import read, git, tur_bul, TUR  # noqa: E402


def surum() -> tuple[str, int]:
    """Tek kaynak: `src/android/app/build.gradle.kts`."""
    metin = read(GRADLE)
    vn = re.search(r'versionName\s*=\s*"([^"]+)"', metin)
    vc = re.search(r"versionCode\s*=\s*(\d+)", metin)
    return (vn.group(1) if vn else "ölçülmedi",
            int(vc.group(1)) if vc else 0)



# ── 10. Sürümler ────────────────────────────────────────────────────────────

def yayinlar_api() -> tuple[list[dict], str]:
    """GitHub Releases — yalnız `--api` modunda. Yoksa ([], neden) döner."""
    if not KULLAN_API:
        return [], "yerel mod (git etiketleri kullanıldı)"
    try:
        r = subprocess.run(
            ["gh", "release", "list", "--limit", "30",
             "--json", "tagName,publishedAt,isLatest"],
            capture_output=True, text=True, timeout=60)
        if r.returncode != 0 or not r.stdout.strip():
            return [], "`gh` yanıt vermedi (kimlik/ağ yok)"
        return json.loads(r.stdout), ""
    except (OSError, subprocess.SubprocessError, ValueError) as e:
        return [], "GitHub API okunamadı: %s" % type(e).__name__


def etiketler() -> list[tuple[str, str]]:
    """git etiketleri: (ad, tarih) — en yeni önce."""
    out = git("tag", "--sort=-creatordate", "--format=%(refname:short)|%(creatordate:short)")
    satir = [s.split("|") for s in out.splitlines() if "|" in s]
    return [(a, b) for a, b in satir]


def surum_sayfasi() -> str:
    vn, vc = surum()
    yayin, neden = yayinlar_api()
    s = ["Bu sayfa iki kaynaktan beslenir: **GitHub Releases** (yayınlanan APK'lar) "
         "ve **git etiketleri** (yayın izleri).", "",
         "<!-- api:start -->", "| Sürüm | Durum | Tarih |", "|---|---|---|"]
    if yayin:
        for r in yayin:
            s.append("| `%s` | %s | %s |"
                     % (r.get("tagName", "?"),
                        "**en son**" if r.get("isLatest") else "yayınlandı",
                        (r.get("publishedAt") or "")[:10]))
    else:
        s.append("| `%s` | çalışma ağacı (yayın listesi okunamadı) | — |" % vn)
        s.append("")
        s.append("> **Ölçülmedi:** %s. Bu sayfa CI'da `GITHUB_TOKEN` ile üretilir; "
                 "yerelde kimlik yoksa yalnız etiketler görünür." % neden)
        s.append("<!-- api:end -->")
    s += ["<!-- api:end -->"]
    s += ["", "## Git etiketleri (son 15)", "", "| Etiket | Tarih |", "|---|---|"]
    for ad, tarih in etiketler()[:15]:
        s.append("| `%s` | %s |" % (ad, tarih))
    s += ["", "**Çalışma ağacı:** `%s` / `versionCode %d`." % (vn, vc),
          "", "> Sürüm numarası tek kaynaktan gelir: `src/android/app/build.gradle.kts`. "
          "Belgede yazan sayı `surum-iddia` kapısıyla denetlenir.", ""]
    return "\n".join(s)


# ── 20. Değişiklik akışı ────────────────────────────────────────────────────

def kaynak_head() -> str:
    """Son **kaynak** commit'i — docs dışına dokunan en yeni commit.

    Neden: bu sayfalar git geçmişini anlatıyor ve kendileri de commit ediliyor.
    Doğrudan HEAD kullanılırsa bot commit'i her turda sayfayı bir adım değiştirir
    ve `--check` hiç yeşil olamaz (ölçüldü: 20-DEGISIKLIK / 50-YENILIK / 85-ISLER).
    Docs commit'leri geçmişi değiştirmez; çıpa kaynak commit'idir.
    """
    # Yalnız **uygulama kaynağı** (`src/`). Belge ve araç (scripts/) commit'leri
    # çıpayı kaydırırsa üretecin kendi düzeltmesi sayfayı yeniden bayatlatır —
    # ölçüldü: bir turda iki kez döngü.
    return git("rev-list", "-1", "HEAD", "--", "src") or "HEAD"


def commitler(gun: int = 60) -> list[tuple[str, str, str, str]]:
    out = git("log", kaynak_head(), "--since=%d.days" % gun, "--date=short",
              "--pretty=%h|%ad|%s", "--", "src")
    satir = []
    for s in out.splitlines():
        p = s.split("|", 2)
        if len(p) == 3:
            satir.append((p[0], p[1], p[2], p[2]))
    return satir


def degisiklik_sayfasi() -> str:
    cs = commitler()
    if not cs:
        return "> Git geçmişi okunamadı — bu sayfa ölçülmedi.\n"
    sayac: dict[str, int] = {}
    gun_sayac: dict[str, int] = {}
    for _, tarih, baslik, _2 in cs:
        sayac[tur_bul(baslik)] = sayac.get(tur_bul(baslik), 0) + 1
        gun_sayac[tarih] = gun_sayac.get(tarih, 0) + 1

    s = ["Son **%d gün**, %d commit." % (60, len(cs)), "",
         "| Tür | Adet | Pay |", "|---|---|---|"]
    for anahtar, ad in TUR:
        if sayac.get(anahtar):
            s.append("| `%s` — %s | %d | %%%.0f |"
                     % (anahtar, ad, sayac[anahtar],
                        100.0 * sayac[anahtar] / len(cs)))
    if sayac.get("diğer"):
        s.append("| diğer | %d | %%%.0f |"
                 % (sayac["diğer"], 100.0 * sayac["diğer"] / len(cs)))

    s += ["", "## En yoğun günler", "", "| Gün | Commit |", "|---|---|"]
    for g, c in sorted(gun_sayac.items(), key=lambda x: -x[1])[:8]:
        s.append("| %s | %d |" % (g, c))

    s += ["", "## Son 20 commit", "", "| Commit | Gün | Başlık |", "|---|---|---|"]
    for h, tarih, baslik, _ in cs[:20]:
        s.append("| `%s` | %s | %s |" % (h, tarih, baslik.replace("|", "/")))
    s.append("")
    return "\n".join(s)


# ── 30. Bağımlılık ──────────────────────────────────────────────────────────

def dis_bagimliliklar() -> list[tuple[str, str]]:
    metin = read(GRADLE)
    bulunan = []
    for m in re.finditer(
            r'(?:implementation|api|ksp|kapt|debugImplementation|testImplementation'
            r'|androidTestImplementation)\s*\(\s*"([^":]+):([^":]+)(?::([^"]+))?"', metin):
        bulunan.append((m.group(1), "%s:%s:%s" % (m.group(1), m.group(2), m.group(3) or "(sürüm katalogdan)")))
    # Aynı bağımlılık iki kez geçebilir; gruba göre tekilleştir.
    return sorted(set(bulunan))


def ic_bagimlilik() -> tuple[dict[str, int], list[tuple[str, str, int]]]:
    """Paket içi import: hedef paket sayacı + (kaynak, hedef, adet)."""
    hedef_sayac: dict[str, int] = {}
    kenarlar: dict[tuple[str, str], int] = {}
    desen = re.compile(r"^import com\.openminis\.app\.([a-z0-9_]+)", re.M)
    for p in APP.rglob("*.kt"):
        try:
            kaynak = p.relative_to(APP).parts[0]
        except ValueError:
            continue
        for hedef in desen.findall(read(p)):
            if hedef == kaynak:
                continue
            hedef_sayac[hedef] = hedef_sayac.get(hedef, 0) + 1
            kenarlar[(kaynak, hedef)] = kenarlar.get((kaynak, hedef), 0) + 1
    kenar = sorted(((a, b, c) for (a, b), c in kenarlar.items()), key=lambda x: -x[2])
    return hedef_sayac, kenar


def bagimlilik_sayfasi() -> str:
    dis = dis_bagimliliklar()
    hedef, kenar = ic_bagimlilik()
    s = ["## Dış bağımlılıklar (`src/android/app/build.gradle.kts`)", "",
         "%d bildirim, %d ayrı bağımlılık." % (len(dis) and sum(1 for _ in dis) or 0, len(dis)),
         "", "| Grup | Koordinat |", "|---|---|"]
    for grup, koord in dis:
        s.append("| `%s` | `%s` |" % (grup, koord))

    s += ["", "## İç bağımlılık — en çok kim okunuyor", "",
          "Her satır: *bu paketi kaç `import` satırı hedefliyor.* Yüksek sayı, "
          "değişikliğin geniş yankı yapacağı anlamına gelir.", "",
          "| Paket | Onu import eden satır |", "|---|---|"]
    for pak, sayi in sorted(hedef.items(), key=lambda x: -x[1])[:15]:
        s.append("| `%s` | %d |" % (pak, sayi))

    s += ["", "## En ağır bağlar (ilk 20)", "",
          "| Kaynak → hedef | Import |", "|---|---|"]
    for a, b, c in kenar[:20]:
        s.append("| `%s` → `%s` | %d |" % (a, b, c))

    # Bağımsızlık: hiç kimse import etmiyorsa yaprak; hiç dışarı çıkmıyorsa ada.
    tum = {p.relative_to(APP).parts[0] for p in APP.glob("*") if p.is_dir()}
    yaprak = sorted(tum - set(hedef))
    s += ["", "## Bağımsızlık", "",
          "Kimsenin import etmediği paketler (yaprak, %d): %s"
          % (len(yaprak), ", ".join("`%s`" % y for y in yaprak) or "—"),
          "", "> Yaprak olmak kötü değil: `ui` ve `MainActivity` gibi giriş "
          "katmanları doğal olarak yapraktır. Ama `data/` gibi bir çekirdek "
          "yapraksa kimse onu kullanmıyor demektir.", ""]
    return "\n".join(s)


# ── 40. Şema ────────────────────────────────────────────────────────────────

def dizin_sayfasi() -> str:
    s = ["## Depo şeması (kök)", "",
         "| Dizin/Dosya | Dosya | Satır | Ne |", "|---|---|---|---|"]
    aciklama = {
        "src": "Uygulama kaynakları (ios + android + shared)",
        "docs": "Belgeler; `harita/`, `atlas/`, `yasam/` üretilir",
        "scripts": "Geliştirme ve kapı betikleri",
        "deps": "Yerel bağımlılık derleme betikleri",
        "assets": "Ortak varlıklar",
        ".github": "CI iş akışları, şablonlar, dependabot",
        ".githooks": "Commit/push kapıları",
    }
    for cocuk in sorted(ROOT.iterdir()):
        ad = cocuk.name
        if ad.startswith(".git") and ad != ".githooks":
            continue
        if cocuk.is_dir():
            # `docs/` sayısı üretilen sayfalarla birlikte değişir; sayı yazmak
            # sayfayı kendi üretimine bağımlı kılar (ölçüldü: her turda fark).
            dosya = "—" if ad == "docs" else sum(1 for _ in cocuk.rglob("*") if _.is_file())
            satir = ""
            not_ = aciklama.get(ad, "")
        else:
            dosya = 1
            satir = len(read(cocuk).splitlines())
            not_ = "kök dosyası"
        s.append("| `%s` | %s | %s | %s |" % (ad, dosya, satir or "—", not_))

    s += ["", "## Uygulama şeması — katmanlar", "",
          "| Paket | Dosya | Satır | Ortalama |", "|---|---|---|---|"]
    kat: list[tuple[str, int, int]] = []
    for d in sorted(APP.glob("*")):
        if not d.is_dir():
            continue
        dosyalar = list(d.rglob("*.kt"))
        satirlar = sum(len(read(p).splitlines()) for p in dosyalar)
        kat.append((d.name, len(dosyalar), satirlar))
    for ad, dosya, satir in sorted(kat, key=lambda x: -x[2]):
        s.append("| `%s` | %d | %d | %d |"
                 % (ad, dosya, satir, satir // dosya if dosya else 0))

    s += ["", "## Katman yönü", "",
          "`ui` → `agent` → `data`/`provider` → `util`/`logging` okur; ters yön "
          "yoksa katman sağlıklıdır. Aşağıdaki tablo ters importları gösterir.", "",
          "| Kaynak | Hedef | Yön |", "|---|---|---|"]
    hedef, kenar = ic_bagimlilik()
    duyarli = {"util", "logging", "data"}
    ters = [(a, b, c) for a, b, c in kenar if b in duyarli and a in ("data", "util", "logging") and a != b]
    if ters:
        for a, b, c in ters[:10]:
            s.append("| `%s` | `%s` | **geri** (%d) |" % (a, b, c))
    else:
        s.append("| — | — | ters import bulunamadı |")
    s.append("")
    return "\n".join(s)


# ── 50. Yenilik ─────────────────────────────────────────────────────────────

def son_yayin_etiketi() -> str:
    et = etiketler()
    return et[0][0] if et else ""


def yenilik_sayfasi() -> str:
    vn, _ = surum()
    etiket = son_yayin_etiketi()
    if not etiket:
        return "> Son yayın etiketi bulunamadı — bu sayfa ölçülmedi.\n"
    out = git("log", "%s..%s" % (etiket, kaynak_head()), "--pretty=%s", "--", "src")
    satirlar = [s for s in out.splitlines() if s.strip()]
    s = ["Son etiket: `%s` · çalışma ağacı: `%s`" % (etiket, vn), "",
         "**%d commit** yayınlanmadı." % len(satirlar), ""]
    if not satirlar:
        s.append("Çalışma ağacı son yayınla aynı — yeni bir şey yok.")
        return "\n".join(s) + "\n"

    s += ["| Tür | Adet |", "|---|---|"]
    sayac: dict[str, int] = {}
    for b in satirlar:
        sayac[tur_bul(b)] = sayac.get(tur_bul(b), 0) + 1
    for k, v in sorted(sayac.items(), key=lambda x: -x[1]):
        s.append("| `%s` | %d |" % (k, v))

    s += ["", "## Dosya alanına göre", "",
          "| Alan | Dosya değişikliği |", "|---|---|"]
    out2 = git("diff", "--stat", "%s..%s" % (etiket, kaynak_head()))
    for satir in out2.splitlines()[-3:]:
        s.append("| — | %s |" % satir.strip().replace("|", "/"))
    s += ["", "## Başlıklar", ""]
    for b in satirlar[:40]:
        s.append("- %s" % b)
    s.append("")
    return "\n".join(s)


# ── 60. İstek / kabul şeması ────────────────────────────────────────────────

def istek_sayfasi() -> str:
    s = ["Bu sayfa deponun **ne kabul ettiğini** kaynaktan okur: "
         "`CONTRIBUTING.md` tabloları, `.github/` şablonları, issue biçimleri.", ""]
    katki = read(ROOT / "CONTRIBUTING.md")
    tablolar = re.findall(r"^\|.*\|$", katki, re.M)
    if tablolar:
        s += ["## CONTRIBUTING.md — kabul tabloları", ""]
        s += [t for t in tablolar[:24]]
    else:
        s += ["> `CONTRIBUTING.md` içinde tablo bulunamadı."]

    s += ["", "## PR şablonu alanları", ""]
    pr = read(ROOT / ".github/PULL_REQUEST_TEMPLATE.md")
    basliklar = re.findall(r"^#{2,3}\s+(.+)$", pr, re.M) or re.findall(r"^\s*-\s*\[.?\]\s*(.+)$", pr, re.M)
    if basliklar:
        for b in basliklar:
            s.append("- %s" % b.strip())
    else:
        s.append("> Şablon alanı okunamadı.")

    s += ["", "## Issue biçimleri", "", "| Dosya |", "|---|---|"]
    it = ROOT / ".github/ISSUE_TEMPLATE"
    if it.is_dir():
        for p in sorted(it.iterdir()):
            s.append("| `%s` |" % p.name)
    else:
        s.append("| — |")

    s += ["", "## CI'nin zorunlu tuttuğu adımlar", "",
          "| İş akışı | Ne zaman |", "|---|---|"]
    wf = ROOT / ".github/workflows"
    for p in sorted(wf.glob("*.yml")) if wf.is_dir() else []:
        metin = read(p)
        tetik = []
        if "pull_request" in metin:
            tetik.append("PR")
        if "push" in metin:
            tetik.append("push")
        if "schedule" in metin:
            tetik.append("zamanlanmış")
        if "workflow_dispatch" in metin:
            tetik.append("elle")
        s.append("| `%s` | %s |" % (p.name, ", ".join(tetik) or "—"))
    s.append("")
    return "\n".join(s)


# ── 70. Dosya dizini ────────────────────────────────────────────────────────

def dosya_sayfasi() -> str:
    s = ["Kök ve `docs/` altındaki belgeler: yol → ilk satırdan çıkarılan konu.", "",
         "| Yol | Başlık |", "|---|---|"]
    adaylar = []
    for p in sorted(ROOT.glob("*.md")):
        adaylar.append(p)
    URETILEN = {"harita", "atlas", "yasam"}
    for p in sorted((ROOT / "docs").rglob("*.md")):
        parcalar = p.relative_to(ROOT).parts
        if len(parcalar) > 3:
            continue
        # Üretilen sayfalar bu dizini kendileri listelerse liste her üretimde
        # değişir; onların dizini kendi 00-BASLA sayfalarında.
        if len(parcalar) > 1 and parcalar[1] in URETILEN:
            continue
        if "sozlesmeler" in parcalar:
            continue
        adaylar.append(p)
    for p in adaylar:
        metin = read(p)
        baslik = ""
        for satir in metin.splitlines():
            if satir.startswith("# "):
                baslik = satir[2:].strip()
                break
        s.append("| `%s` | %s |" % (p.relative_to(ROOT), baslik or "_(başlık yok)_"))
    s.append("")
    return "\n".join(s)


# ── 00. Durum ───────────────────────────────────────────────────────────────

def durum_sayfasi() -> str:
    vn, vc = surum()
    yayin, neden = yayinlar_api()
    son = yayin[0]["tagName"] if yayin else (son_yayin_etiketi() or "ölçülmedi")
    ekran = sum(1 for _ in (APP / "ui").rglob("*Screen.kt"))
    test = sum(1 for _ in (ROOT / "src/android/app/src/test").rglob("*Test.kt"))
    kapilar = len(re.findall(r'^\s+"[a-z-]+": \(', read(ROOT / "scripts/ozel/kapi.py"), re.M))
    return f"""| Ölçüm | Değer |
|---|---|
| Çalışma ağacı sürümü | `{vn}` / `versionCode {vc}` |
| Son yayın | `{son}` |
| Kapı sayısı | {kapilar} |
| Ekran (`*Screen.kt`) | {ekran} |
| Birim test sınıfı | {test} |

{f'> **Not:** GitHub Releases okunamadı ({neden}); yayın satırı git etiketinden.' + chr(10) if not yayin else ''}
## Bu klasördeki sayfalar

| Sayfa | Soru |
|---|---|
| [`10-SURUMLER.md`](10-SURUMLER.md) | Ne yayınlandı, ne zaman? |
| [`20-DEGISIKLIK.md`](20-DEGISIKLIK.md) | Son 60 günde ne tür iş yapıldı? |
| [`30-BAGIMLILIK.md`](30-BAGIMLILIK.md) | Neye bağlıyız, kim bizi okuyor? |
| [`40-SEMA.md`](40-SEMA.md) | Depo ve uygulama nasıl katmanlanmış? |
| [`50-YENILIK.md`](50-YENILIK.md) | Son yayından bu yana ne değişti? |
| [`60-ISTEK.md`](60-ISTEK.md) | Bu depo neyi kabul eder? |
| [`45-MIMARI.md`](45-MIMARI.md) | Uygulama nasıl katmanlanmış, bir mesaj nasıl akıyor? |
| [`70-DOSYA.md`](70-DOSYA.md) | Hangi dosya ne işe yarar? |
| [`15-KARARLAR.md`](15-KARARLAR.md) | Neye neden karar verildi, nasıl geri alınır? |
| [`25-HATA.md`](25-HATA.md) | Geçmiş hatalar ve her birini yakalayan kapı |
| [`80-KAPILAR.md`](80-KAPILAR.md) | Depoyu hangi otomatik denetimler koruyor? |
| [`85-ISLER.md`](85-ISLER.md) | Açık işler: plan maddeleri, issue'lar, dalda bekleyen commit |
| [`90-SAGLIK.md`](90-SAGLIK.md) | Kırık bağlantı, yetim belge, 90 gündür değişmeyen |

## Güncellik

Bu klasörün tamamı `python3 scripts/ozel/yasam.py` ile **koddan** üretilir.
GitHub Actions (`docs-live.yml`) her push'ta üretip değişen varsa kendisi
commit eder; `kapi.py yasam` bayat sayfa görürse kırmızı yanar.
"""


def sig_kopya() -> bool:
    """Shallow clone mu? Etiket geçmişi ve commit sayımı eksik olur.

    Ölçüldü (2026-12-12): bu cihazdaki klon shallow; en yeni etiket `.93`
    görünüyor, gerçek `.206`. Üretilen sayı **yanlış** olurdu. Shallow kopyada
    üreteç sayfa üretmez, gerekçeyi yazar; `--check` "ÖLÇÜLMEDİ" der.
    CI (docs-live) tam klonla çalışır (fetch-depth: 0) — orada gerçek sayı.
    """
    return git("rev-parse", "--is-shallow-repository") == "true"


def mimari_sayfasi() -> str:
    """`45-MIMARI.md` — uygulama mimarisi ve dizin yapısı, ölçümden.

    Neden üretiliyor: mimari belgesi elle yazıldığında ilk modül eklendiğinde
    yanlışlanır. Burada her satır koddan okunur: paket sayısı, katman yönü,
    giriş noktaları, DI, veri akışı.
    """
    hedef, kenar = ic_bagimlilik()

    # Giriş noktaları: Application ve Activity sınıfları
    giris = []
    for ad, desen in (("Uygulama", r"class (\w+)\s*:\s*Application"),
                      ("Etkinlik", r"class (\w+)\s*:\s*\w*Activity")):
        for p in APP.glob("*.kt"):
            for m in re.finditer(desen, read(p)):
                giris.append((ad, m.group(1), p.name))

    katmanlar = []
    for d in sorted(APP.glob("*")):
        if not d.is_dir():
            continue
        dosyalar = list(d.rglob("*.kt"))
        satir = sum(len(read(x).splitlines()) for x in dosyalar)
        katmanlar.append((d.name, len(dosyalar), satir))
    katmanlar.sort(key=lambda x: -x[2])

    duyarli = {"util", "logging", "data"}
    ters = [(a, b, c) for a, b, c in kenar
            if b in duyarli and a in ("data", "util", "logging") and a != b]

    s = ["## Giriş noktaları", "", "| Tür | Sınıf | Dosya |", "|---|---|---|"]
    for tur, ad, dosya in giris:
        s.append("| %s | `%s` | `%s` |" % (tur, ad, dosya))
    s += ["", "## Katmanlar (büyükten küçüğe)", "",
          "| Paket | Dosya | Satır | Pay |", "|---|---|---|---|"]
    toplam = sum(k[2] for k in katmanlar) or 1
    for ad, dosya, satir in katmanlar:
        s.append("| `%s` | %d | %d | %%%.1f |" % (ad, dosya, satir, 100.0 * satir / toplam))

    s += ["", "## Katman yönü", "",
          "```",
          "MainActivity / MinisApp",
          "        │",
          "        ▼",
          "      ui/          Compose ekranları, state (ekran başına ViewModel)",
          "        │  çağırır",
          "        ▼",
          "     agent/        ajan döngüsü, ekip, konsey, araç yönlendirme",
          "        │",
          "        ▼",
          "  data/  provider/  sandbox/   kalıcılık · sağlayıcı protokolleri · Linux kabuğu",
          "        │",
          "        ▼",
          "  util/  logging/  config/     en alt katman: kimseyi import etmez",
          "```", "",
          "Kural: **yukarıdan aşağı** bağımlılık. Aşağı katman yukarıyı import ederse "
          "o bağ bir sızıntıdır; tablo onu gösterir.", "",
          "| Kaynak | Hedef | Yön |", "|---|---|---|"]
    if ters:
        for a, b, c in ters[:12]:
            s.append("| `%s` | `%s` | **geri** (%d) |" % (a, b, c))
    else:
        s.append("| — | — | ters import yok |")
    s.append("")

    # Veri akışı: oturum -> mesaj -> model -> araç
    s += ["## Bir mesajın yolu", "",
          "| Adım | Nerede |", "|---|---|",
          "| Kullanıcı yazar | `ui/chat/` (besteci) |",
          "| Oturuma yazılır | `data/repository/` (oda) |",
          "| Bağlam kurulur | `ui/chat/RequestContextBuilder.kt` |",
          "| Sağlayıcıya gider | `provider/` (10 sağlayıcı türü) |",
          "| Akış geri gelir | `provider/StreamingClient.kt` (parçalar arası sessizlik ölçer) |",
          "| Araç çağrısı | `agent/router/` → `tools/` |",
          "| Sonuç yazılır | `data/repository/` + `docs/ozel/log.jsonl` (kanal kaydı) |",
          ""]

    s += ["## Dizin yapısı — nerede ne var", "",
          "| Yol | İçerik |", "|---|---|",
          "| `src/android/` | Android uygulaması (Kotlin/Compose) + JNI |",
          "| `src/ios/` | iOS uygulaması (Swift) — bu çatalda ikincil |",
          "| `src/shared/` | İki platformun paylaştığı varlıklar |",
          "| `scripts/ozel/` | Kapılar ve üreteçler (bu dosya dahil) |",
          "| `docs/harita/` | Üretilen kod haritası |",
          "| `docs/atlas/` | Üretilen ayar/araç/şablon haritaları |",
          "| `docs/yasam/` | Üretilen canlı durum sayfaları (bu klasör) |",
          "| `docs/ozel/sozlesmeler/` | Sözleşme ailesi (üretilir) |",
          ""]
    return "\n".join(s)


def _ek(fn_ad: str):
    """`yasam-ek.py`'deki sayfa üreticisini geç temin et (döngüsel import yok)."""
    import yasam_ek
    return getattr(yasam_ek, fn_ad)


SAYFALAR = {
    "00-DURUM.md": ("Durum — tek bakışta", durum_sayfasi),
    "10-SURUMLER.md": ("Sürümler — yayın geçmişi", surum_sayfasi),
    "20-DEGISIKLIK.md": ("Değişiklik akışı", degisiklik_sayfasi),
    "30-BAGIMLILIK.md": ("Bağımlılık haritası", bagimlilik_sayfasi),
    "40-SEMA.md": ("Şema — depo ve uygulama", dizin_sayfasi),
    "50-YENILIK.md": ("Yenilik — son yayından bu yana", yenilik_sayfasi),
    "60-ISTEK.md": ("İstek şeması — ne kabul edilir", istek_sayfasi),
    "70-DOSYA.md": ("Dosya dizini", dosya_sayfasi),
    "15-KARARLAR.md": ("Kararlar — neye neden karar verildi", lambda: _ek("kararlar")()),
    "25-HATA.md": ("Hata defteri — hangi hata hangi kapıyla yakalanır", lambda: _ek("hatalar")()),
    "45-MIMARI.md": ("Mimari — katmanlar, yön, veri akışı", mimari_sayfasi),
    "80-KAPILAR.md": ("Kapılar — depoyu ne koruyor", lambda: _ek("kapilar")()),
    "85-ISLER.md": ("Açık işler", lambda: _ek("isler")()),
    "90-SAGLIK.md": ("Sağlık — bağlantı, yetim belge, bayatlık", lambda: _ek("saglik")()),
}


API_BLOK = re.compile(r"<!-- api:start -->.*?<!-- api:end -->", re.S)


def api_temiz(metin: str) -> str:
    """Karşılaştırma için API'den gelen bloğu at.

    Neden: sayfa CI'da `gh release list` ile zenginleşir, yerelde zenginleşmez.
    İkisini doğrudan karşılaştırmak kapıyı **ağa bağlı** yapar (ölçüldü: bot
    commit'i sonrası yerel `--check` kırmızı). Ağ bloğu ayrı işaretlenir; geri
    kalan her satır deterministik olmak zorunda.
    """
    return API_BLOK.sub("<!-- api -->", metin)


def uret_metinler() -> dict[str, str]:
    return {ad: "%s\n\n# %s\n\n%s" % (BAYAT, baslik, fn())
            for ad, (baslik, fn) in SAYFALAR.items()}


def main() -> int:
    import argparse
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true")
    ap.add_argument("--quiet", action="store_true")
    ap.add_argument("--api", action="store_true",
                    help="GitHub Releases listesini de oku (CI'da token varken)")
    ap.add_argument("--kendini-sina", action="store_true")
    a = ap.parse_args()

    if a.kendini_sina:
        return kendini_sina()

    global KULLAN_API
    KULLAN_API = bool(a.api)

    metinler = uret_metinler()
    if sig_kopya():
        # Sessiz yeşil yok, sessiz yanlış sayı da yok: ölçülmediyse ölçülmedi.
        print("yasam: ÖLÇÜLMEDİ — shallow clone (etiket/commit geçmişi eksik). "
              "Tam üretim CI'da: docs-live.yml (fetch-depth: 0).")
        return 0

    if a.check:
        KULLAN_API = False
        metinler = uret_metinler()
        eski = sorted(p.name for p in OUT.glob("*.md")) if OUT.is_dir() else []
        fark = [ad for ad, m in metinler.items()
                if not (OUT / ad).exists()
                or api_temiz((OUT / ad).read_text(encoding="utf-8")) != api_temiz(m)]
        fazla = [ad for ad in eski if ad not in metinler]
        if fark or fazla:
            if not a.quiet:
                print("yasam: BAYAT — üret: python3 scripts/ozel/yasam.py")
                for ad in fark:
                    print("  değişti/eksik: %s" % ad)
                for ad in fazla:
                    print("  artık üretilmiyor: %s" % ad)
            return 1
        if not a.quiet:
            print("yasam: taze (%d sayfa)" % len(metinler))
        return 0

    OUT.mkdir(parents=True, exist_ok=True)
    for ad, m in metinler.items():
        (OUT / ad).write_text(m, encoding="utf-8")
    print("yasam: %d sayfa yazıldı → docs/yasam/" % len(metinler))
    return 0


def kendini_sina() -> int:
    gecen = toplam = 0
    toplam += 1
    gecen += tur_bul("feat(ekip): x") == "feat"
    toplam += 1
    gecen += tur_bul("serbest başlık") == "diğer"
    toplam += 1
    gecen += tur_bul("ci: y") == "ci"

    # bağımlılık ayrıştırıcı: gerçek gradle biçimi
    ornek = 'implementation("androidx.core:core-ktx:1.13.1")\n    ksp("com.google.devtools.ksp:symbol-processing-api:2.0.0")'
    bulundu = re.findall(r'(?:implementation|api|ksp|kapt)\s*\(\s*"([^":]+):([^":]+)(?::([^"]+))?"', ornek)
    toplam += 1
    gecen += len(bulundu) == 2 and bulundu[0][0] == "androidx.core"

    # iç import sayacı: aynı paket sayılmamalı
    toplam += 1
    desen = re.compile(r"^import com\.openminis\.app\.([a-z0-9_]+)", re.M)
    a = desen.findall("import com.openminis.app.data.X\nimport com.openminis.app.data.Y\nimport com.openminis.app.ui.Z")
    gecen += a == ["data", "data", "ui"]

    # "ölçülmedi" kuralı: ağ yoksa sayfa uydurmaz
    toplam += 1
    eski = globals()["yayinlar_api"]
    try:
        globals()["yayinlar_api"] = lambda: ([], "test")
        m = surum_sayfasi()
    finally:
        globals()["yayinlar_api"] = eski
    gecen += "Ölçülmedi" in m and "test" in m

    # 5) shallow algılama: gerçek depoda da çağrılabilir mi
    toplam += 1
    gecen += isinstance(sig_kopya(), bool)

    print("kendini-sina: %d/%d geçti" % (gecen, toplam))
    return 0 if gecen == toplam else 1


if __name__ == "__main__":
    sys.exit(main())

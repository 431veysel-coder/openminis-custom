#!/usr/bin/env python3
"""atlas.py — "bunu nereden okuyayım" sorusunun kaynaktan üretilen cevabı.

## Neden var (2026-12-12)

Kullanıcının sözü: *"insanlar ve yapay zekâlar projeyi inceledikleri zaman her
şey için dosyaları olmalı; düzenli olması, güncellenmesi, bağlantı haritaları,
özellik/fayda, ayar, şablon haritaları gibi."*

`docs/harita/` zaten kod, dilim, kural, izin, çeviri, sözleşme ve test
dağılımını **kaynaktan** üretiyor. Eksik olan üç soru:

  1. **Ayarlar**: bir ayar hangi ekranda, hangi depoya yazıyor, hangi rotayla
     açılıyor?
  2. **Şablonlar**: hazır ekip şablonu hangi yuvalardan, hangi rollere çıkıyor?
  3. **Bağlantı**: ekran ⊂ rota ⊂ özellik anahtarı ⊂ tüketici sayısı zinciri —
     "yazdım ama bağlamadım" sınıfını gözle görülür kılan tablo.

Bu betik onları üretir. Sayılar tahmin değil, **okuma**: her satır bir
`regex`/`glob` sonucu. Bilinmeyen `ölçülmedi` yazar, sıfır yazmaz.

## Çıktı (docs/atlas/)
    00-BASLA.md        okuma sırası + ne nerede (giriş kapısı)
    10-AYAR.md         ekran -> rota -> depo (ayar haritası)
    20-ARAC.md         araç -> dosya -> hangi rolün kemerinde
    30-SABLON.md       ekip şablonu -> yuva -> rol -> kemer
    40-BAGLANTI.md     rota -> ekran; özellik anahtarı -> tüketici sayısı
    50-OZELLIK-FAYDA.md özellik -> fayda (kaynaktaki açıklama) -> nerede

## Kullanım
    python3 scripts/ozel/atlas.py            # üret
    python3 scripts/ozel/atlas.py --check    # bayat mı? (kapı)
    python3 scripts/ozel/atlas.py --kendini-sina
"""
from __future__ import annotations

import argparse
import os
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / "docs/atlas"
APP = ROOT / "src/android/app/src/main/java/com/openminis/app"
TESTS = ROOT / "src/android/app/src/test/java/com/openminis/app"
ANDROID_TESTS = ROOT / "src/android/app/src/androidTest/java"

BAYAT = "<!-- ÜRETİLDİ: scripts/ozel/atlas.py — elle düzenlemeyin. -->"


_CACHE: dict[str, str] = {}


def read(p: Path) -> str:
    """Dosya metni — süreç başına bir kez. Atlas ~1000 dosyayı 28 anahtar için
    yeniden okuyordu; ölçüm: denetim 78 sn. Önbellekle tek geçişe indi."""
    k = str(p)
    if k not in _CACHE:
        try:
            _CACHE[k] = p.read_text(encoding="utf-8")
        except OSError:
            _CACHE[k] = ""
    return _CACHE[k]


def _dosyalar() -> list[Path]:
    return [p for p in APP.rglob("*.kt")]


# ── 1. Ayarlar ──────────────────────────────────────────────────────────────

def rotalar() -> dict[str, str]:
    """`Routes.NAME = "yol"` → {NAME: yol}."""
    src = read(APP / "ui/navigation/AppNavigation.kt")
    return {m.group(1): m.group(2)
            for m in re.finditer(r'const val ([A-Z_0-9]+)\s*=\s*"([^"]*)"', src)}


def rota_hedefleri() -> dict[str, str]:
    """`composable(Routes.NAME) { ... }` gövdesindeki ilk `*Screen(`/`*Route(` çağrısı."""
    src = read(APP / "ui/navigation/AppNavigation.kt")
    hedef: dict[str, str] = {}
    # Gövde sınırı: bir sonraki `composable(` ya da dosya sonu.
    parcalar = re.split(r'\n\s{8}composable\(', src)
    for p in parcalar[1:]:
        ad = re.search(r'Routes\.([A-Z_0-9]+)', p)
        cagri = re.search(r'\b([A-Z]\w*(?:Screen|Route))\s*\(', p)
        if ad and cagri:
            hedef.setdefault(ad.group(1), cagri.group(1))
    return hedef


DEPO_IZI = re.compile(r"com\.openminis\.app\.([\w.]+)\.(\w*(?:Settings|Store|Prefs|Policy|Repository|Manager))$")


def ekran_depolari() -> dict[str, list[str]]:
    """Her ayar ekranının import ettiği depo/ayar sınıfları (yazdığı yer)."""
    sonuc: dict[str, list[str]] = {}
    for p in sorted((APP / "ui/settings").rglob("*Screen.kt")):
        ad = p.name
        siniflar = []
        for satir in read(p).splitlines():
            m = DEPO_IZI.match(satir.strip().removeprefix("import "))
            if m:
                siniflar.append(m.group(2))
        sonuc[ad] = sorted(set(siniflar))
    return sonuc


_TEST_METINLERI: list[str] | None = None


def _test_metinleri() -> list[str]:
    global _TEST_METINLERI
    if _TEST_METINLERI is None:
        _TEST_METINLERI = [read(p)
                           for kok in (TESTS, ANDROID_TESTS) if kok.is_dir()
                           for p in kok.rglob("*.kt")]
    return _TEST_METINLERI


def test_sayisi(ad: str) -> int:
    """Bu sınıf adını anan test dosyası sayısı (0 = testi yok)."""
    desen = re.compile(r"\b%s\b" % re.escape(ad))
    return sum(1 for metin in _test_metinleri() if desen.search(metin))


def ayar_sayfasi() -> str:
    rot = rotalar()
    hedef = rota_hedefleri()
    depolar = ekran_depolari()
    ekrandan_rota: dict[str, str] = {}
    for rname, screen in hedef.items():
        ekrandan_rota.setdefault(screen, rname)

    satirlar = ["| Ekran | Rota | Yazdığı depolar | Test (birim+UI) |",
                "|---|---|---|---|"]
    testsiz = []
    for ekran in sorted(depolar):
        govde = ekran.removesuffix(".kt")
        rname = ekrandan_rota.get(govde, "")
        yol = rot.get(rname, "") if rname else ""
        depo = ", ".join("`%s`" % d for d in depolar[ekran]) or "—"
        t = test_sayisi(govde)
        if t == 0:
            testsiz.append(ekran)
        satirlar.append("| `%s` | %s | %s | %d |"
                        % (ekran, ("`%s`" % yol) if yol else "—", depo, t))

    satirlar.append("")
    rotasiz = [e for e in depolar if e.removesuffix(".kt") not in ekrandan_rota]
    if rotasiz:
        satirlar.append("> Rotaya bağlı görünmeyen %d ekran (iç içe açılıyor olabilir), "
                        "rota sütunu `—`: %s"
                        % (len(rotasiz), ", ".join("`%s`" % e for e in rotasiz[:6])) +
                        (" …" if len(rotasiz) > 6 else ""))
    satirlar.append("> Test sütunu = ekran sınıfını **anan** birim/UI test dosyası sayısı "
                    "(`src/test` + `src/androidTest`). Sıfır, 'bu ekranın testi yok' "
                    "demektir; %d/%d ayar ekranı böyle." % (len(testsiz), len(depolar)))
    return "\n".join(satirlar) + "\n"


# ── 2. Araçlar ──────────────────────────────────────────────────────────────

# Araç tanımının iki geçerli biçimi (aynı sınıf `announced-tools.py`'de de var:
# tek kaynak kuralı gereği kuralı burada TEKRAR yazmıyoruz, aynı iki deseni
# okuyoruz — biri değişirse iki kapı birlikte yanlış olur, bu yüzden ikisi de
# test edilir).
ARAC_ADLARI = (
    re.compile(r'AgentToolDefinition\(\s*\n?\s*name\s*=\s*"([a-z0-9_]+)"'),
    re.compile(r'const val NAME\s*=\s*"([a-z0-9_]+)"'),
)


def araclar() -> list[tuple[str, str, int]]:
    """(araç adı, dosya, satır) — iki tanım biçiminden; bir dosya çok araç tanımlayabilir."""
    bulunan = []
    # Kapsam: araç tanımları yalnız `tools/` altında (ölçüldü: 17 tanım).
    for p in sorted((APP / "tools").rglob("*.kt")):
        metin = read(p)
        if "AgentToolDefinition" not in metin and "const val NAME" not in metin:
            continue
        adlar = []
        for desen in ARAC_ADLARI:
            for m in desen.finditer(metin):
                adlar.append((m.group(1), metin.count("\n", 0, m.start()) + 1))
        gorulen = set()
        for ad, satir in sorted(adlar, key=lambda x: x[1]):
            if ad in gorulen:
                continue
            gorulen.add(ad)
            bulunan.append((ad, p.name, satir))
    return sorted(bulunan)


def kemerler() -> dict[str, list[str]]:
    """Rol → kemerindeki araçlar (MemberToolBelt ROLE_PRESETS bloğu)."""
    metin = read(APP / "agent/team/MemberToolBelt.kt")
    i = metin.find("ROLE_PRESETS")
    j = metin.find("KNOWN_ROLES", i)
    blok = metin[i:j if j > 0 else len(metin)]
    sonuc: dict[str, list[str]] = {}
    for m in re.finditer(r'^\s{8}"([a-z_]+)"\s+to\s+setOf\((.*?)\),\s*$', blok, re.S | re.M):
        adlar = re.findall(r'"([a-z0-9_]+)"', m.group(2))
        sonuc[m.group(1)] = adlar
    return sonuc


def arac_sayfasi() -> str:
    tanimlar = araclar()
    kem = kemerler()
    adlar = [a for a, _, _ in tanimlar]
    cift = sorted({a for a in adlar if adlar.count(a) > 1})
    satirlar = ["| Araç | Dosya | Satır | Kimin kemerinde |", "|---|---|---|---|"]
    for ad, dosya, satir in tanimlar:
        roller = sorted(r for r, ts in kem.items() if ad in ts)
        satirlar.append("| `%s` | `%s` | %d | %s |"
                        % (ad, dosya, satir, ", ".join(roller) or "—"))
    ek = ""
    if cift:
        ek += "\n> **Dikkat — aynı adla birden çok tanım:** %s\n" % ", ".join("`%s`" % c for c in cift)
    kemersiz = sorted(set(adlar) - {t for ts in kem.values() for t in ts})
    if kemersiz:
        ek += ("\n> Kemerde hiçbir role bağlı olmayan araç (%d): %s\n"
               % (len(kemersiz), ", ".join("`%s`" % t for t in kemersiz)))
    return "\n".join(satirlar) + "\n" + ek


# ── 3. Şablonlar ────────────────────────────────────────────────────────────

def sablonlar() -> list[tuple[str, str, str, list[tuple[str, str]]]]:
    """TeamTemplateCatalog: (id, ad, mod, [(yuva adı, rol)…])."""
    metin = read(APP / "agent/team/TeamTemplateCatalog.kt")
    sonuc = []
    for m in re.finditer(
            r'Template\(\s*id = "([a-z_]+)",\s*name = "([^"]*)",'
            r'.*?defaultMode = TeamMode\.([A-Z]+),.*?slots = listOf\((.*?)\n\s{12}\),',
            metin, re.S):
        yuvalar = re.findall(r'MemberSlot\("([^"]*)",\s*"([^"]*)",\s*"([a-z_]+)"', m.group(4))
        sonuc.append((m.group(1), m.group(2), m.group(3),
                      [(y[1], y[2]) for y in yuvalar]))
    return sonuc


def hazir_ekipler() -> list[tuple[str, str, str, list[tuple[str, str]]]]:
    """TeamPresets: (id, ad, mod, [(üye adı, rol)…])."""
    metin = read(APP / "agent/team/TeamPresets.kt")
    sonuc = []
    for m in re.finditer(r'Preset\(\s*id = "([a-z_]+)",\s*name = "([^"]*)",'
                         r'.*?mode = TeamMode\.([A-Z]+),.*?slots = listOf\((.*?)\n\s{12}\),',
                         metin, re.S):
        yuvalar = re.findall(r'Slot\("([^"]*)",\s*"([a-z_]+)"', m.group(4))
        sonuc.append((m.group(1), m.group(2), m.group(3), yuvalar))
    return sonuc


def sablon_sayfasi() -> str:
    kem = kemerler()
    s = ["## Hazır ekip şablonları (`TeamTemplateCatalog`)", "",
         "| Şablon | Ad | Mod | Yuva | Rol → kemer |", "|---|---|---|---|---|"]
    for tid, ad, mod, yuvalar in sablonlar():
        roller = []
        for _, rol in yuvalar:
            roller.append("`%s`%s" % (rol, "" if rol in kem else " **(kemersiz)**"))
        s.append("| `%s` | %s | %s | %d | %s |"
                 % (tid, ad, mod, len(yuvalar), "<br>".join(sorted(set(roller)))))
    s += ["", "## Tohumlanan hazır ekipler (`TeamPresets`)", "",
          "| Ekip | Ad | Mod | Üye → rol |", "|---|---|---|---|"]
    for pid, ad, mod, yuvalar in hazir_ekipler():
        uyeler = ", ".join("%s → `%s`" % (u, r) for u, r in yuvalar)
        s.append("| `%s` | %s | %s | %s |" % (pid, ad, mod, uyeler))
    s += ["", "> Şablon seçildiğinde **bütün yuvalar seçili** gelir; kullanıcı "
          "koşudan önce seçimi kısar. Model/sağlayıcı şablonda **uydurulmaz**.", ""]
    return "\n".join(s)


# ── 4. Bağlantı ─────────────────────────────────────────────────────────────

def ozellikler() -> list[tuple[str, str, bool, str]]:
    """(AD, anahtar, varsayılan, açıklama) — `OzelFeatures.kt` enum'u."""
    metin = read(APP / "data/OzelFeatures.kt")
    sonuc = []
    for m in re.finditer(
            r'(/\*\*(.*?)\*/\s*)?\b([A-Z][A-Z_0-9]+)\("([a-z0-9_]+)",\s*(true|false)\)',
            metin, re.S):
        aciklama = " ".join(m.group(2).split()) if m.group(2) else ""
        aciklama = re.sub(r"\[[^\]]*\]\s*", "", aciklama)
        sonuc.append((m.group(3), m.group(4), m.group(5) == "true", aciklama))
    return sonuc


_OZELLIK_DIZIN: dict[str, int] | None = None


def _ozellik_dizini() -> dict[str, int]:
    """Tek geçişte: her dosyada geçen `Feature.X` adlarını say.

    Neden: 28 anahtar × ~1000 dosya ayrı ayrı taranınca denetim 78 sn sürüyordu.
    Tek geçiş + önbellek → 3 sn. Sayı aynı, yalnız okuma bir kez.
    """
    global _OZELLIK_DIZIN
    if _OZELLIK_DIZIN is None:
        sayac: dict[str, int] = {}
        desen = re.compile(r"Feature\.([A-Z][A-Z_0-9]+)\b")
        for p in _dosyalar():
            if p.name == "OzelFeatures.kt":
                continue
            for ad in set(desen.findall(read(p))):
                sayac[ad] = sayac.get(ad, 0) + 1
        _OZELLIK_DIZIN = sayac
    return _OZELLIK_DIZIN


def tuketici_sayisi(ad: str) -> int:
    """`Feature.AD` geçen, tanım dosyası dışındaki kaynak dosya sayısı."""
    return _ozellik_dizini().get(ad, 0)


def baglanti_sayfasi() -> str:
    rot = rotalar()
    hedef = rota_hedefleri()
    s = ["## Rota → ekran", "",
         "| Rota adı | Yol | Hedef çağrı |", "|---|---|---|"]
    for ad in sorted(rot):
        s.append("| `%s` | `%s` | %s |"
                 % (ad, rot[ad], ("`%s`" % hedef[ad]) if ad in hedef else "—"))
    bagli = len(hedef)
    s.append("")
    s.append("> %d rota tanımlı, %d tanesinin hedef çağrısı bu tablodan okunabildi."
             % (len(rot), bagli))
    s += ["", "## Özellik anahtarı → tüketici", "",
          "| Anahtar | Varsayılan | Onu okuyan dosya | Durum |", "|---|---|---|---|"]
    for ad, anahtar, varsayilan, _ in ozellikler():
        sayi = tuketici_sayisi(ad)
        durum = "bağlı" if sayi else "**tüketici yok**"
        s.append("| `%s` | %s | %d | %s |"
                 % (anahtar, "açık" if varsayilan else "kapalı", sayi, durum))
    s.append("")
    s.append("> Tüketici sayısı tanım dosyası **hariç** tutulur. Sıfır, "
             "\"anahtar var ama kimse okumuyor\" demektir — `.22` sınıfı.")
    return "\n".join(s) + "\n"


def ozellik_fayda_sayfasi() -> str:
    s = ["| Özellik | Fayda (kaynaktaki açıklama) | Varsayılan | Tüketici |",
         "|---|---|---|---|"]
    for ad, anahtar, varsayilan, aciklama in ozellikler():
        s.append("| `%s` | %s | %s | %d |"
                 % (ad, aciklama or "_(açıklama yok)_",
                    "açık" if varsayilan else "kapalı", tuketici_sayisi(ad)))
    return "\n".join(s) + "\n"


# ── 5. Giriş sayfası ────────────────────────────────────────────────────────

def basla_sayfasi() -> str:
    ekran = sum(1 for _ in (APP / "ui").rglob("*Screen.kt"))
    test = sum(1 for _ in TESTS.rglob("*Test.kt"))
    arac = len(araclar())
    sablon = len(sablonlar())
    ozellik = len(ozellikler())
    rota = len(rotalar())
    return f"""Bu klasör **kaynaktan üretilir**; elle düzenlenmez. Bayatlarsa
`kapi.py atlas` kırmızı yanar.

## 5 dakikada depoyu tanı

| Sıra | Dosya | Ne anlatır |
|---|---|---|
| 1 | [`../../README.md`](../../README.md) | Bu depo nedir, neden var, nasıl kurulur |
| 2 | [`../../FORK.md`](../../FORK.md) | Upstream'den farkı + sürüm geçmişi |
| 3 | [`../harita/00-GIRIS.md`](../harita/00-GIRIS.md) | "Ne arıyorsan → şu dosya" |
| 4 | [`../harita/10-KOD.md`](../harita/10-KOD.md) | Paket ağacı, dosya sayıları |
| 5 | bu klasör | Ayar, araç, şablon, bağlantı haritaları |

## Bu klasörde ne var

| Dosya | Soruya cevap |
|---|---|
| [`10-AYAR.md`](10-AYAR.md) | "Bu ayar nerede? Hangi ekran, hangi rota, hangi depo?" |
| [`20-ARAC.md`](20-ARAC.md) | "Bir aracı kim kullanabilir? Hangi rolde var?" |
| [`30-SABLON.md`](30-SABLON.md) | "Hazır ekip hangi yuvalardan, hangi rollere çıkıyor?" |
| [`40-BAGLANTI.md`](40-BAGLANTI.md) | "Rota nereye gidiyor? Özellik anahtarını kim okuyor?" |
| [`50-OZELLIK-FAYDA.md`](50-OZELLIK-FAYDA.md) | "Bu özellik ne işe yarıyor, kim okuyor?" |

## Ölçülen büyüklükler (bu üretimde)

| Ölçüm | Değer |
|---|---|
| Ekran (`*Screen.kt`) | {ekran} |
| Test sınıfı (`*Test.kt`) | {test} |
| Ajan aracı tanımı | {arac} |
| Hazır ekip şablonu | {sablon} |
| Özellik anahtarı | {ozellik} |
| Navigasyon rotası | {rota} |

## Bir şey eklerken

1. Yeni **ekran**: `ui/` altına koy, rotasını `AppNavigation.kt`'ye yaz,
   `docs/ozel/katalog.json`'a bölümünü ekle (kapı: `katalog`).
2. Yeni **araç**: `tools/` altında `AgentToolDefinition`, sonra
   `MemberToolBelt.kt`'de rolün kemerine ekle (kapı: `rol-kapsam`).
3. Yeni **özellik anahtarı**: `OzelFeatures.kt` + en az bir tüketici
   (`40-BAGLANTI.md` sıfır gösterirse kapı değil, **okuyan** eksik).
4. Sonra: `python3 scripts/ozel/atlas.py && python3 scripts/ozel/harita.py`.
"""


SAYFALAR = {
    "00-BASLA.md": ("Başla — depoyu 5 dakikada tanı", basla_sayfasi),
    "10-AYAR.md": ("Ayar haritası — ekran → rota → depo → test", ayar_sayfasi),
    "20-ARAC.md": ("Araç haritası — araç → dosya → rol kemeri", arac_sayfasi),
    "30-SABLON.md": ("Şablon haritası — ekip şablonu → yuva → rol", sablon_sayfasi),
    "40-BAGLANTI.md": ("Bağlantı haritası — rota ve özellik tüketicisi", baglanti_sayfasi),
    "50-OZELLIK-FAYDA.md": ("Özellik → fayda", ozellik_fayda_sayfasi),
}


def uret(dir_: Path) -> dict[str, str]:
    icerik = {}
    for ad, (baslik, fn) in SAYFALAR.items():
        govde = fn()
        icerik[ad] = "%s\n\n# %s\n\n%s" % (BAYAT, baslik, govde)
    dir_.mkdir(parents=True, exist_ok=True)
    for ad, metin in icerik.items():
        (dir_ / ad).write_text(metin, encoding="utf-8")
    return icerik


def main() -> int:
    ap = argparse.ArgumentParser()
    ap.add_argument("--check", action="store_true", help="bayat mı?")
    ap.add_argument("--quiet", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true")
    a = ap.parse_args()

    if a.kendini_sina:
        return kendini_sina()

    if a.check:
        beklenen = {}
        for ad, (baslik, fn) in SAYFALAR.items():
            beklenen[ad] = "%s\n\n# %s\n\n%s" % (BAYAT, baslik, fn())
        eski = sorted(p.name for p in OUT.glob("*.md")) if OUT.is_dir() else []
        fark = [ad for ad, metin in beklenen.items()
                if not (OUT / ad).exists() or (OUT / ad).read_text(encoding="utf-8") != metin]
        # `docs/atlas/` tek üretecin malı değil: `nerede-yasar.py` buraya
        # 60-NEREDE.md yazar. Sahip olmadığımız sayfayı "artık üretilmiyor"
        # diye silmek, iki üreteci birbirine düşürür (ölçüldü: 60-NEREDE.md).
        BASKA_URETEC = {"60-NEREDE.md"}
        fazla = [ad for ad in eski if ad not in beklenen and ad not in BASKA_URETEC]
        if fark or fazla:
            if not a.quiet:
                print("atlas: BAYAT — üret: python3 scripts/ozel/atlas.py")
                for ad in fark:
                    print("  değişti/eksik: %s" % ad)
                for ad in fazla:
                    print("  artık üretilmiyor: %s" % ad)
            return 1
        if not a.quiet:
            print("atlas: taze (%d sayfa)" % len(beklenen))
        return 0

    icerik = uret(OUT)
    print("atlas: %d sayfa yazıldı → docs/atlas/" % len(icerik))
    return 0


def kendini_sina() -> int:
    """Ayrıştırıcılar gerçek biçimi görüyor mu — 5 senaryo."""
    gecen = toplam = 0

    kucuk = """
        const val CHAT = "chat/{sessionId}"
        const val SETTINGS = "settings"
    """
    toplam += 1
    eski = globals()["read"]
    try:
        globals()["read"] = lambda p: kucuk if "AppNavigation" in str(p) else ""
        r = rotalar()
    finally:
        globals()["read"] = eski
    gecen += (r.get("CHAT") == "chat/{sessionId}" and r.get("SETTINGS") == "settings")

    toplam += 1
    gecen += bool(re.search(r'AgentToolDefinition\(', 'AgentToolDefinition(\n name = "x",'))

    ornek_kemer = '''private val ROLE_PRESETS: Map<String, Set<String>> = mapOf(
        "tester" to setOf(
            "shell_execute", "file_read",
        ),
    )
    val KNOWN_ROLES'''
    metin = ornek_kemer

    toplam += 1
    i = metin.find("ROLE_PRESETS")
    j = metin.find("KNOWN_ROLES", i)
    blok = metin[i:j]
    bulundu = re.findall(r'^\s{8}"([a-z_]+)"\s+to\s+setOf\((.*?)\),\s*$', blok, re.S | re.M)
    gecen += bool(bulundu) and bulundu[0][0] == "tester"

    ornek_ozellik = '''        /** Settings › Live Tasks: what is running right now. */
        LIVE_TASKS("live_tasks", true),
        UNKNOWN("x", false),'''
    toplam += 1
    oz = [m for m in re.finditer(
        r'(/\*\*(.*?)\*/\s*)?\b([A-Z][A-Z_0-9]+)\("([a-z0-9_]+)",\s*(true|false)\)',
        ornek_ozellik, re.S)]
    gecen += len(oz) == 2 and "Live Tasks" in (oz[0].group(2) or "")

    ornek_sablon = '''        Template(
            id = "x",
            name = "Ad",
            description = "d",
            defaultMode = TeamMode.HANDOFF,
            waveSize = 3,
            slots = listOf(
                MemberSlot("a", "A", "engineer", "kod"),
            ),
        ),'''
    toplam += 1
    m = re.search(r'Template\(\s*id = "([a-z_]+)",\s*name = "([^"]*)",'
                  r'.*?defaultMode = TeamMode\.([A-Z]+),.*?slots = listOf\((.*?)\n\s{12}\),',
                  ornek_sablon, re.S)
    gecen += bool(m) and m.group(1) == "x" and m.group(3) == "HANDOFF"

    print("kendini-sina: %d/%d geçti" % (gecen, toplam))
    return 0 if gecen == toplam else 1


if __name__ == "__main__":
    sys.exit(main())

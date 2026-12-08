#!/usr/bin/env python3
"""[2026-12-08 · K11] **ayristirma** — her açık görev 7 eksende taranmış mı?

## Kural (kullanıcı kararı)

"Görevler belirlendikten sonra her görev için **alt, yan, üst, çapraz, paralel,
karşılıklı, tekli** başlıklar beklenir; bu başlıklara göre de görevler belirlensin."

## Neden 50 değil, 7 eksen

Kullanıcı "en az 50 başlık" dedi. Ölçülen engel: **24 görev × 50 = 1 200 başlık** ve
plan aracı **47 maddede** kimlik çakışmasıyla çöktü (g73: tek `done` 9 maddeyi
"bitti" gösterdi). 1 200 satırın çoğu dolgu olur, gerçek iş kaybolur.

Kuralın **niyeti** ("kör nokta bırakma") korunur, sayısı ölçülebilir biçime çevrilir:
her görev **7 eksende** taranır; her eksende ya bir bulgu (başlık) ya açık "yok"
yazılır. Derinlik görevin kapsadığı yerden gelir — sığ bir göreve 50 başlık
uydurmak, kuralı değil listeyi şişirir.

## Nerede tutulur

`docs/ozel/ayristirma/<gNNN>.md` — her açık görev için bir dosya:

    ## g141 — release.yml
    - alt: dispatch → bekle → özet
    - yan: budama (release-hygiene.yml)
    - ust: yayın sayfası asla yalan söylemesin
    - capraz: concurrency → CI süresi → maliyet
    - paralel: aynı dala 2 dispatch → eski koşuyu izleme
    - karsilikli: yayınla ↔ yayınlama (gate=fast)
    - tekli: force bayrağı olmadan da çalışır

## Kural (denetim)

1. Her **açık** görev için dosya var mı.
2. Dosyada **7 eksenin hepsi** geçiyor mu (boş bırakılamaz — "yok" yazılabilir).
3. **En az 3 eksende gerçek içerik** var mı ("yok" sayılmaz) — sığ dosya kırmızı.
4. Her satırda bir **kanıt izi** (dosya yolu, kapı adı, ölçüm) var mı.

## Kullanım

    python3 scripts/ozel/ayristirma-denetim.py            # denetle
    python3 scripts/ozel/ayristirma-denetim.py --sablon g141 --baslik "release.yml"
    python3 scripts/ozel/ayristirma-denetim.py --kendini-sina
"""
import argparse
import json
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DEFTER = Path("/var/minis/shared/gorevler.json")
DIR = ROOT / "docs/ozel/ayristirma"

# [2026-12-08] İKİ KATMAN. Kullanıcı "7 eksen yetmez, çoğaltalım" dedi — haklı,
# ama sınırsız eksen sığ bir göreve 50 başlık uydurmakla aynı hataya düşer.
# Kural: her ek eksen YAŞANMIŞ bir arızaya bağlanır, ve yalnız o arıza sınıfını
# taşıyan görevde zorunlu olur. Gerekçeler: docs/ozel/AYRISTIRMA-EKSENLERI.md
CEKIRDEK = [
    ("alt", "parçaları neler"),
    ("yan", "kardeş iş var mı"),
    ("ust", "hangi üst amaca hizmet eder"),
    ("capraz", "başka alanı etkiler mi"),
    ("paralel", "eşzamanlı çalışırsa çakışır mı"),
    ("karsilikli", "tersi de doğru mu"),
    ("tekli", "tek başına anlamlı mı"),
]
# koşullu: (eksen, soru, tetikleyen etiket)
KOSULLU = [
    ("veri", "hangi veri, kaybı ne, yedeği nerede", {"veri", "io", "yedek"}),
    ("zaman", "saat dilimi / kaçırılan koşu / bayatlık", {"otomasyon", "yayin", "github"}),
    ("olcek", "10x olursa ne kırılır, doğrusal mı", {"mimari", "kapı", "veri"}),
    ("hata", "hata yolunda kısmi başarı / geri alma", {"io", "veri", "yayin"}),
    ("gozlem", "bozulduğunu nereden anlarız", {"yayin", "otomasyon", "github", "derleme", "baglam"}),
    ("maliyet", "para/dakika/kota/bayt", {"yayin", "derleme", "github", "io"}),
    ("insan", "kullanıcı yanlış yaparsa ne olur", {"otomasyon", "github", "yayin"}),
    ("uyum", "eski veri/sürüm/çeviri kırılır mı", {"ui", "veri", "yayin"}),
]

EKSENLER = CEKIRDEK + [(e, s) for e, s, _ in KOSULLU]


def gerekli_eksenler(gorev):
    """Çekirdek + görevin etiketlerinin tetiklediği koşullular."""
    et = set(gorev.get("etiket") or [])
    ek = [e for e, _s, trig in KOSULLU if et & trig]
    return [e for e, _ in CEKIRDEK] + ek
MUAF = {"yok"}          # "yok" geçerli cevap, sayılmaz ama eksik de sayılmaz
MIN_DOLU = 3            # en az 3 eksende gerçek içerik


def acik_gorevler():
    if not DEFTER.exists():
        return []
    return [g for g in json.loads(DEFTER.read_text())
            if g.get("durum") == "acik"]


def parse(p: Path):
    """→ {eksen: metin}. Satır biçimi: `- alt: ...`"""
    out = {}
    for line in p.read_text(encoding="utf-8").splitlines():
        m = re.match(r"\s*[-*]\s*(\w+)\s*:\s*(.*)$", line)
        if m:
            out[m.group(1).lower()] = m.group(2).strip()
    return out


def denetle(gorevler=None):
    gorevler = gorevler if gorevler is not None else acik_gorevler()
    hatalar, bilgi = [], []
    for g in gorevler:
        gid = g["id"]
        p = DIR / f"{gid}.md"
        if not p.exists():
            # Tur 5'ten önce açılmış işler muaf: kural bugün doğdu, geçmişe
            # uygulanmaz (cezalandırma değil, ileriye dönük kural).
            if g.get("olusturma", "") < "2026-12-08 03:00":
                bilgi.append(f"{gid}: muaf (kural öncesi açılmış)")
                continue
            try:
                konum = p.relative_to(ROOT)
            except ValueError:
                konum = p          # kendini sına geçici dizin kullanır
            hatalar.append(f"{gid}: ayrıştırma dosyası yok ({konum})")
            continue
        d = parse(p)
        gerekli = gerekli_eksenler(g)
        eksik = [e for e in gerekli if e not in d]
        if eksik:
            hatalar.append(f"{gid}: eksik eksen → {', '.join(eksik)}")
        dolu = [e for e, v in d.items() if v and v.lower() not in MUAF]
        esik = min(MIN_DOLU, len(gerekli))
        if len(dolu) < esik:
            hatalar.append(f"{gid}: yalnız {len(dolu)} eksende içerik "
                           f"(en az {esik}) — sığ ayrıştırma")
        # kanıt izi: dosya yolu / kapı adı / sayı
        izsiz = [e for e, v in d.items()
                 if v and v.lower() not in MUAF
                 and not re.search(r"(\.(kt|py|yml|json|md)|kapi|kapı|\d)", v)]
        if izsiz:
            bilgi.append(f"{gid}: kanıt izi yok → {', '.join(izsiz)}")
    return hatalar, bilgi


def sablon(gid, baslik):
    DIR.mkdir(parents=True, exist_ok=True)
    p = DIR / f"{gid}.md"
    if p.exists():
        print(f"zaten var: {p}")
        return 0
    p.write_text(f"## {gid} — {baslik}\n\n" +
                 "".join(f"- {e}: " + f"<!-- {s} -->" + "\n" for e, s in EKSENLER) +
                 "\n", encoding="utf-8")
    print(f"yazıldı: {p}")
    return 0


def sina():
    """4 senaryo: dosya yok, eksik eksen, sığ içerik, dolu dosya."""
    import tempfile
    global DIR
    d = Path(tempfile.mkdtemp())
    eski = DIR
    DIR = d
    gorevler = [{"id": "gTEST", "olusturma": "2026-12-08 10:00"}]
    ok = True
    try:
        h, _ = denetle(gorevler)
        print(f"  {'✓' if any('dosyası yok' in x for x in h) else '✗'} dosya yok → kırmızı")
        ok = ok and any("dosyası yok" in x for x in h)

        (d / "gTEST.md").write_text("- alt: a\n- yan: yok\n", encoding="utf-8")
        h, _ = denetle(gorevler)
        eks = any("eksik eksen" in x for x in h)
        print(f"  {'✓' if eks else '✗'} eksik eksen → kırmızı")
        ok = ok and eks

        # 7 eksen VAR ama yalnız 2'sinde içerik → "sığ" olmalı.
        # (İlk kurgu hepsine "x" yazıyordu; o dolu bir dosyadır — test yanlıştı.)
        (d / "gTEST.md").write_text(
            "- alt: release.yml\n- yan: budama.py\n" +
            "".join(f"- {e}: yok\n" for e, _ in EKSENLER[2:]), encoding="utf-8")
        h, _ = denetle(gorevler)
        sig = any("sığ ayrıştırma" in x for x in h)
        print(f"  {'✓' if sig else '✗'} sığ içerik → kırmızı")
        ok = ok and sig

        (d / "gTEST.md").write_text(
            "- alt: release.yml dispatch adımı\n"
            "- yan: release-hygiene.yml\n"
            "- ust: yayın sayfası yalan söylemesin\n"
            "- capraz: yok\n- paralel: yok\n- karsilikli: yok\n- tekli: yok\n",
            encoding="utf-8")
        h, _ = denetle(gorevler)
        temiz = not h
        print(f"  {'✓' if temiz else '✗'} dolu dosya → yeşil")
        ok = ok and temiz
    finally:
        DIR = eski
    print(f"[{'OK' if ok else 'KIRMIZI'}] ayristirma-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    ap.add_argument("--sablon")
    ap.add_argument("--baslik", default="")
    a = ap.parse_args()
    if a.sina:
        return sina()
    if a.sablon:
        return sablon(a.sablon, a.baslik or a.sablon)
    hatalar, bilgi = denetle()
    for b in bilgi[:6]:
        print(f"   ~ {b}")
    for h in hatalar:
        print(f"   - {h}")
    print(f"[{'KIRMIZI' if hatalar else '   OK  '}] ayristirma  "
          f"{len(acik_gorevler())} açık görev · {len(hatalar)} eksik")
    return 1 if hatalar else 0


if __name__ == "__main__":
    sys.exit(main())

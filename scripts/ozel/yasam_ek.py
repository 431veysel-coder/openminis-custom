#!/usr/bin/env python3
"""yasam_ek.py — yasam.py'nin ikinci yarısı (geçici dosya DEĞİL: yasam.py bunu içe alır).

Buraya taşındı çünkü `yasam.py` tek dosyada 900 satırı aşıyordu ve
`dokunulmaz` dersini kendime uygulamam gerekiyordu: büyüyen dosyaya satır
eklemek yerine yanına yeni dosya açılır.
"""
from __future__ import annotations

import re
import subprocess
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
APP = ROOT / "src/android/app/src/main/java/com/openminis/app"

from yasam_ortak import read, git, tur_bul  # noqa: E402


# ── 15. Kararlar ────────────────────────────────────────────────────────────

def kararlar() -> str:
    metin = read(ROOT / "docs/ozel/KARAR-DEFTERI.md")
    kayitlar = re.split(r"^## ", metin, flags=re.M)[1:]
    s = ["Tek doğruluk kaynağı: `docs/ozel/KARAR-DEFTERI.md`. Buradaki satırlar "
         "**oradan** okunur; karar eklenince bu sayfa kendini yeniler.", "",
         "| No | Tarih | Karar |", "|---|---|---|"]
    for k in kayitlar:
        baslik = k.splitlines()[0].strip()
        m = re.match(r"(K-\d+)\s*·\s*([0-9-]+)\s*·\s*(.+)", baslik)
        if not m:
            continue
        karar = m.group(3).replace("|", "/")
        s.append("| `%s` | %s | %s |" % (m.group(1), m.group(2), karar))
    s += ["", "> **%d karar.** Her kaydın `Geri alma:` satırı olmak zorunda; "
          "geri alınamayan işler karar defterine değil onay akışına gider."
          % (len(kayitlar)), ""]
    return "\n".join(s)


# ── 25. Hata defteri ────────────────────────────────────────────────────────

def hatalar() -> str:
    metin = read(ROOT / "docs/ozel/HATA-DEFTERI.md")
    kayitlar = re.split(r"^## ", metin, flags=re.M)[1:]
    satirlar = []
    kapisiz = 0
    for k in kayitlar:
        baslik = k.splitlines()[0].strip()
        m = re.match(r"(H-\d+)\s*·\s*(.+)", baslik)
        if not m:
            continue
        kapi = re.search(r"\*\*Kapı:\*\*\s*(.+)", k)
        kapi_metni = kapi.group(1).strip().replace("|", "/") if kapi else ""
        if not kapi_metni or "KAPSIZ" in kapi_metni.upper():
            kapisiz += 1
        satirlar.append((m.group(1), m.group(2).replace("|", "/"), kapi_metni or "**KAPSIZ**"))
    s = ["Tek doğruluk kaynağı: `docs/ozel/HATA-DEFTERI.md`. Kural: **her kaydın "
         "bir kapısı olmalı**; kapısı yazılamayan kayıt `KAPSIZ` işaretlenir.", "",
         "| Kayıt | Ad | Onu yakalayan kapı |", "|---|---|---|"]
    for no, ad, kapi in satirlar:
        s.append("| `%s` | %s | %s |" % (no, ad, kapi))
    s += ["", "> **%d kayıt · %d kapsız.** Kapsız sayısı düşmedikçe yeni kayıt "
          "eklemek defteri büyütür, güvenliği değil." % (len(satirlar), kapisiz), ""]
    return "\n".join(s)


# ── 80. Kapılar ─────────────────────────────────────────────────────────────

def _amac(yol: Path) -> str:
    """Betiğin docstring'inden tek satırlık amaç.

    Neden ayrı fonksiyon: ilk denemede shebang (`#!/usr/bin/env python3`)
    yakalanıyordu ve 80 kapının 80'i "!/usr/bin/env python3" diyordu — yani
    sütun dolu görünüp hiçbir şey söylemiyordu.
    """
    if not yol.exists():
        return "—"
    satirlar = read(yol).splitlines()
    icinde = False
    for satir in satirlar:
        s = satir.strip()
        if not icinde:
            if s.startswith("#!/"):
                continue
            if s.startswith('"""'):
                icinde = True
                kalan = s[3:].strip()
                if kalan:
                    return kalan.rstrip('"').strip()
                continue
            if s.startswith("#") and not s.startswith("#!"):
                return s.lstrip("# ").strip()
            continue
        if not s:
            continue
        return s.rstrip('"').strip()
    return "—"


GATE_RE = re.compile(r'^\s{4}"([a-z0-9-]+)":\s*\(\[(.*?)\],\s*(True|False)\)', re.M | re.S)


def kapilar() -> str:
    metin = read(ROOT / "scripts/ozel/kapi.py")
    bulunan = GATE_RE.findall(metin)
    s = ["Tek kayıt noktası: `scripts/ozel/kapi.py` (`GATES`). Her satır bir "
         "kapı: betik, zorunlu mu, neyi yakalıyor.", "",
         "| Kapı | Tür | Betik | Kendini sına | Yakaladığı sınıf |",
         "|---|---|---|---|---|"]
    for ad, komut, zorunlu in bulunan:
        betik = re.search(r'"scripts/ozel/([a-z0-9_-]+\.py)"', komut)
        betik_adi = betik.group(1) if betik else "—"
        yol = ROOT / "scripts/ozel" / betik_adi
        kendini = "var" if yol.exists() and "--kendini-sina" in read(yol) else "yok"
        sinif = _amac(yol)
        sinif = (sinif or "—").replace("|", "/")[:80]
        s.append("| `%s` | %s | `%s` | %s | %s |"
                 % (ad, "zorunlu" if zorunlu == "True" else "uyarı",
                    betik_adi, kendini, sinif))
    zorunlu = sum(1 for _, _, z in bulunan if z == "True")
    s += ["", "> **%d kapı · %d zorunlu · %d uyarı seviyesi.** Uyarı kapısı "
          "kırmızı yansa da push'u durdurmaz; yeni ihlali bildirir."
          % (len(bulunan), zorunlu, len(bulunan) - zorunlu), ""]
    return "\n".join(s)


# ── 85. Açık işler ──────────────────────────────────────────────────────────

def isler() -> str:
    s = []
    metin = read(ROOT / "docs/ozel/SIRADAKI-ISLER.md")
    maddeler = re.findall(r"^###\s+(g\d+)\s+—\s+(.+)$", metin, re.M)
    s += ["## Plan maddeleri (`docs/ozel/SIRADAKI-ISLER.md`)", "",
          "| Madde | Başlık |", "|---|---|"]
    for no, ad in maddeler:
        s.append("| `%s` | %s |" % (no, ad.replace("|", "/")))
    if not maddeler:
        s.append("| — | okunamadı |")

    s += ["", "## GitHub issue'ları (açık)", ""]
    try:
        r = subprocess.run(
            ["gh", "issue", "list", "--state", "open", "--limit", "30",
             "--json", "number,title"],
            capture_output=True, text=True, timeout=45)
        if r.returncode == 0 and r.stdout.strip():
            import json
            issues = json.loads(r.stdout)
            s += ["| # | Başlık |", "|---|---|"]
            for i in issues:
                s.append("| %s | %s |" % (i.get("number"), i.get("title", "").replace("|", "/")))
        else:
            s.append("> **Ölçülmedi:** `gh issue list` yanıt vermedi "
                     "(kimlik/ağ yok ya da issue kapalı).")
    except (OSError, subprocess.SubprocessError, ValueError):
        s.append("> **Ölçülmedi:** `gh` çağrılamadı.")

    s += ["", "## Yayınlanmamış commit'ler", ""]
    etiket = git("tag", "--sort=-creatordate", "--format=%(refname:short)").splitlines()
    if etiket:
        from yasam import kaynak_head
        out = git("log", "%s..%s" % (etiket[0], kaynak_head()),
                  "--pretty=%h %s", "--", "src")
        satirlar = [x for x in out.splitlines() if x.strip()]
        s.append("Son etiket `%s` → **%d commit** dalda." % (etiket[0], len(satirlar)))
        for x in satirlar[:15]:
            s.append("- %s" % x)
    else:
        s.append("> Etiket yok.")
    s.append("")
    return "\n".join(s)


# ── 90. Sağlık ve bağlılık ──────────────────────────────────────────────────

URETILEN_KLASORLER = ("harita", "atlas", "yasam")

def md_dosyalari() -> list[Path]:
    """Elle yazılmış belgeler — **üretilenler hariç**.

    Neden: `docs/yasam/90-SAGLIK.md` kendi üretimini sayarsa her üretimde
    sayılar değişir ve sayfa hiç "taze" olamaz (ölçüldü: ilk hâlde her koşuda
    kırmızı). Üretilen klasörler kendi kapılarında denetlenir; burada yalnız
    **insanın yazdığı** belgelerin sağlığı ölçülür.
    """
    cikti = []
    for p in ROOT.rglob("*.md"):
        if ".git" in p.parts or "node_modules" in p.parts:
            continue
        rel = p.relative_to(ROOT).parts
        if len(rel) > 1 and rel[0] == "docs" and rel[1] in URETILEN_KLASORLER:
            continue
        if "ozel" in rel and "sozlesmeler" in rel:
            continue  # üretilir (scripts/sozlesme_uret.py)
        cikti.append(p)
    return cikti


def son_tarihler() -> dict[str, str]:
    """Her yolun **en son** hangi gün değiştiği — tek git çağrısıyla.

    Neden: 165 belge için ayrı `git log -1 -- <dosya>` çağırmak 165 süreç
    açıyordu (ölçüm: 37 sn, sys 10 sn). Tek geçiş aynı bilgiyi 1 süreçte verir:
    tarih başlıkları yeniden eskiye gelir, ilk görülen tarih en yenidir.
    """
    out = git("log", "--date=short", "--pretty=format:%ad", "--name-only")
    sonuc: dict[str, str] = {}
    tarih = ""
    for satir in out.splitlines():
        satir = satir.strip()
        if not satir:
            continue
        if re.fullmatch(r"\d{4}-\d{2}-\d{2}", satir):
            tarih = satir
            continue
        if satir not in sonuc and tarih:
            sonuc[satir] = tarih
    return sonuc


def saglik() -> str:
    dosyalar = md_dosyalari()
    metinler = {p: read(p) for p in dosyalar}

    # Bağlantı grafiği: her belgeyi hangi belge anıyor?
    # Bağlantı sayılmak için iki biçim yeterli: markdown bağlantısı `[x](yol)`
    # VE tablo/gövde içinde **backtick ile yazılmış yol** (`` `docs/ozel/X.md` ``).
    # İkincisi gerçekten bir yönlendirmedir; sayılmazsa `90-BELGELER` gibi
    # listeler görünmez ve 223 belgenin 155'i yanlışlıkla "yetim" çıkar.
    cozum: dict[str, Path] = {}
    for q in dosyalar:
        cozum[str(q.resolve())] = q
    anan: dict[Path, set[str]] = {p: set() for p in dosyalar}
    for p, metin in metinler.items():
        hedefler = [m.group(1) for m in
                    re.finditer(r"\]\((?!https?:)([^)#]+?)(?:#[^)]*)?\)", metin)]
        # backtick içindeki yollar + çıplak "docs/...md" geçişleri
        hedefler += re.findall(r"`([\w./-]+\.md)`", metin)
        hedefler += re.findall(r"(?<![\w`/])((?:docs|src|scripts|shared)/[\w./-]+\.md)", metin)
        for hedef in hedefler:
            hedef = hedef.strip()
            if not hedef.endswith(".md"):
                continue
            for aday in ((p.parent / hedef).resolve(), (ROOT / hedef).resolve()):
                q = cozum.get(str(aday))
                if q is not None and q != p:
                    anan[q].add(str(p.relative_to(ROOT)))
                    break
    # Arşiv belgeleri bilerek kimseye bağlanmaz (tarihsel kayıt); onları
    # "yetim" diye saymak listeyi gürültüye boğar ve gerçek eksiği gizler.
    arsiv = [p for p in dosyalar if "arsiv" in p.parts]
    kimse_baglamiyor = [p for p in dosyalar
                        if p not in arsiv and not anan[p]
                        and p.name not in ("README.md", "index.md")]

    # Kırık göreli bağlantı
    kirik = []
    for p, metin in metinler.items():
        for m in re.finditer(r"\]\((?!https?:|minis:|#)([^)]+)\)", metin):
            hedef = m.group(1).split("#")[0].strip()
            if not hedef:
                continue
            if not (p.parent / hedef).exists():
                kirik.append((p.relative_to(ROOT), hedef))

    # Bayat: son 90 günde commit'te değişmemiş
    tarihler = son_tarihler()
    bayat = []
    for p in dosyalar:
        rel = str(p.relative_to(ROOT))
        son = tarihler.get(rel, "")
        if not son:
            bayat.append((rel, "git geçmişi yok"))
            continue
        yil, ay, gun = (int(x) for x in son.split("-"))
        import datetime
        yas = (datetime.date.today() - datetime.date(yil, ay, gun)).days
        if yas > 90:
            bayat.append((rel, "%d gün" % yas))

    s = ["## Belge sağlığı", "",
         "| Ölçüm | Değer |", "|---|---|",
         "| Markdown belgesi | %d |" % len(dosyalar),
         "| Kimse bağlantı vermiyor (yetim) | %d |" % len(kimse_baglamiyor),
         "| Arşiv belgesi (kasıtlı yetim) | %d |" % len(arsiv),
         "| Kırık göreli bağlantı | %d |" % len(kirik),
         "| 90 gündür güncellenmeyen | %d |" % len(bayat),
         "| Üretilen sayfa (bu klasörler hariç tutuldu) | %d |"
         % sum(1 for d in URETILEN_KLASORLER for _ in (ROOT / "docs" / d).glob("*.md"))]

    s += ["", "### Kırık bağlantılar", ""]
    if kirik:
        s += ["| Dosya | Hedef |", "|---|---|"]
        for p, h in kirik[:20]:
            s.append("| `%s` | `%s` |" % (p, h))
        if len(kirik) > 20:
            s.append("| … | %d tane daha |" % (len(kirik) - 20))
    else:
        s.append("Kırık göreli bağlantı yok.")

    s += ["", "### Yetim belgeler (hiçbir yerden bağlantı yok)", ""]
    if kimse_baglamiyor:
        for p in sorted(kimse_baglamiyor)[:25]:
            s.append("- `%s`" % p.relative_to(ROOT))
        if len(kimse_baglamiyor) > 25:
            s.append("- … %d tane daha" % (len(kimse_baglamiyor) - 25))
    else:
        s.append("Yetim belge yok.")

    s += ["", "### 90 gündür değişmemiş (ilk 25)", ""]
    for rel, yas in sorted(bayat, key=lambda x: x[0])[:25]:
        s.append("- `%s` — %s" % (rel, yas))

    s += ["", "> **Yetim = bağlılık yok.** Bir belge hiçbir yerden bağlanmıyorsa "
          "onu okuyacak kişi de yok. Bu liste her üretimde kısalıyorsa depo "
          "kendini topluyor demektir.", ""]
    return "\n".join(s)

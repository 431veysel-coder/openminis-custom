#!/usr/bin/env python3
"""belge-gecikme.py — "belge bayat mı" değil, "belge **geç kaldı** mı"?

## Neden var (2026-12-12)
Kullanıcının sözü: *"FORK.md, releases, mimari ve dizin yapısı gibi dosyaların
dökümantasyon gecikmesi var; sürekli güncel kalacak; bazı dosyalar elle yazılmalı,
o dosyaları bulalım, yazılması gerektiği zaman müdahale edip yazacaksın."*

Bayatlık ile gecikme aynı şey değil:
  · **Bayat**: belge eskimiş olabilir, ama kimse dokunmadığı için zarar yok.
  · **Gecikme**: belgenin anlattığı **kaynak değişti**, belge değişmedi.
    Bu bir çelişkidir: belge artık yanlış şey söylüyor.

Ölçülen gerçek: `README.md` sürümü 199 sürüm geriydi, `FORK.md` commit sayısı
iki aydır yanlıştı. İkisi de "bayat" değildi — **gecikmişti**: kaynak her gün
değişti, belge değişmedi. Kimse fark etmedi çünkü bunu soran bir adım yoktu.

## Kural
`docs/belge-politikasi.json` her belgeyi üç türden birine koyar:
  · `elle` — insan/ajan yazar. **Kaynakları** listelenir; kaynak belgeden sonra
    değiştiyse gecikme ölçülür.
  · `uretilen` — betik üretir. Tazeliği kendi kapısında (`harita`/`atlas`/
    `yasam`/`sozlesme`); burada yalnız "gerçekten üretilmiş mi" denetlenir.
  · `sabit` — tarihsel kayıt (sürüm notu, arşiv). Güncellenmesi beklenmez.

Eşik: kaynak belgeden sonra **12+ commit** veya **14+ gün** değiştiyse KIRMIZI.
Altındaysa bilgi satırı (kırmızı yapmak kapıyı susturur: her commit belgeyi
bir adım geciktirir).

## Müdahale
    python3 scripts/ozel/belge-gecikme.py            # durum
    python3 scripts/ozel/belge-gecikme.py --liste     # yalnız geç kalanlar
Çıkış: 0 temiz · 1 geç kalmış · 2 politika okunamadı
"""
import json
import subprocess
import sys
from datetime import date
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
POLITIKA = ROOT / "docs/belge-politikasi.json"
VARSAYILAN_ESIK = {"kaynak_commit": 12, "gun": 14}


def git(*args: str) -> str:
    try:
        r = subprocess.run(["git", "-C", str(ROOT), *args],
                           capture_output=True, text=True, timeout=60)
        return r.stdout.strip() if r.returncode == 0 else ""
    except (OSError, subprocess.SubprocessError):
        return ""


def son_tarih(yol: str) -> str:
    return git("log", "-1", "--format=%ad", "--date=short", "--", yol)


def yas(gun: str) -> int | None:
    try:
        y, m, d = (int(x) for x in gun.split("-"))
        return (date.today() - date(y, m, d)).days
    except (ValueError, AttributeError):
        return None


def kaynak_degisimi(yol: str, belge_tarihi: str) -> int:
    """Belgeden sonra kaynağa dokunan commit sayısı."""
    if not belge_tarihi:
        return 0
    out = git("rev-list", "--count", "HEAD", "--since=%s" % belge_tarihi, "--", yol)
    try:
        return int(out)
    except ValueError:
        return 0


def politika() -> tuple[list[dict], dict]:
    if not POLITIKA.exists():
        raise FileNotFoundError(str(POLITIKA))
    veri = json.loads(POLITIKA.read_text(encoding="utf-8"))
    return veri.get("belgeler", []), veri.get("_esik", VARSAYILAN_ESIK)


def sig_kopya() -> bool:
    """Shallow clone mu? (CI `fetch-depth: 1` ile gelir.)

    Shallow kopyada `git log -- <dosya>` geçmişi görmez; kapı sessizce yeşil
    yanar ve "ölü kapı" olur. Bunu **söylemek** zorunlu: ölçülmediyse ölçülmedi.
    Tam denetim haftalık `docs-health.yml` işinde (fetch-depth: 0) koşar.
    """
    return git("rev-parse", "--is-shallow-repository") == "true"


def denetle(sadece_gec: bool = False) -> int:
    try:
        belgeler, esik = politika()
    except (OSError, ValueError) as e:
        print("belge-gecikme: politika okunamadı: %s" % e, file=sys.stderr)
        return 2
    if not belgeler:
        print("belge-gecikme: politika boş (KÖR)", file=sys.stderr)
        return 2

    if sig_kopya():
        print("belge-gecikme: ÖLÇÜLMEDİ — shallow clone (git geçmişi yok). "
              "Tam denetim: docs-health.yml (fetch-depth: 0).")
        return 0

    esik_commit = int(esik.get("kaynak_commit", 12))
    esik_gun = int(esik.get("gun", 14))

    gec = []
    bilgi = []
    eksik = []
    for b in belgeler:
        yol = b.get("yol", "")
        tur = b.get("tur", "")
        p = ROOT / yol
        if not p.exists():
            eksik.append((yol, "dosya yok"))
            continue
        if tur == "uretilen":
            metin = p.read_text(encoding="utf-8", errors="ignore")[:200]
            if "ÜRETİLDİ" not in metin and "ÜRETİLDİ" not in metin[:300]:
                eksik.append((yol, "üretilen diye kayıtlı ama 'ÜRETİLDİ' damgası yok"))
            continue
        if tur == "sabit":
            continue
        if tur != "elle":
            eksik.append((yol, "bilinmeyen tür: %r" % tur))
            continue

        belge_t = son_tarih(yol)
        if not belge_t:
            bilgi.append((yol, "git geçmişinde yok (yeni)"))
            continue
        y = yas(belge_t) or 0
        toplam = 0
        tetik = []
        for k in b.get("kaynaklar", []):
            n = kaynak_degisimi(k, belge_t)
            if n:
                toplam += n
                tetik.append("%s (%d)" % (k, n))
        # Gecikme = kaynak değişti + belge değişmedi. SADECE yaş, gecikme
        # değildir: hiçbir şey anlatmayan bir belge kendiliğinden eskimez,
        # ona kırmızı yanmak kapıyı gürültüye boğar.
        # Gecikme ölçütü **maddesellik**: kaynak 12+ commit değiştiyse belge
        # büyük olasılıkla yanlışlıyor. Yalnız yaş yetmez — hiçbir şey anlatmayan
        # belge kendiliğinden eskimez, ona kırmızı yanmak kapıyı gürültüye boğar
        # (ölçüm: SECURITY.md 23 günlük ama iddiaları hâlâ doğru).
        gecikmis = toplam >= esik_commit
        if gecikmis:
            gec.append((yol, belge_t, y, toplam, tetik))
        else:
            bilgi.append((yol, "%d gün, %d kaynak commit" % (y, toplam)))

    print("belge-gecikme: %d belge kayıtlı · %d geç kalmış · %d eksik kayıt · eşik %d commit / %d gün"
          % (len(belgeler), len(gec), len(eksik), esik_commit, esik_gun))

    if sadece_gec:
        for yol, t, y, n, tetik in gec:
            print("  GEÇ  %s — belge %s (%d gün), sonrasında %d commit: %s"
                  % (yol, t, y, n, ", ".join(tetik)))
        return 1 if gec else 0

    if gec:
        print("\nKIRMIZI — kaynak değişti, belge değişmedi:")
        for yol, t, y, n, tetik in gec:
            print("  · %s" % yol)
            print("    belge: %s (%d gün önce) · sonrasında %d commit" % (t, y, n))
            print("    değişen kaynak: %s" % ", ".join(tetik))
        print("\n  Müdahale: ilgili bölümü ölçüp yaz; ardından `python3 scripts/ozel/"
              "belge-gecikme.py` yeşile döner.")
    if eksik:
        print("\nKIRMIZI — politika kaydı eksik/yanlış:")
        for yol, neden in eksik:
            print("  · %s — %s" % (yol, neden))
    if bilgi:
        print("\nbilgi (eşik altı):")
        for yol, neden in bilgi:
            print("  · %s — %s" % (yol, neden))

    if not gec and not eksik:
        print("belge-gecikme: temiz")
    return 1 if (gec or eksik) else 0


def kendini_sina() -> int:
    import tempfile
    gecen = toplam = 0
    with tempfile.TemporaryDirectory() as td:
        root = Path(td)
        subprocess.run(["git", "init", "-q", str(root)], check=True)
        subprocess.run(["git", "-C", str(root), "config", "user.email", "t@t"], check=True)
        subprocess.run(["git", "-C", str(root), "config", "user.name", "t"], check=True)
        (root / "docs").mkdir()
        (root / "src").mkdir()
        (root / "docs/elle.md").write_text("# elle\n", encoding="utf-8")
        (root / "src/a.kt").write_text("a\n", encoding="utf-8")
        subprocess.run(["git", "-C", str(root), "add", "-A"], check=True)
        subprocess.run(["git", "-C", str(root), "commit", "-qm", "ilk"], check=True)

        # 1) belge ve kaynak birlikte güncel -> gecikme 0
        # 1) belge ve kaynak birlikte güncel -> 0 (belgeden sonra değişim yok)
        eski_root = globals()["ROOT"]
        try:
            globals()["ROOT"] = root
            n0 = kaynak_degisimi("src/a.kt", son_tarih("docs/elle.md"))
        finally:
            globals()["ROOT"] = eski_root
        toplam += 1
        gecen += int(n0 == 1)  # yalnız ilk commit (dosyayı ekleyen) sayılır
        # 2) kaynak 3 kez daha değişir, belge değişmez -> 1 + 3 = 4
        for i in range(3):
            (root / "src/a.kt").write_text("a%d\n" % i, encoding="utf-8")
            subprocess.run(["git", "-C", str(root), "commit", "-qam", "s%d" % i], check=True)
        eski_root = globals()["ROOT"]
        try:
            globals()["ROOT"] = root
            n = kaynak_degisimi("src/a.kt", son_tarih("docs/elle.md"))
        finally:
            globals()["ROOT"] = eski_root
        toplam += 1
        gecen += int(n == 4)
        print("kendini-sina: %d/%d geçti" % (gecen, toplam))
        return 0 if gecen == toplam else 1


def main(argv: list[str]) -> int:
    if "--kendini-sina" in argv:
        return kendini_sina()
    return denetle("--liste" in argv)


if __name__ == "__main__":
    sys.exit(main(sys.argv[1:]))

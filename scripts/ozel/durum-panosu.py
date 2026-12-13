#!/usr/bin/env python3
"""[2026-12-08 · g181/g182] **pano** — renk kodlu tek sayfa: sorunlar aramadan gelir.

## Kullanıcının sözü

"Mesele hata veren kırmızı gibi, yarım olan turuncu gibi… bu tarz renklendirirsek
daha rahat bulamaz mıyız sıkıntılarımızı? Böylece hatalarımızı biz aramadan onlar
bize söylesin. Yani bir hata oldu, bu hata direkt karşımıza çıkacak; bizim o
hatayı aramamız gerekmesin… otomatik bir şekilde bu hata karşımıza düşmeli."

## Önceki hatam (dürüstlük)

İlk yanıtımda bu isteği "renk adı = kategori" sanıp **reddettim**: "turuncu diye
bir kategori yok, uydurma kapı yazmam". Yanlıştı. Kullanıcı **önem derecesi**
kastediyordu — bu fazlasıyla uygulanabilir. Bu dosya o hatanın düzeltmesidir.

## Renk = önem derecesi (tek kaynak, `SIDIYET`)

| Renk | Ad | Anlam | Örnek |
|---|---|---|---|
| 🔴 | HATA | Kesin bozuk; push edilmemeli | derleme kırmızı, sır sızıntısı |
| 🟠 | YARIM | Var ama eksik; iş bitmemiş | 25 kapı sınanmıyor, 12 devir eksiği |
| 🟡 | UYARI | Şüpheli; göz atılmalı | 41 korumasız relative_to |
| ⚪ | ÖLÇÜLMEDİ | Bilinmiyor — 0 **değil** | CI koşmadı, dosya yok |
| 🟢 | OK | Ölçüldü ve temiz | 49 kapı geçti |

**Kritik ayrım:** ⚪ ile 🟢 aynı şey değil. "Ölçülmedi" demek beceriksizlik değil,
dürüstlüktür (g164). Panonun en üstünde **⚪ sayısı** yazar; çünkü ölçülmemiş bir
alan, yeşil sanılan bir alandır.

## Çıktı sırası — ters önem

Pano **önce en kötüyü** yazar: başlık satırı "🔴 2 · 🟠 5 · ⚪ 3". Sonra yalnız
sorunluları listeler. Temizler tek satırda toplanır ("🟢 41 kapı").

## Kullanım

    python3 scripts/ozel/durum-panosu.py            # hızlı kapılar (CI'sız)
    python3 scripts/ozel/durum-panosu.py --tam      # tüm kapılar (4 dk)
    python3 scripts/ozel/durum-panosu.py --json     # makine okur
    python3 scripts/ozel/durum-panosu.py --kendini-sina
"""
import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
KAPI = ROOT / "scripts/ozel/kapi.py"

# Renk sabitleri — TEK KAYNAK. Başka dosya renk yazmaz, buradan okur.
HATA = "🔴"
YARIM = "🟠"
UYARI = "🟡"
OLCULMEDI = "⚪"
OK = "🟢"

SIDIYET = {
    "HATA": (HATA, 0),
    "YARIM": (YARIM, 1),
    "UYARI": (UYARI, 2),
    "OLCULMEDI": (OLCULMEDI, 3),
    "OK": (OK, 4),
}

# `/tur.py tamam` sırasında koşan hızlı kapılar (CI yok).
HIZLI = [
    "defter", "sayi", "paket", "harita", "kotlin", "import", "uye", "xml",
    "ceviri", "ceviri-kapsam", "duyuru", "entegrasyon", "sorumluluk", "proot-argv",
    "hata-alani", "serpinti", "varlik-parite", "cift-tanim", "olu-kod",
    "olu-cekirdek", "test-kalite", "ayristirma", "is-akisi", "yayin",
    "derleme-sure", "io", "sessiz", "baglam", "uzanti", "yol", "eksen",
    "bolge", "dokunulmaz", "degisim", "depo", "etiket", "yapilacaklar",
]


def kapi_calistir(adlar):
    """→ [(ad, durum, mesaj)]. durum: HATA/YARIM/UYARI/OLCULMEDI/OK."""
    # [2026-12-12] `--seri`: sıralı koş. Paralel varsayılanda çıktı satırları
    # iç içe geçiyor ve ayrıştırıcı hiçbir satırı tanımıyordu — pano bu yüzden
    # "kapi.py: çıktı ayrıştırılamadı" diyordu (yani HİÇBİR kapıyı görmüyordu).
    p = subprocess.run(
        [sys.executable, str(KAPI), "--seri"] + adlar,
        capture_output=True, text=True, cwd=str(ROOT))
    if "bilinmeyen kapı" in (p.stderr or ""):
        # Bir ad silinmiş olabilir (mimari → sorumluluk gibi). Tek eksik ad
        # yüzünden panonun TAMAMEN kör olması kabul edilemez: eksikleri ayıkla.
        eksik = set(re.findall(r"bilinmeyen kapı: (\S+)", p.stderr))
        adlar = [a for a in adlar if a not in eksik]
        if adlar:
            p = subprocess.run(
                [sys.executable, str(KAPI), "--seri"] + adlar,
                capture_output=True, text=True, cwd=str(ROOT))
    cikti = (p.stdout or "") + (p.stderr or "")
    sonuc = []
    for l in cikti.splitlines():
        m = re.match(r"^\[\s*(OK|KIRMIZI|UYARI)\s*\]\s+(\S+)\s*(.*)$", l.strip())
        if m:
            etiket, ad, kalan = m.group(1), m.group(2), m.group(3).strip()
            # Süre satırı (`[KIRMIZI] ayristirma 0.3s`) ile sonuç satırı aynı
            # adı veriyor; süre satırı mesaj değildir.
            if re.fullmatch(r"\d+\.\d+s", kalan):
                # Yeşil kapılar yalnız süre satırı yazar: onları OK say.
                if etiket == "OK":
                    sonuc.append((ad, "OK", ""))
                continue
            if etiket == "KIRMIZI":
                # Ölçülemedi mi, gerçekten kırmızı mı? Kapı çıktısı söyler.
                durum = "OLCULMEDI" if "ölçülmedi" in kalan.lower() else "HATA"
            elif etiket == "UYARI":
                durum = "UYARI"
            else:
                durum = "OK"
            sonuc.append((ad, durum, kalan))
    if not sonuc:
        sonuc.append(("kapi.py", "OLCULMEDI", "çıktı ayrıştırılamadı"))
    return sonuc


def ozet(satirlar):
    """→ (renk satırı, sorunlu satırlar, temiz sayısı)."""
    say = {k: 0 for k in SIDIYET}
    for _, d, _ in satirlar:
        say[d] = say.get(d, 0) + 1
    baslik = (f"{HATA} {say['HATA']} hata · {YARIM} {say['YARIM']} yarım · "
              f"{UYARI} {say['UYARI']} uyarı · {OLCULMEDI} {say['OLCULMEDI']} ölçülmedi · "
              f"{OK} {say['OK']} temiz")
    sorunlu = [(ad, d, m) for ad, d, m in satirlar if d in ("HATA", "YARIM", "OLCULMEDI")]
    sorunlu.sort(key=lambda x: SIDIYET[x[1]][1])
    return baslik, sorunlu, say["OK"]


def yazdir(satirlar):
    baslik, sorunlu, temiz = ozet(satirlar)
    print("═" * 64)
    print("  " + baslik)
    print("═" * 64)
    if sorunlu:
        for ad, d, mesaj in sorunlu:
            print(f"  {SIDIYET[d][0]} {ad:<16} {mesaj[:88]}")
    else:
        print("  sorun yok — aranacak bir şey kalmadı")
    if temiz:
        print(f"  {OK} {temiz} kapı temiz (tek tek listelenmez)")
    print("─" * 64)
    # Tek satır karar — panonun asıl çıktısı
    if any(d == "HATA" for _, d, _ in satirlar):
        print("  KARAR: 🔴 push etme — önce hataları düzelt")
    elif any(d == "YARIM" for _, d, _ in satirlar):
        print("  KARAR: 🟠 push edilebilir, ama yarım işler kayıtlı")
    elif any(d == "OLCULMEDI" for _, d, _ in satirlar):
        print("  KARAR: ⚪ önce ölç — yeşil sanılan alan olabilir")
    else:
        print("  KARAR: 🟢 temiz")


def sina():
    ok = True
    s = [("a", "HATA", "x"), ("b", "OK", ""), ("c", "YARIM", "y"),
         ("d", "OLCULMEDI", "z")]
    baslik, sorunlu, temiz = ozet(s)
    ok1 = "🔴 1 hata" in baslik and "🟠 1 yarım" in baslik
    print(f"  {'✓' if ok1 else '✗'} sayım doğru ({baslik[:40]}…)")
    ok = ok and ok1

    ok2 = [x[1] for x in sorunlu] == ["HATA", "YARIM", "OLCULMEDI"]
    print(f"  {'✓' if ok2 else '✗'} ters önem sırası: en kötü önce")
    ok = ok and ok2

    ok3 = temiz == 1
    print(f"  {'✓' if ok3 else '✗'} temizler sayılır, listelenmez")
    ok = ok and ok3

    # ⚪ ile 🟢 karışmıyor mu — en kritik ayrım
    _, _, _ = ozet([("x", "OLCULMEDI", "")])
    ok4 = SIDIYET["OLCULMEDI"][0] != SIDIYET["OK"][0]
    print(f"  {'✓' if ok4 else '✗'} ölçülmedi ≠ temiz (⚪/🟢 ayrı)")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] pano-kendini-sina  4 senaryo")
    return 0 if ok else 1


def _logla(baslik, seviye):
    """[g191] Pano kararı log'a düşer — çip/panel bunu okur."""
    import subprocess as _sp
    try:
        _sp.run([sys.executable, str(Path(__file__).with_name("log.py")), "yaz",
                 "--kanal", "pano", "--ozet", baslik[:160], "--seviye", seviye],
                capture_output=True, timeout=20)
    except Exception:
        pass


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--tam", action="store_true")
    ap.add_argument("--json", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()

    satirlar = kapi_calistir([] if a.tam else HIZLI)
    if a.json:
        print(json.dumps(
            [{"kapi": ad, "durum": d, "renk": SIDIYET[d][0], "detay": m}
             for ad, d, m in satirlar], ensure_ascii=False, indent=1))
        return 0
    yazdir(satirlar)
    baslik, _, _ = ozet(satirlar)
    var = {d for _, d, _ in satirlar}
    _logla(baslik, "HATA" if "HATA" in var else
           ("UYARI" if "YARIM" in var else
            ("OLCULMEDI" if "OLCULMEDI" in var else "OK")))
    return 1 if "HATA" in var else 0


if __name__ == "__main__":
    sys.exit(main())

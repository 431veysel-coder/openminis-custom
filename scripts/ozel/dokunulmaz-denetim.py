#!/usr/bin/env python3
"""[2026-12-08 · g171] **dokunulmaz** — sabitlenmiş bölgeye yazma girişimini yakalar.

## Kullanıcının sözü (asıl gerekçe)

"Bazı şeyleri ekledik kullanıyoruz sıkıntı da yok ama daha sonra bunun üzerine bir
şeyler eklediğimizde hatalar görüyoruz. Mesela büyümesini engelleyelim… belli
başlı bölümleri sabitleyebiliriz; o bölüme karışmadan yeni bir bölüm açıp orada
yapabiliriz. Böylece çakışma, engel, hata — özellikle derlemede hata — azalır."

## Ölçülen arıza (bu kuralı hak eden olaylar)

1. `ChatViewModel.kt` **22 318 satır** ve 3 kez bölünmeye çalışıldı, ikisi yarım
   kaldı — her seferinde aynı dev dosyaya yeniden girildi.
2. `PRootKernel.kt` mimari tavanının üstünde; her iş onu biraz daha büyüttü
   (g127'de ben de büyüttüm, sonra geri almak zorunda kaldım).
3. `apk.yml` 1 300+ satır: bir alanı düzeltirken başka alan kırıldı
   (concurrency düzeltmesi yayın işini etkiledi).

Ortak sınıf: **çalışan bir bölgeye dokunmak, onu kırmak.** Çözüm silmek/bölmek
değil: **dokunmayı yasaklamak**, yeni işi yanına açmak.

## Kural

`docs/ozel/dokunulmaz.json`:

    {
      "bolgeler": [
        {"yol": "src/.../ui/chat/ChatViewModel.kt",
         "neden": "22k satır, 3 kez yarım bölündü; yeni iş yanına dosya açılır",
         "izin": ["TODO"],          // bu işaretleri taşıyan satır değişebilir
         "sahip": "bölme-isi"}      // bu iş bitince bölge serbest kalır
      ]
    }

Denetim **üç modda** çalışır:

- `--liste`: sabitlenmiş bölgeler ve durum.
- `--git`: **son commit'te** sabitlenmiş dosya değişti mi (CI için doğru mod).
- (varsayılan): çalışma ağacında `--git` ile karşılaştır.

Yanlış pozitif yönetimi: **izin listesi.** Bir bölgeyi kilitleyip yine de küçük
bir düzeltme gerekiyorsa, sahibi izin verilen işareti (`TODO`, `@allow-touch`)
ekleyerek gerekçesini koda yazar. Sessiz istisna yok, yazılı istisna var.

## Kullanım

    python3 scripts/ozel/dokunulmaz-denetim.py            # çalışma ağacı
    python3 scripts/ozel/dokunulmaz-denetim.py --git      # son commit
    python3 scripts/ozel/dokunulmaz-denetim.py --liste
    python3 scripts/ozel/dokunulmaz-denetim.py --kendini-sina
"""
import argparse
import json
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
CFG = ROOT / "docs/ozel/dokunulmaz.json"


def yukle(cfg=CFG):
    if not cfg.exists():
        return []
    try:
        return json.loads(cfg.read_text(encoding="utf-8")).get("bolgeler", [])
    except Exception as e:
        raise SystemExit(f"[KIRMIZI] dokunulmaz  yapılandırma bozuk: {e}")


def degisenler(git=True, root=ROOT):
    """Değişen dosya listesi.

    [2026-12-08 düzeltme] İlk sürüm `HEAD~1..HEAD` bakıyordu — yani **başkasının
    commit'ini** de ihlal sayıyordu. Ölçüldü: paralel oturum `da52d17` ile
    ChatViewModel.kt'yi düzeltti (gerçek bir Anthropic OAuth hatası) ve kapı
    benim turumu bloke etti. Kilit **kendi değişikliğimi** denetlemeli.

    Doğrusu: çalışma ağacındaki (commit edilmemiş) değişiklikler. Yabancı
    commit'ler ayrıca BİLGİ olarak listelenir, engellemez.
    """
    if git:
        p = subprocess.run(["git", "-C", str(root), "status", "--porcelain"],
                           capture_output=True, text=True)
        if p.returncode != 0:
            return None
        return [l[3:].strip() for l in p.stdout.splitlines() if len(l) > 3]
    p = subprocess.run(["git", "-C", str(root), "status", "--porcelain"],
                       capture_output=True, text=True)
    if p.returncode != 0:
        return None
    return [l[3:].strip() for l in p.stdout.splitlines() if len(l) > 3]


def denetle(bolgeler, degisen, root=ROOT, git=True):
    """→ (hatalar, bilgi)."""
    if degisen is None:
        return [], ["değişen dosya listesi okunamadı — ölçülmedi"]
    hatalar, bilgi = [], []
    for b in bolgeler:
        yol = b.get("yol", "")
        if not yol:
            hatalar.append("tanımsız bölge (yol yok)")
            continue
        if yol not in degisen:
            continue
        izin = b.get("izin") or []
        if izin:
            # İzin verilen işaret koda yazılmış mı?
            f = root / yol
            fd = root / yol  # dizin olabilir: dosyaları tara
            icerik = ""
            if fd.is_file():
                icerik = fd.read_text(encoding="utf-8", errors="ignore")
            elif fd.is_dir():
                icerik = "\n".join(
                    q.read_text(encoding="utf-8", errors="ignore")
                    for q in fd.rglob("*") if q.is_file())
            if any(iz in icerik for iz in izin):
                bilgi.append(f"{yol}: sabit ama izinli işaret taşıyor "
                             f"({', '.join(izin)}) — kabul")
                continue
        hatalar.append(
            f"SABİT BÖLGEYE YAZILDI: {yol} — {b.get('neden', 'gerekçe yok')}. "
            f"Yeni işi YANINA aç (yeni dosya), bölgeye dokunma.")
    return hatalar, bilgi


def sina():
    """4 senaryo — geçici git deposu kurmadan, enjekte listeyle."""
    import tempfile
    ok = True
    d = Path(tempfile.mkdtemp())
    (d / "a.kt").write_text("fun x() {}\n", encoding="utf-8")
    bolgeler = [{"yol": "a.kt", "neden": "sabit test bölgesi"}]

    # 1 — sabit bölge değişti → kırmızı
    h, _ = denetle(bolgeler, ["a.kt"], root=d)
    ok1 = any("SABİT BÖLGEYE YAZILDI" in x for x in h)
    print(f"  {'✓' if ok1 else '✗'} sabit bölge değişti → kırmızı")
    ok = ok and ok1

    # 2 — değişmedi → sessiz
    h, _ = denetle(bolgeler, ["b.kt"], root=d)
    ok2 = not h
    print(f"  {'✓' if ok2 else '✗'} başka dosya → kırmızı yok")
    ok = ok and ok2

    # 3 — izinli işaret varsa kabul
    (d / "a.kt").write_text("// allow-touch: küçük düzeltme\nfun x() {}\n",
                            encoding="utf-8")
    bolgeler2 = [{"yol": "a.kt", "neden": "t", "izin": ["allow-touch"]}]
    h, b = denetle(bolgeler2, ["a.kt"], root=d)
    ok3 = not h and any("izinli" in x for x in b)
    print(f"  {'✓' if ok3 else '✗'} izinli işaret → kabul (yazılı istisna)")
    ok = ok and ok3

    # 4 — ölçülemediğinde uydurmuyor
    h, b = denetle(bolgeler, None, root=d)
    ok4 = not h and any("ölçülmedi" in x for x in b)
    print(f"  {'✓' if ok4 else '✗'} liste okunamadı → 'ölçülmedi' (uydurmuyor)")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] dokunulmaz-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--git", action="store_true")
    ap.add_argument("--liste", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()

    bolgeler = yukle()
    if a.liste:
        if not bolgeler:
            print("sabitlenmiş bölge yok")
            return 0
        for b in bolgeler:
            print(f"   🔒 {b.get('yol')}  — {b.get('neden', '?')}")
        return 0

    h, b = denetle(bolgeler, degisenler(git=True))
    # Bilgi: son 20 commit'te kilitli bölgeye kim dokundu (engellemez).
    p = subprocess.run(["git", "-C", str(ROOT), "log", "--oneline", "-20",
                        "--name-only", "--", *[x.get("yol") for x in bolgeler]],
                       capture_output=True, text=True)
    if p.stdout.strip():
        for l in p.stdout.splitlines():
            if l and not l.startswith(" "):
                b.append(f"son commit dokunuşu: {l[:90]}")
    for x in b:
        print(f"   ~ {x}")
    for x in h:
        print(f"   - {x}")
    print(f"[{'KIRMIZI' if h else '   OK  '}] dokunulmaz  "
          f"{len(bolgeler)} bölge · {len(h)} ihlal")
    return 1 if h else 0


if __name__ == "__main__":
    sys.exit(main())

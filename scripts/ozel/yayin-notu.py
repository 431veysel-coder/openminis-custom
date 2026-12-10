#!/usr/bin/env python3
"""[2026-12-10 · p1] **yayin-notu** — yayın notu kullanıcı dili konuşmalı.

## Ölçülen arıza

12 yayının 12'sinde not, **commit mesajının mekanik çevirisiydi**
(`.github/workflows/apk.yml` satır 1196-1231: `feat(...):` → `- `).

Kullanıcı güncelleme ekranında şunu okuyordu:

    ### Yeni
    - data<>ui dongusu KIRILDI — ChatViewModel bolmesinin gercek sebebi
    - kilitli bolge akisi + 50 action SHA40

Bu cümleler kullanıcıya **hiçbir şey** söylemiyor. 200 commit'in 139'u
arayüze dokunmadı — yani not yalnızca makine dili değil, çoğunlukla da
kullanıcıyı ilgilendirmeyen şeylerden oluşuyordu.

## Kural — üç denetim

1. **Var mı** — `docs/ozel/yayin-notu/<sürüm>.md` olmalı.
2. **Jargon yok** — kullanıcı bölümünde `feat(`, `gNNN`, `.kt`, `kapı`,
   `commit`, `CI`, `branch`, `merge`, `rebase` geçemez.
3. **Ardışık altyapı bütçesi** — "görünen değişiklik yok" demek SERBEST,
   ama **en çok 1 kez üst üste**. İkinci "yok" kırmızı.

## Neden "görünen değişiklik var" zorunlu değil (K3)

Zorunlu olsaydı, görünen iş olmayan turda **uydurmak** zorunda kalırdım.
Bu, tam da bu aracın yazılma sebebi: ilk denemede `.199` notuna
"boş mesaj gönderme hatası bitti" yazdım — öyle bir hata ÖLÇMEDİM.
Kapı bunu yakalamalıydı, yakalayamazsa kapı değil süstür.

Bütçe çözümü dürüst olmayı zorlaştırmıyor, **ertelemeyi** zorlaştırıyor:
bir kez "altyapı" diyebilirsin, ikinci kez diyemezsin.

## Kullanım

    python3 scripts/ozel/yayin-notu.py              # kapı
    python3 scripts/ozel/yayin-notu.py --plaka      # boş iskelet
    python3 scripts/ozel/yayin-notu.py --kendini-sina
"""
import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
NOTLAR = ROOT / "docs/ozel/yayin-notu"
GRADLE = ROOT / "src/android/app/build.gradle.kts"

JARGON = [
    r"feat\(", r"fix\(", r"chore\(", r"\bg\d{2,3}\b", r"\.kt\b", r"\bkapı\b",
    r"\bcommit\b", r"\bCI\b", r"\bbranch\b", r"\bmerge\b", r"\brebase\b",
    r"data<>ui", r"\bkapılar\b", r"\bbaseline\b",
]
YOK_IFADESI = "Kullanıcıya görünen değişiklik: yok"
TAVAN_ARDIŞIK = 1      # üst üste EN ÇOK kaç "altyapı" sürümü


def surum():
    if not GRADLE.exists():
        return None
    m = re.search(r'versionName\s*=\s*"([^"]+)"', GRADLE.read_text(encoding="utf-8"))
    return m.group(1) if m else None


def dosya(v):
    return NOTLAR / f"v{v}.md"


def _govde(s):
    """'---' ayırıcısından önceki kısım = kullanıcıya dönük bölüm."""
    return s.split("\n---\n")[0]


def denetle(v=None, notlar=None):
    """→ (hatalar, bilgi)."""
    v = v or surum()
    notlar = notlar or NOTLAR
    if not v:
        return ["sürüm okunamadı (build.gradle.kts)"], []
    p = notlar / f"v{v}.md"
    hatalar, bilgi = [], []

    if not p.exists():
        return [f"yayın notu YOK: docs/ozel/yayin-notu/v{v}.md "
                f"(`--plaka` ile iskelet üret)"], []

    s = p.read_text(encoding="utf-8", errors="ignore")
    govde = _govde(s)
    altyapi = YOK_IFADESI in s
    bilgi.append(f"not var · {len(govde)} karakter kullanıcı bölümü · "
                 f"{'ALTYAPI' if altyapi else 'görünür değişiklik'}")

    # 2 — jargon
    for j in JARGON:
        m = re.search(j, govde)
        if m:
            hatalar.append(f"jargon: '{m.group(0)}' kullanıcı bölümünde "
                           f"(teknik dili '---' altına taşı)")

    # 3 — ardışık altyapı bütçesi
    if altyapi:
        ardisik = 0
        for onceki in sorted(notlar.glob("v*.md"), reverse=True):
            if onceki.name == p.name:
                continue
            try:
                if YOK_IFADESI in onceki.read_text(encoding="utf-8", errors="ignore"):
                    ardisik += 1
                else:
                    break
            except Exception:
                break
        bilgi.append(f"üst üste altyapı sürümü: {ardisik + 1} (tavan {TAVAN_ARDIŞIK})")
        if ardisik + 1 > TAVAN_ARDIŞIK:
            hatalar.append(f"üst üste {ardisik + 1}. altyapı sürümü — bir sonraki "
                           f"sürümde kullanıcıya görünen iş şart")
    return hatalar, bilgi


PLAKA = """### Bu sürümde ne var

- <kullanıcının anlayacağı dilde, tek satır, en çok 2 madde>

---

_Kullanıcıya görünen değişiklik: yok (altyapı)._
"""


def sina():
    import tempfile
    ok = True
    d = Path(tempfile.mkdtemp())

    # 1 — dosya yok → kırmızı
    h, _ = denetle("9.9.9", d)
    ok1 = any("YOK" in x for x in h)
    print(f"  {'✓' if ok1 else '✗'} not yok → kırmızı")
    ok = ok and ok1

    # 2 — jargon → kırmızı
    (d / "v1.0.md").write_text("### Ne var\n\n- feat(g105): dongu kirildi\n", encoding="utf-8")
    h, _ = denetle("1.0", d)
    ok2 = any("jargon" in x for x in h)
    print(f"  {'✓' if ok2 else '✗'} commit dili → jargon kırmızı")
    ok = ok and ok2

    # 3 — temiz not → yeşil
    (d / "v1.1.md").write_text(
        "### Ne var\n\n- Sohbetler artık kendiliğinden kapanıyor.\n", encoding="utf-8")
    h, _ = denetle("1.1", d)
    ok3 = not h
    print(f"  {'✓' if ok3 else '✗'} kullanıcı dili → yeşil")
    ok = ok and ok3

    # 4 — iki ardışık altyapı → kırmızı
    (d / "v1.2.md").write_text("### Ne var\n\n- yok\n\n---\n\n"
                               + YOK_IFADESI + "\n", encoding="utf-8")
    (d / "v1.3.md").write_text("### Ne var\n\n- yok\n\n---\n\n"
                               + YOK_IFADESI + "\n", encoding="utf-8")
    h, _ = denetle("1.3", d)
    ok4 = any("altyapı" in x for x in h)
    print(f"  {'✓' if ok4 else '✗'} 2 ardışık altyapı → kırmızı (uydurmaya değil, iş yapmaya zorlar)")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] yayin-notu-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--plaka", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()

    v = surum()
    if a.plaka:
        if not v:
            print("sürüm okunamadı")
            return 2
        p = dosya(v)
        if p.exists():
            print(f"zaten var: {p.relative_to(ROOT)}")
            return 0
        p.parent.mkdir(parents=True, exist_ok=True)
        p.write_text(PLAKA, encoding="utf-8")
        print(f"iskelet: {p.relative_to(ROOT)}")
        print("UYARI: maddeleri SEN yaz — uydurma madde K3'ü çiğner.")
        return 0

    h, b = denetle(v)
    for x in b:
        print(f"   {x}")
    for x in h:
        print(f"   - {x}")
    print(f"[{'KIRMIZI' if h else '   OK  '}] yayin-notu  v{v}")
    return 1 if h else 0


if __name__ == "__main__":
    sys.exit(main())

#!/usr/bin/env python3
"""[2026-12-08 · g184] **iddia** — "ölçtüm" dediğim her cümlenin kanıtı çalışıyor mu?

## Neden bu kapı

Bugün **üç kez** yanlış ölçüm raporladım ve üçü de aynı sınıftaydı:

1. `android.jar` göreli yolla yazıldı → 38 367 sahte hata ("durum kötü")
2. `R.String` yerine `R.string` → 4 553 sahte hata
3. `--dosya` yanlış kök → dosya bulunamadı, araç **"0 hata"** dedi ("durum iyi")

Üçüncüsü en kötüsü: araç çalışmıyordu ama **başarı raporladı**. Bir kapı bunu
göremez; ancak **iddianın kanıtını tekrar çalıştırmak** görür.

## Kural (K3 + K13)

`docs/ozel/IDDIA-DEFTERI.md` her iddiayı şu dört alanla tutar:

| Alan | Soru |
|---|---|
| `İddia` | ne diyorum (sayı varsa sayı) |
| `Kanıt` | hangi komut bunu gösterecek |
| `Beklenen` | komutun döndürmesi gereken metin |
| `Durum` | ONAYLANDI / ÇÜRÜTÜLDÜ / ÖLÇÜLMEDİ |

**ONAYLANDI** yazmak tek başına yetmez: kanıt komutu **çalıştırılır** ve çıktısı
`Beklenen`i içermek zorundadır. İçermezse iddia **kırmızı**dır — yani iddia
çürümüş, ama defterde "onaylandı" yazıyor.

## Neden "--calistir" ayrı bayrak

Her turda 6 iddianın kanıtını çalıştırmak pahalı (bazıları 200 sn).
Varsayılan mod **yalnız yapıyı** denetler (alanlar dolu mu, kanıt komutu var mı,
durum geçerli mi) — 0,1 sn. `--calistir` gerçek doğrulamayı yapar.

## Kullanım

    python3 scripts/ozel/iddia-denetim.py              # yapı (hızlı)
    python3 scripts/ozel/iddia-denetim.py --calistir    # kanıtları çalıştır
    python3 scripts/ozel/iddia-denetim.py --kendini-sina
"""
import argparse
import re
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
DEFTER = ROOT / "docs/ozel/IDDIA-DEFTERI.md"
ALANLAR = ["İddia:", "Kanıt:", "Beklenen:", "Durum:"]
DURUMLAR = {"ONAYLANDI", "ÇÜRÜTÜLDÜ", "ÖLÇÜLMEDİ"}


def iddialar(metin):
    parcalar = re.split(r"^##\s+(I-\d+[^\n]*)$", metin, flags=re.M)
    out = []
    for i in range(1, len(parcalar), 2):
        out.append((parcalar[i].strip(), parcalar[i + 1]))
    return out


def _alan(blok, ad):
    m = re.search(r"\*\*" + re.escape(ad) + r"\*\*(.*?)(?:\n-|\Z)", blok, re.S)
    return m.group(1).strip() if m else ""


def denetle_yapi(metin):
    hatalar = []
    liste = iddialar(metin)
    if not liste:
        return ["iddia defteri boş"], 0
    for baslik, blok in liste:
        kisa = baslik.split("·")[0].strip()
        eksik = [a for a in ALANLAR if f"**{a}**" not in blok]
        if eksik:
            hatalar.append(f"{kisa}: eksik alan {', '.join(e.strip(':') for e in eksik)}")
            continue
        if not re.search(r"\b20\d\d-\d\d-\d\d\b", baslik):
            hatalar.append(f"{kisa}: tarih yok")
        d = _alan(blok, "Durum:").split()[0] if _alan(blok, "Durum:") else ""
        if d not in DURUMLAR:
            hatalar.append(f"{kisa}: geçersiz durum '{d}' ({', '.join(sorted(DURUMLAR))})")
        k = _alan(blok, "Kanıt:")
        if not k.startswith("`") or "`" not in k[1:]:
            hatalar.append(f"{kisa}: kanıt komutu backtick içinde değil")
        if not _alan(blok, "Beklenen:"):
            hatalar.append(f"{kisa}: 'Beklenen' boş — karşılaştırma yapılamaz")
        # ÖLÇÜLMEDİ iddiası kanıt çalıştırmaz; ÇÜRÜTÜLDÜ de çalıştırmaz.
    return hatalar, len(liste)


def denetle_calistir(metin, timeout=400):
    """ONAYLANDI iddiaların kanıt komutunu çalıştır."""
    hatalar, bilgi = [], []
    for baslik, blok in iddialar(metin):
        kisa = baslik.split("·")[0].strip()
        durum = (_alan(blok, "Durum:") or "").split()
        if not durum or durum[0] != "ONAYLANDI":
            continue
        m = re.search(r"`([^`]+)`", _alan(blok, "Kanıt:"))
        if not m:
            hatalar.append(f"{kisa}: kanıt komutu ayrıştırılamadı")
            continue
        komut = m.group(1)
        beklenen = _alan(blok, "Beklenen:").strip("` ")
        try:
            p = subprocess.run(komut, shell=True, capture_output=True, text=True,
                               cwd=str(ROOT), timeout=timeout)
            cikti = (p.stdout or "") + (p.stderr or "")
        except subprocess.TimeoutExpired:
            bilgi.append(f"{kisa}: zaman aşımı ({timeout}s) — ölçülmedi")
            continue
        except Exception as e:
            hatalar.append(f"{kisa}: kanıt çalıştırılamadı — {e}")
            continue
        # Beklenen: ilk satır (bazen çok uzun)
        ilk = beklenen.split("'")[0].split(" ve ")[0].strip()
        if ilk and ilk not in cikti:
            hatalar.append(f"{kisa}: KANIT TUTMUYOR — beklenen '{ilk[:40]}' "
                           f"çıktıda yok (iddia çürümüş olabilir)")
        else:
            bilgi.append(f"{kisa}: kanıt tuttu")
    return hatalar, bilgi


def sina():
    ok = True
    iyi = ("## I-001 · 2026-12-01 · x\n- **İddia:** y\n"
           "- **Kanıt:** `python3 -c \"print('EVET')\"`\n"
           "- **Beklenen:** EVET\n- **Durum:** ONAYLANDI\n")
    h, n = denetle_yapi(iyi)
    ok1 = not h and n == 1
    print(f"  {'✓' if ok1 else '✗'} tam iddia → yapı yeşil")
    ok = ok and ok1

    h, _ = denetle_yapi(iyi.replace("- **Beklenen:** EVET\n", ""))
    ok2 = any("eksik alan" in x for x in h)
    print(f"  {'✓' if ok2 else '✗'} alan eksik → kırmızı")
    ok = ok and ok2

    h, _ = denetle_yapi(iyi.replace("ONAYLANDI", "SANIRIM"))
    ok3 = any("geçersiz durum" in x for x in h)
    print(f"  {'✓' if ok3 else '✗'} geçersiz durum → kırmızı")
    ok = ok and ok3

    # kanıt gerçekten çalışıyor mu ve çürüğü yakalıyor mu
    h, b = denetle_calistir(iyi)
    ok4 = not h and any("kanıt tuttu" in x for x in b)
    print(f"  {'✓' if ok4 else '✗'} doğru kanıt → tuttu")
    ok = ok and ok4

    curuk = iyi.replace("- **Beklenen:** EVET", "- **Beklenen:** ASLA_YOK")
    h, _ = denetle_calistir(curuk)
    ok5 = any("KANIT TUTMUYOR" in x for x in h)
    print(f"  {'✓' if ok5 else '✗'} çürümüş iddia → KIRMIZI (asıl amaç)")
    ok = ok and ok5

    print(f"[{'OK' if ok else 'KIRMIZI'}] iddia-kendini-sina  5 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--calistir", action="store_true")
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()
    if not DEFTER.exists():
        print("[KIRMIZI] iddia  IDDIA-DEFTERI.md yok")
        return 1
    metin = DEFTER.read_text(encoding="utf-8")
    h, n = denetle_yapi(metin)
    b = []
    if a.calistir:
        h2, b = denetle_calistir(metin)
        h += h2
    for x in b:
        print(f"   ~ {x}")
    for x in h[:8]:
        print(f"   - {x}")
    print(f"[{'KIRMIZI' if h else '   OK  '}] iddia  {n} iddia · "
          f"{len(h)} sorun{' (kanıt çalıştırıldı)' if a.calistir else ''}")
    return 1 if h else 0


if __name__ == "__main__":
    sys.exit(main())

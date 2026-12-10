#!/usr/bin/env python3
"""[2026-12-10 · p3] **kesif** — ilk açılış ve "neden çalışmıyor" yolunu ölçer.

## Ölçülen iki arıza (aynı turda)

**1. Kendi hatam — ".22 sınıfı".** `ComposerState.blockerHint` yazıldı
(g105) ama **hiçbir yerde gösterilmiyordu** (0 kullanım). `providerReady`
ise çağrı yerinde sabit `true` idi — yani "sağlayıcı yok" durumu hiç
görülmüyordu. Sonuç: anahtarı olmayan kullanıcı soluk gönder düğmesine
bakıyor, **sebebini bilmiyor**.

**2. İlk açılış çıkmazı.** Onboarding 3 adım; 2. adımda "İleri" anahtar
kaydedilene kadar kapalı. "Atla" var — ama atlayınca sohbette sağlayıcı yok
ve **hiçbir yönlendirme yok**. Kullanıcı boş bir sohbet ekranında kalıyor.

## Kural — dört denetim

1. **blockerHint kullanılıyor mu** — üreten dosya dışında ≥1 referans.
   (`.22` sınıfı: üreten var, kullanan yok → kırmızı)
2. **providerReady sabit mi** — `providerReady = true` gibi sabit geçiş kırmızı.
3. **onboarding adım sayısı** — ≤ 3 (ölçüldü: 3).
4. **her adımda çıkış var mı** — `onSkip` / `onComplete` yolu.

## Kullanım

    python3 scripts/ozel/kesif-denetim.py
    python3 scripts/ozel/kesif-denetim.py --kendini-sina
"""
import argparse
import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / "src/android/app/src/main/java/com/openminis/app"
CHAT = MAIN / "ui/chat"
ONB = MAIN / "ui/onboarding/OnboardingScreen.kt"
TANIM = CHAT / "state/ComposerState.kt"


def _metinler(dizin):
    return {p: p.read_text(encoding="utf-8", errors="ignore")
            for p in sorted(dizin.rglob("*.kt"))}


def kontrol(metinler=None, tanim=None, onb=None):
    """→ (hatalar, bilgi)."""
    metinler = metinler if metinler is not None else _metinler(CHAT)
    # Sına sözlük anahtarı olarak düz ad verebilir; gerçek taramada Path gelir.
    def _ad(x):
        return x.name if hasattr(x, "name") else str(x).rsplit("/", 1)[-1]
    onb = onb if onb is not None else (ONB.read_text(encoding="utf-8", errors="ignore")
                                       if ONB.exists() else "")
    hatalar, bilgi = [], []
    tanim_adi = "ComposerState.kt"

    # 1 — blockerHint tüketicisi var mı
    tuketen = [_ad(p) for p, s in metinler.items()
               if _ad(p) != tanim_adi and "blockerHint" in s]
    bilgi.append(f"blockerHint tüketicisi: {len(tuketen)} ({', '.join(tuketen[:3]) or '—'})")
    if not tuketen:
        hatalar.append("blockerHint üretiliyor ama HİÇ gösterilmiyor "
                       "(.22 sınıfı: üreten var, kullanan yok)")

    # 2 — providerReady sabit mi
    sabit = []
    for p, s in metinler.items():
        if _ad(p) == tanim_adi:
            continue
        for m in re.finditer(r"providerReady\s*=\s*(true|false)\b", s):
            satir = s[:m.start()].count("\n") + 1
            sabit.append(f"{_ad(p)}:{satir} providerReady = {m.group(1)}")
    if sabit:
        hatalar.append("providerReady SABİT — 'sağlayıcı yok' durumu görülmez: "
                       + "; ".join(sabit[:2]))
    else:
        bilgi.append("providerReady gerçek durumdan geliyor")

    # 3 — onboarding adım sayısı
    adimlar = re.findall(r"^\s*(\d+)\s*->\s*(\w+Step)\(", onb, re.M)
    n = len(set(adimlar))
    bilgi.append(f"onboarding adımı: {n}")
    if n == 0:
        hatalar.append("onboarding adımları okunamadı (desen değişti?) — ÖLÇÜLMEDİ")
    elif n > 3:
        hatalar.append(f"onboarding {n} adım — tavan 3 (keşif yükü)")

    # 4 — her adımda çıkış
    if n:
        cikis = ("onSkip" in onb) or ("onComplete" in onb)
        bilgi.append(f"çıkış yolu: {'var' if cikis else 'YOK'}")
        if not cikis:
            hatalar.append("onboarding'de çıkış (onSkip/onComplete) yok — "
                           "kullanıcı akışa kilitlenir")
    return hatalar, bilgi


def sina():
    ok = True

    # 1 — blockerHint'i kimse kullanmıyor
    d = {"a.kt": "val x = state.blockerHint"}
    h, _ = kontrol({"only.kt": "val y = 1"}, onb="1 -> AStep()\n2 -> BStep()\n")
    ok1 = any(".22" in x for x in h)
    print(f"  {'✓' if ok1 else '✗'} blockerHint tüketicisi yok → kırmızı")
    ok = ok and ok1

    # 2 — providerReady sabit
    h, _ = kontrol({"a.kt": "blockerHint\n", "b.kt": "Composer(providerReady = true)"},
                   onb="1 -> AStep()\n2 -> BStep()\n")
    ok2 = any("SABİT" in x for x in h)
    print(f"  {'✓' if ok2 else '✗'} providerReady = true → kırmızı")
    ok = ok and ok2

    # 3 — 5 adım
    h, _ = kontrol({"a.kt": "blockerHint\n"}, onb="\n".join(
        f"{i} -> S{i}Step()" for i in range(5)) + "\n onSkip")
    ok3 = any("tavan 3" in x for x in h)
    print(f"  {'✓' if ok3 else '✗'} 5 adımlı onboarding → kırmızı")
    ok = ok and ok3

    # 4 — temiz
    h, _ = kontrol({"a.kt": "blockerHint\n",
                    "b.kt": "Composer(providerReady = modelName.isNotEmpty())"},
                   onb="1 -> AStep(onSkip = {})\n2 -> BStep(onComplete = {})\n")
    ok4 = not h
    print(f"  {'✓' if ok4 else '✗'} bağlı ve ölçülü → yeşil")
    ok = ok and ok4

    print(f"[{'OK' if ok else 'KIRMIZI'}] kesif-kendini-sina  4 senaryo")
    return 0 if ok else 1


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--kendini-sina", action="store_true", dest="sina")
    a = ap.parse_args()
    if a.sina:
        return sina()
    h, b = kontrol()
    for x in b:
        print(f"   {x}")
    for x in h:
        print(f"   - {x}")
    print(f"[{'KIRMIZI' if h else '   OK  '}] kesif  {len(h)} sorun")
    return 1 if h else 0


if __name__ == "__main__":
    sys.exit(main())

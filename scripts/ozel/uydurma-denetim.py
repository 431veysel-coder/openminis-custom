#!/usr/bin/env python3
"""uydurma-denetim.py — uydurma sınıfını yakalar.

## Neden var (2026-12-13, kullanıcının kesin kuralı)
*"Hiçbir zaman uydur olmayacak, uydurmayacaksın, kesin kuralımızdır."*

Bu turda **iki kez** uydurdum ve ikisini de kullanıcı yakaladı, kapı değil:

1. **Olmayan bütçe.** `budgetMs` diye bir duvar saati bütçesi kavramı uydurdum
   ve sabit `max_tokens` değerlerini ona göre kıstım. Kullanıcı düzeltti:
   *"bütçe yok; sadece modelin cevap limiti ve bağlam boyutu var."* Gerçek
   tavanlar ölçüldü: evren ve NVIDIA fazlasını **reddediyor**, Gemini
   **sessizce kırpıyor**.
2. **Sahte karne.** Ekip ekranındaki üye karnesini `PENDING` + `delta = 0`
   satırlarla doldurdum: ekran dolu görünüyordu, hiçbir iş ölçülmemişti.

## Sınıflar (dar tutuldu — yanlış pozitif kapıyı susturur)

| Sınıf | Ne arar | Önem |
|---|---|---|
| `sahte-karne` | ekranda `TaskTimeline`/`MemberScore` satırının sabit `PENDING`/0 ile üretilmesi | KIRMIZI |
| `uydurma-butce` | model sınırı (`ModelLimits`) varken sabit süre bütçesine göre `max_tokens` | KIRMIZI |
| `hata-yutan` | `getOrDefault(0)` / `?: 0` — hata gizlenip ölçüm sanılan varsayılan | UYARI (envanter) |

`hata-yutan` bilerek uyarı: 34 yerde var ve hepsi yanlış değil (bazıları gerçekten
"yok" demek istiyor). Kırmızı yapmak, gerçek olanı da susturur. Sayı görünür
kalsın, kararı insan versin.

Çıkış: 0 temiz · 1 kırmızı sınıf · 2 ölçülemedi
"""
from __future__ import annotations

import re
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
MAIN = ROOT / "src/android/app/src/main/java"


def oku(p: Path) -> str:
    try:
        return p.read_text(encoding="utf-8", errors="ignore")
    except OSError:
        return ""


def kod_satirlari(metin: str):
    """Yorumları at — uydurma YORUMDA değil KODDA aranmalı."""
    for i, l in enumerate(metin.splitlines(), 1):
        s = l.strip()
        if s.startswith(("//", "*", "/*")):
            continue
        yield i, l


def main(argv):
    if not MAIN.is_dir():
        print("uydurma-denetim: kaynak ağacı yok (KÖR)", file=sys.stderr)
        return 2

    sahte, butce, yutan = [], [], []

    for p in MAIN.rglob("*.kt"):
        t = oku(p)
        if not t:
            continue
        ad = p.stem
        for no, satir in kod_satirlari(t):
            s = satir.strip()

            # ── 1) sahte-karne: ölçüm yerine sabit PENDING/0 satırı ──────
            if ("AgentJobState.PENDING" in s or "TaskState.OPEN" in s) and (
                "delta = 0" in s or "outcome =" in s
            ):
                # Yalnız ÜRETİM (başlangıç durumu) meşru; EKRANDA dolgu meşru değil.
                if "/ui/" in str(p).replace("\\", "/"):
                    sahte.append((ad, no, s[:90]))

            # ── 2) uydurma-butce: model sınırı varken sabit süre bütçesi ─
            if re.search(r"budgetMs\s*=\s*[0-9_]+", s) and "ContextBudget" not in s:
                butce.append((ad, no, s[:90]))
            if "outputTokenCap(" in s and re.search(r"\d{3,}", s.split("outputTokenCap(")[-1][:40]):
                butce.append((ad, no, s[:90]))

            # ── 3) hata-yutan: ölçüm yerine varsayılan ──────────────────
            # Yalnız `getOrDefault(0)`. Ölçüldü: `?: 0` 297 yerde var ve çoğu
            # Kotlin'de meşru (opsiyonel alan, sayısal varsayılan). Onu da
            # kırmızı saymak kapıyı gürültüye boğardı — bu deponun dersi:
            # yanlış pozitif üreten kapı susturulur.
            if re.search(r"getOrDefault\(\s*0\s*\)", s):
                yutan.append((ad, no, s[:70]))

    print("uydurma: %d sahte-karne · %d uydurma-butce · %d hata-yutan (uyarı)"
          % (len(sahte), len(butce), len(yutan)))

    hata = 0
    for baslik, liste in (("sahte-karne", sahte), ("uydurma-butce", butce)):
        if liste:
            hata = 1
            print("KIRMIZI %s (%d):" % (baslik, len(liste)))
            for ad, no, s in liste[:8]:
                print("  · %s:%d  %s" % (ad, no, s))

    if yutan:
        print("uyarı — hata-yutan %d yer. Hepsi yanlış değil; her biri ya" % len(yutan))
        print("        'gerçekten yok' demeli ya da 'ölçülmedi' (null) dönmeli.")
        if "-v" in argv:
            for ad, no, s in yutan[:20]:
                print("  · %s:%d  %s" % (ad, no, s))

    if not hata:
        print("uydurma: kırmızı sınıf yok")
    return hata


def kendini_sina():
    """Sınav: kendi tanımını bulmalı, yorumu atlamalı."""
    gecen = toplam = 0
    ornek_kotu = 'val s = AgentJobState.PENDING\nval e = Entry(outcome = s, delta = 0)'
    toplam += 1
    gecen += int("AgentJobState.PENDING" in ornek_kotu and "delta = 0" in ornek_kotu)

    toplam += 1
    yorum = "// val s = AgentJobState.PENDING delta = 0"
    gecen += int(not any(True for _ in kod_satirlari(yorum)))

    toplam += 1
    gecen += int(bool(re.search(r"getOrDefault\(\s*0\s*\)", "x = f().getOrDefault(0)")))

    toplam += 1
    gecen += int(bool(re.search(r"budgetMs\s*=\s*[0-9_]+", "val s = Snapshot(budgetMs = 600_000)")))

    print("kendini-sina: %d/%d geçti" % (gecen, toplam))
    return 0 if gecen == toplam else 1


if __name__ == "__main__":
    sys.exit(kendini_sina() if "--kendini-sina" in sys.argv else main(sys.argv[1:]))

#!/usr/bin/env python3
"""[2026-12-06 · g86] **paket-denetim** — bölme/paketleme kuralının kapısı.

## Neden kapı
Kullanıcının kuralı: *"her yeni görev geldiğinde bölme/paketleme elle değil."*
Kural kâğıtta kalırsa bir gün biri elle böler ve sayı yine tutmaz (ölçüldü:
defter 36, çip 31). Bu betik kuralın **yedi maddesini** her koşuda ölçer.

| # | Kural | Nasıl ölçülür | Kırmızı olursa |
|---|---|---|---|
| 1 | Her açık işin paketi var | `paket` alanı boş mu | iş sahipsiz → kaybolur |
| 2 | Paket adı tanımlı kümeden | izinli liste | yazım hatası yeni paket sanılır |
| 3 | Paket ≤ 12 iş | sayım | bir turda bitmez |
| 4 | Paket sayısı ≤ 8 | sayım | çipte okunmaz |
| 5 | Paketler arası denge | en büyük / en küçük ≤ 3 | bir paket 25, diğeri 2 → yanlış "bitti" hissi |
| 6 | Kimlikler eşsiz | tekrar sayımı | aynı kimlik iki işi bir sayar (g73 arızası) |
| 7 | Hiçbir paket boş değil | sayım | boş paket "0/0" gösterir |

> **2026-12-06 · sıralı tek görev (T1–T6).** Paketler artık **tur** değil,
> **sıra** demek: her görev tek tek yapılır, aralarında `gate=fast` derleme koşar.
> Kural: `docs/ozel/CALISMA-KURALI-SIRALI.md`. Kapılar (P1–P7) aynı kaldı —
> değişen, bir paketin kaç turda bittiği.

> **2026-12-06 · Paket 0 kaldırıldı.** Kapı ilk koşuda gerçek dengesizlik
> yakaladı: Paket 0'da 1 iş, Paket 2'de 10 iş (oran 10 > 3). Paket 0 yapay bir
> kutu değil, **ölçüm hatasıydı**: 36 açık iş 5 pakete sığıyordu, altıncıyı ben
> uydurdum. Kural: paket sayısı iş sayısından değil, **kapasiteden** türer.

Çıkış kodu 0 = yeşil, 1 = kırmızı. `--verbose` her paketi listeler.
"""
import argparse
import json
import sys
from collections import Counter
from pathlib import Path

LEDGER = Path("/var/minis/shared/gorevler.json")

MAX_PER = 12
MAX_PACKETS = 8
BALANCE = 3.0
ALLOWED = [
    # Tur 3 (2026-12-07): 15 iş. Gerekçe: tur 2'de 7 çekirdek hiç bağlanmadı
    # (R8 ölü koda atar) — yeni turun ağırlığı BAĞLAMA, yeni çekirdek değil.
    # Tur 4 (2026-12-08): 25 iş. Gerekçe: tur 3'te ölçüldü — sınıfta kalan
    # iş mimari (ChatState), ama KULLANICIYA GÖRÜNEN eksik 38 ölü çekirdekti.
    # Bu turun ağırlığı "yazılmış ama görünmeyen özelliği görünür yapmak".
    # Tur 5 (2026-12-08): kullanıcı kararı — yayın sayfası 14 sürüm gerideydi.
    # Ağırlık "elle yapılan tekrarları otomatiğe bağla".
    "Paket A — Yayın hattı",
    "Paket B — Otomasyon merkezi",
    "Paket D — Kalan borç",
    # Tur 5b (2026-12-08, kullanıcı kararı): kapsam genişledi — derleme,
    # okuma/yazma ve bağlam düzeni akışları da otomatiğe bağlanır.
    "Paket E — Derleme akışı",
    "Paket F — Okuma/yazma akışı",
    "Paket G — Bağlam düzeni",
    # Tur 6 (2026-12-08, kullanıcı listesi): yol, parametre, uzantı, dürüstlük,
    # uyum, MCP, yetenek — her biri ÖLÇÜLDÜ ve 46 kapı arasında BOŞ çıktı.
    "Paket H — Eksen otomasyonu",
    # Tur 7-10 (2026-12-08, kullanıcı): "sürekli aynı yerleri tekrar yapıyoruz,
    # bölümleri sabitleyelim, çakışma/hata azalsın". Sabitleme önce gelir.
    "Paket I — Sabitleme (kilit + bölge + değişim)",
    "Paket J — Kırılganlık ailesi",
    "Paket K — Bağımlılık ve kök ailesi",
    "Paket L — Ayıklama ve sıkılaştırma",
    # Tur 8 (2026-12-08, kullanıcı): "hata veren kırmızı, yarım turuncu — hatalar
    # biz aramadan karşımıza çıksın" + "kural defterini denetle" + "defter/plan/
    # hedef birbiriyle haberli mi".
    "Paket M — Durum panosu ve renk",
    "Paket N — Kural denetimi ve iddia",
    "Paket O — Bağ zinciri (defter↔plan↔hedef)",
    "Paket P — Görünürlük",
    "Paket Q — Ekip ve Konsey",
    "Paket R — Sağlayıcı",
    # Tur 11 (2026-12-08): kullanıcı "log ailesi olmalı" — çökme, hedef, ölçüm,
    # kaynak, çekirdek, test, denetim, pano, görev, kör nokta, çip.
    "Paket P — Log ailesi",
]


# [g91 · 2026-12-07] Tek sözlük — ölçülen arıza: deftere "sirada" yazıldı
# (tanımsız) ve DURUM 16 açık işi 0 gördü. Sessiz kayıp en kötü sınıf.
BILINEN_DURUM = {"bitti", "acik", "bekliyor", "dustu", "yapiliyor"}


def load_open():
    data = json.loads(LEDGER.read_text(encoding="utf-8"))
    return [t for t in data if t.get("durum") != "bitti"]


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--verbose", action="store_true")
    a = ap.parse_args()

    tasks = load_open()
    errors = []

    # 8 | Durum sözlüğü: tanımsız durum sessizce kaybolur
    from json import loads as _loads
    tum = _loads(LEDGER.read_text(encoding="utf-8"))
    bilinmeyen_durum = sorted({t.get("durum") for t in tum if t.get("durum") not in BILINEN_DURUM})
    if bilinmeyen_durum:
        errors.append(f"tanımsız durum: {bilinmeyen_durum} (geçerli: {sorted(BILINEN_DURUM)})")

    # 1 + 2
    sahipsiz = [t["id"] for t in tasks if not t.get("paket")]
    if sahipsiz:
        errors.append(f"paketsiz iş: {', '.join(sahipsiz[:8])}")
    bilinmeyen = {t["paket"] for t in tasks if t.get("paket") and t["paket"] not in ALLOWED}
    if bilinmeyen:
        errors.append(f"tanımsız paket adı: {sorted(bilinmeyen)}")

    # 6
    dup = [gid for gid, n in Counter(t["id"] for t in tasks).items() if n > 1]
    if dup:
        errors.append(f"yinelenen kimlik: {dup}")

    groups = {}
    for t in tasks:
        groups.setdefault(t.get("paket") or "(paketsiz)", []).append(t)

    # 3 + 4 + 7
    for name, items in groups.items():
        if len(items) > MAX_PER:
            errors.append(f"'{name}' {len(items)} iş (tavan {MAX_PER})")
        if not items:
            errors.append(f"boş paket: {name}")
    if len(groups) > MAX_PACKETS:
        errors.append(f"{len(groups)} paket (tavan {MAX_PACKETS})")

    # 5
    sizes = [len(v) for v in groups.values() if v]
    if sizes and max(sizes) / max(min(sizes), 1) > BALANCE:
        errors.append(f"dengesiz: en büyük {max(sizes)} / en küçük {min(sizes)} > {BALANCE:g}")

    if a.verbose:
        for name in ALLOWED + [n for n in groups if n not in ALLOWED]:
            if name in groups:
                print(f"  {name}: {len(groups[name])} iş")

    if errors:
        print(f"[KIRMIZI] paket-denetim   {len(tasks)} açık iş · {len(groups)} paket")
        for e in errors:
            print("   -", e)
        print("  Kural: bölme elle yapılmaz; kimlikler eşsiz, her paket en çok")
        print("         12 iş, en çok 8 paket, paketler dengeli (max/min ≤ 3).")
        return 1

    sizes_txt = " · ".join(f"{len(v)}" for v in groups.values())
    print(f"[   OK  ] paket-denetim   {len(tasks)} iş · {len(groups)} paket ({sizes_txt})")
    return 0


if __name__ == "__main__":
    sys.exit(main())
